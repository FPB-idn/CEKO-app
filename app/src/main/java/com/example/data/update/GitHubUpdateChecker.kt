package com.example.data.update

import com.example.BuildConfig
import com.example.data.local.SqlDatabasePreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val publishedAt: String = "",
    val htmlUrl: String = "",
    val apkDownloadUrl: String = "",
    val remoteVersionName: String = "",
    val remoteVersionCode: Int = 0,
    val remoteBuildNumber: Int = 0,
    val changelogIndonesian: String = "",
    val assetSizeBytes: Long = 0L
) {
    val displayVersionLabel: String
        get() = when {
            remoteVersionName.isNotBlank() && remoteVersionCode > 0 ->
                "v$remoteVersionName (Build $remoteVersionCode)"
            remoteVersionName.isNotBlank() ->
                "v$remoteVersionName"
            tagName.isNotBlank() ->
                tagName
            else ->
                releaseName
        }
}

data class ParsedReleaseVersion(
    val versionName: String,
    val versionCode: Int,
    val buildNumber: Int
)

class GitHubUpdateChecker {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchLatestRelease(rawRepo: String): Result<GitHubReleaseInfo?> =
        withContext(Dispatchers.IO) {
            val repoSlug = SqlDatabasePreferencesStore.sanitizeGithubRepo(rawRepo)
            if (repoSlug.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Format repositori GitHub belum valid (gunakan owner/repo).")
                )
            }
            runCatching {
                val latestUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
                val latestResp = executeGet(latestUrl)
                if (latestResp.code == 200) {
                    return@runCatching parseReleaseJson(latestResp.body, repoSlug)
                }
                if (latestResp.code == 404) {
                    val listUrl = "https://api.github.com/repos/$repoSlug/releases?per_page=3"
                    val listResp = executeGet(listUrl)
                    return@runCatching when (listResp.code) {
                        200 -> parseReleasesListJson(listResp.body, repoSlug)
                        404 -> null
                        403, 429 -> throw IOException("Batas permintaan API GitHub tercapai. Coba lagi nanti.")
                        else -> throw IOException("Gagal memeriksa update GitHub (HTTP ${listResp.code}).")
                    }
                }
                if (latestResp.code == 403 || latestResp.code == 429) {
                    throw IOException("Batas permintaan API GitHub tercapai. Coba lagi nanti.")
                }
                throw IOException("Gagal memeriksa rilis GitHub (HTTP ${latestResp.code}).")
            }
        }

    private data class HttpResult(val code: Int, val body: String)

    private fun executeGet(url: String): HttpResult {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "TOPCER-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            return HttpResult(
                code = response.code,
                body = response.body?.string().orEmpty()
            )
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val VERSION_CODE_PATTERN = Regex("""(?:code|kode(?:\s+versi)?)\s*[:=]?\s*(\d+)""", RegexOption.IGNORE_CASE)
        private val VERSION_NAME_PATTERN = Regex("""(?:Version|Versi|TOPCER)\s*[:=]?\s*v?(\d+\.\d+(?:\.\d+)*)""", RegexOption.IGNORE_CASE)
        private val TAG_SEMVER_PATTERN = Regex("""^v?(\d+\.\d+(?:\.\d+)*)(?:[-+.]b?(\d+))?""", RegexOption.IGNORE_CASE)
        private val DEBUG_BUILD_PATTERN = Regex("""debug-apk-build-(\d+)(?:-(\d+))?""", RegexOption.IGNORE_CASE)
        private val TITLE_BUILD_PATTERN = Regex("""Build\s+(\d+)""", RegexOption.IGNORE_CASE)

        fun parseReleaseJson(rawJson: String, repoSlug: String = ""): GitHubReleaseInfo? {
            if (rawJson.isBlank()) return null
            val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
            return parseReleaseObject(obj, repoSlug)
        }

        fun parseReleasesListJson(rawJson: String, repoSlug: String = ""): GitHubReleaseInfo? {
            if (rawJson.isBlank()) return null
            val arr = runCatching { json.parseToJsonElement(rawJson) as? JsonArray }.getOrNull() ?: return null
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val parsed = parseReleaseObject(obj, repoSlug)
                if (parsed != null) return parsed
            }
            return null
        }

        private fun parseReleaseObject(obj: JsonObject, repoSlug: String): GitHubReleaseInfo? {
            val isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull == true
            if (isDraft) return null

            val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val releaseName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                .ifBlank { tagName }
            val body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val publishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank {
                    if (repoSlug.isNotBlank() && tagName.isNotBlank()) {
                        "https://github.com/$repoSlug/releases/tag/$tagName"
                    } else if (repoSlug.isNotBlank()) {
                        "https://github.com/$repoSlug/releases/latest"
                    } else ""
                }

            var apkDownloadUrl = ""
            var assetSizeBytes = 0L
            val assets = obj["assets"] as? JsonArray
            if (assets != null) {
                for (assetEl in assets) {
                    val assetObj = assetEl as? JsonObject ?: continue
                    val assetName = assetObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val downloadUrl = assetObj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (assetName.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                        apkDownloadUrl = downloadUrl
                        assetSizeBytes = assetObj["size"]?.jsonPrimitive?.longOrNull ?: 0L
                        break
                    }
                }
            }
            if (apkDownloadUrl.isBlank() && repoSlug.isNotBlank()) {
                apkDownloadUrl = "https://github.com/$repoSlug/releases/latest/download/app-debug.apk"
            }

            val parsedVersion = extractVersionMetadata(tagName, releaseName, body)
            val changelogId = formatIndonesianChangelog(
                rawBody = body,
                remoteVersionName = parsedVersion.versionName,
                tagName = tagName
            )

            return GitHubReleaseInfo(
                tagName = tagName,
                releaseName = releaseName,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                apkDownloadUrl = apkDownloadUrl,
                remoteVersionName = parsedVersion.versionName,
                remoteVersionCode = parsedVersion.versionCode,
                remoteBuildNumber = parsedVersion.buildNumber,
                changelogIndonesian = changelogId,
                assetSizeBytes = assetSizeBytes
            )
        }

        fun extractVersionMetadata(
            tagName: String,
            releaseName: String,
            body: String
        ): ParsedReleaseVersion {
            val codeFromBody = VERSION_CODE_PATTERN.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val versionFromBody = VERSION_NAME_PATTERN.find(body)?.groupValues?.getOrNull(1).orEmpty()
            val versionFromTitle = VERSION_NAME_PATTERN.find(releaseName)?.groupValues?.getOrNull(1).orEmpty()

            val tagMatch = TAG_SEMVER_PATTERN.find(tagName.trim())
            val versionFromTag = tagMatch?.groupValues?.getOrNull(1).orEmpty()
            val buildFromTag = tagMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0

            val debugTagMatch = DEBUG_BUILD_PATTERN.find(tagName)
            val debugBuildNum = debugTagMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val titleBuildNum = TITLE_BUILD_PATTERN.find(releaseName)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

            val resolvedVersionName = versionFromBody
                .ifBlank { versionFromTag }
                .ifBlank { versionFromTitle }
            val resolvedBuildNum = maxOf(buildFromTag, debugBuildNum, titleBuildNum)

            return ParsedReleaseVersion(
                versionName = resolvedVersionName,
                versionCode = codeFromBody,
                buildNumber = resolvedBuildNum
            )
        }

        fun isRemoteReleaseNewer(
            remote: GitHubReleaseInfo,
            localVersionName: String,
            localVersionCode: Int
        ): Boolean {
            if (remote.remoteVersionCode > 0 && localVersionCode > 0) {
                if (remote.remoteVersionCode != localVersionCode) {
                    return remote.remoteVersionCode > localVersionCode
                }
            }
            if (remote.remoteVersionName.isNotBlank() && localVersionName.isNotBlank()) {
                val cmp = compareSemanticVersions(remote.remoteVersionName, localVersionName)
                if (cmp != 0) {
                    return cmp > 0
                }
            }
            if (remote.remoteVersionCode == 0 && remote.remoteVersionName.isBlank()) {
                return remote.remoteBuildNumber > localVersionCode && remote.remoteBuildNumber > 0
            }
            return false
        }

        fun compareSemanticVersions(remoteVersion: String, localVersion: String): Int {
            val rParts = remoteVersion.split('.').map { it.filter(Char::isDigit).toLongOrNull() ?: 0L }
            val lParts = localVersion.split('.').map { it.filter(Char::isDigit).toLongOrNull() ?: 0L }
            val maxLen = maxOf(rParts.size, lParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0L }
                val l = lParts.getOrElse(i) { 0L }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        fun formatIndonesianChangelog(
            rawBody: String,
            remoteVersionName: String,
            tagName: String
        ): String {
            val normalized = rawBody.replace("\r\n", "\n").trim()
            if (normalized.isBlank()) {
                val ver = remoteVersionName.ifBlank { tagName.ifBlank { "terbaru" } }
                return "• Pembaruan aplikasi TOPCER versi $ver telah tersedia di GitHub.\n• Peningkatan kestabilan, sinkronisasi database Turso, dan performa."
            }

            val changelogHeaderIdx = normalized.indexOf("Catatan Perubahan", ignoreCase = true)
            val genericChangelogIdx = if (changelogHeaderIdx == -1) {
                normalized.indexOf("Changelog", ignoreCase = true)
            } else -1

            val relevantSection = when {
                changelogHeaderIdx >= 0 -> normalized.substring(changelogHeaderIdx)
                    .substringAfter("\n", "")
                genericChangelogIdx >= 0 -> normalized.substring(genericChangelogIdx)
                    .substringAfter("\n", "")
                else -> normalized
            }.trim()

            val cleanedLines = relevantSection
                .lines()
                .map { it.trim() }
                .filter { line ->
                    line.isNotBlank() &&
                        !line.startsWith("###") &&
                        !line.startsWith("- Application ID:", ignoreCase = true) &&
                        !line.startsWith("- File APK:", ignoreCase = true) &&
                        !line.startsWith("- Asset:", ignoreCase = true) &&
                        !line.startsWith("- SHA-256:", ignoreCase = true) &&
                        !line.startsWith("- Ukuran", ignoreCase = true) &&
                        !line.startsWith("- Size", ignoreCase = true) &&
                        !line.startsWith("Prebuilt Android Debug APK", ignoreCase = true)
                }
                .map { line ->
                    val cleanedMarkdown = line
                        .replace("**", "")
                        .replace("`", "")
                    if (cleanedMarkdown.startsWith("* ")) {
                        "• ${cleanedMarkdown.removePrefix("* ").trim()}"
                    } else if (cleanedMarkdown.startsWith("- ")) {
                        "• ${cleanedMarkdown.removePrefix("- ").trim()}"
                    } else {
                        "• $cleanedMarkdown"
                    }
                }

            return if (cleanedLines.isNotEmpty()) {
                cleanedLines.joinToString("\n")
            } else {
                val ver = remoteVersionName.ifBlank { tagName.ifBlank { "terbaru" } }
                "• Pembaruan aplikasi TOPCER versi $ver siap dipasang dari GitHub Release."
            }
        }
    }
}
