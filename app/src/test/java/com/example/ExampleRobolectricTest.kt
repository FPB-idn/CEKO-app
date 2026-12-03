package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.gsheet.CsvParser
import com.example.data.local.AccountDatabaseFileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TOPCER v2.1", appName)
    assertEquals("P2TL_CICURUG @2026", context.getString(R.string.app_footer_credit))
  }

  @Test
  fun `bundled csv assets exist and parse`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val usersCsv = context.assets.open("ceko_accounts_database.csv").bufferedReader().use { it.readText() }
    val accounts = AccountDatabaseFileStore.parseAccountsFileContent(usersCsv)
    assertTrue(accounts.isNotEmpty())

    context.assets.open("ceko_pelanggan_database.csv").bufferedReader().use { reader ->
      val (customers, _) = CsvParser.parseCustomersCsvStream(reader)
      assertTrue(customers.isNotEmpty())
    }
  }
}
