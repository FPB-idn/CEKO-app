package com.example.data.local

import android.content.Context
import com.example.model.Customer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class PendingMutationType {
    UPSERT,
    DELETE
}

@Serializable
data class PendingCustomerMutation(
    val customerId: String,
    val type: PendingMutationType,
    val customer: Customer? = null,
    val createdAtMs: Long = 0L,
    val lastError: String = ""
)

/**
 * Durable on-device outbox queue for customer additions, edits, inspections, GPS corrections,
 * and deletions that have not yet been confirmed uploaded to Turso SQL.
 */
class CustomerPendingSyncStore(context: Context) {

    private val appContext = context.applicationContext
    private val queueFile = File(appContext.filesDir, QUEUE_FILE_NAME)
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var loaded = false

    private val _pendingMutationsFlow = MutableStateFlow<List<PendingCustomerMutation>>(emptyList())
    val pendingMutationsFlow: StateFlow<List<PendingCustomerMutation>> = _pendingMutationsFlow.asStateFlow()

    suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            val restored = withContext(Dispatchers.IO) { readFromDiskLocked() }
            _pendingMutationsFlow.value = restored
            loaded = true
        }
    }

    suspend fun enqueueUpsert(customer: Customer) {
        val cleanId = customer.id.ifBlank { customer.idPelanggan }.trim()
        if (cleanId.isBlank()) return
        val normalized = if (customer.id == cleanId) customer else customer.copy(id = cleanId)
        val mutation = PendingCustomerMutation(
            customerId = cleanId,
            type = PendingMutationType.UPSERT,
            customer = normalized,
            createdAtMs = System.currentTimeMillis(),
            lastError = ""
        )
        mutateQueue { current ->
            upsertMutationInList(current, mutation)
        }
    }

    suspend fun enqueueDelete(customerId: String) {
        val cleanId = customerId.trim()
        if (cleanId.isBlank()) return
        val mutation = PendingCustomerMutation(
            customerId = cleanId,
            type = PendingMutationType.DELETE,
            customer = null,
            createdAtMs = System.currentTimeMillis(),
            lastError = ""
        )
        mutateQueue { current ->
            upsertMutationInList(current, mutation)
        }
    }

    suspend fun markCompleted(customerIds: Set<String>) {
        if (customerIds.isEmpty()) return
        mutateQueue { current ->
            current.filterNot { it.customerId in customerIds }
        }
    }

    suspend fun recordAttemptError(customerIds: Set<String>, errorMessage: String) {
        if (customerIds.isEmpty() || errorMessage.isBlank()) return
        mutateQueue { current ->
            current.map { item ->
                if (item.customerId in customerIds) {
                    item.copy(lastError = errorMessage.take(200))
                } else {
                    item
                }
            }
        }
    }

    fun applyPendingOverlaySnapshot(remoteCustomers: List<Customer>): List<Customer> {
        return applyPendingOverlay(remoteCustomers, _pendingMutationsFlow.value)
    }

    private suspend fun mutateQueue(transform: (List<PendingCustomerMutation>) -> List<PendingCustomerMutation>) {
        mutex.withLock {
            if (!loaded) {
                _pendingMutationsFlow.value = withContext(Dispatchers.IO) { readFromDiskLocked() }
                loaded = true
            }
            val next = transform(_pendingMutationsFlow.value)
            _pendingMutationsFlow.value = next
            withContext(Dispatchers.IO) {
                writeToDiskLocked(next)
            }
        }
    }

    private fun readFromDiskLocked(): List<PendingCustomerMutation> {
        if (!queueFile.exists() || queueFile.length() <= 0L) return emptyList()
        return runCatching {
            val raw = queueFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList()
            else json.decodeFromString(ListSerializer(PendingCustomerMutation.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun writeToDiskLocked(items: List<PendingCustomerMutation>) {
        runCatching {
            val parent = queueFile.parentFile ?: appContext.filesDir
            if (!parent.exists()) parent.mkdirs()
            if (items.isEmpty()) {
                if (queueFile.exists()) queueFile.delete()
                return
            }
            val tmp = File(parent, "$QUEUE_FILE_NAME.tmp")
            val encoded = json.encodeToString(ListSerializer(PendingCustomerMutation.serializer()), items)
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(queueFile)) {
                tmp.copyTo(queueFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val QUEUE_FILE_NAME = "topcer_pending_sync_queue.json"

        fun upsertMutationInList(
            current: List<PendingCustomerMutation>,
            incoming: PendingCustomerMutation
        ): List<PendingCustomerMutation> {
            val filtered = current.filterNot { it.customerId == incoming.customerId }
            return filtered + incoming
        }

        /**
         * Overlays unuploaded local UPSERT/DELETE mutations on top of a remote customer list
         * so background pulls from Turso never erase user edits waiting in the outbox.
         */
        fun applyPendingOverlay(
            remoteCustomers: List<Customer>,
            pending: List<PendingCustomerMutation>
        ): List<Customer> {
            if (pending.isEmpty()) return remoteCustomers

            val deletedIds = HashSet<String>()
            val upsertsById = LinkedHashMap<String, Customer>()
            val upsertsByIdPel = HashMap<String, Customer>()

            for (m in pending) {
                when (m.type) {
                    PendingMutationType.DELETE -> {
                        deletedIds.add(m.customerId)
                        upsertsById.remove(m.customerId)
                    }
                    PendingMutationType.UPSERT -> {
                        val c = m.customer ?: continue
                        deletedIds.remove(m.customerId)
                        upsertsById[c.id] = c
                        if (c.idPelanggan.isNotBlank()) {
                            upsertsByIdPel[c.idPelanggan.trim()] = c
                        }
                    }
                }
            }

            if (deletedIds.isEmpty() && upsertsById.isEmpty()) return remoteCustomers

            val consumedUpsertIds = HashSet<String>(upsertsById.size * 2)
            val result = ArrayList<Customer>(remoteCustomers.size + upsertsById.size)

            for (remote in remoteCustomers) {
                if (remote.id in deletedIds) continue
                val replacement = upsertsById[remote.id]
                    ?: remote.idPelanggan.trim().takeIf { it.isNotBlank() }?.let { upsertsByIdPel[it] }
                if (replacement != null) {
                    result.add(replacement)
                    consumedUpsertIds.add(replacement.id)
                } else {
                    result.add(remote)
                }
            }

            for ((id, pendingCustomer) in upsertsById) {
                if (id !in consumedUpsertIds) {
                    result.add(pendingCustomer)
                    consumedUpsertIds.add(id)
                }
            }
            return result
        }
    }
}
