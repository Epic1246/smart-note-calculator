package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.util.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocaleResourcesTest {

    @Test
    @Config(qualifiers = "en")
    fun englishLocaleUsesEnglishStrings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(AppLocale.isTurkish(context))
        assertEquals("Calculator", context.getString(R.string.app_name))
        assertEquals("History Ledger", context.getString(R.string.history_title))
        assertEquals("Cannot divide by zero", context.getString(R.string.error_divide_by_zero))
        assertEquals("Undefined operation", context.getString(R.string.error_domain))
        assertEquals("Out of domain", context.getString(R.string.error_out_of_domain))
        assertEquals("Direct Ratio", context.getString(R.string.math_prop_direct))
        assertTrue(context.getString(R.string.status_export_saved).contains("Documents/NoteCalculator_History.txt"))
    }

    @Test
    @Config(qualifiers = "tr")
    fun turkishLocaleUsesTurkishStrings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(AppLocale.isTurkish(context))
        assertEquals("Hesap Makinesi", context.getString(R.string.app_name))
        assertEquals("Hesap Defteri", context.getString(R.string.history_title))
        assertEquals("Sıfıra bölünemez", context.getString(R.string.error_divide_by_zero))
        assertEquals("Tanımsız işlem", context.getString(R.string.error_domain))
        assertEquals("Tanım aralığı dışı", context.getString(R.string.error_out_of_domain))
        assertEquals("Doğru Orantı", context.getString(R.string.math_prop_direct))
        assertTrue(context.getString(R.string.status_export_saved).contains("Documents/NotluHesap_Gecmis.txt"))
    }

    @Test
    @Config(qualifiers = "de")
    fun nonTurkishGermanLocaleFallsBackToEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(AppLocale.isTurkish(context))
        assertEquals("Calculator", context.getString(R.string.app_name))
        assertEquals("History Ledger", context.getString(R.string.history_title))
        assertEquals("Download Speed", context.getString(R.string.math_tab_download))
        assertTrue(context.getString(R.string.status_export_saved).contains("Documents/NoteCalculator_History.txt"))
    }

    @Test
    @Config(qualifiers = "ja")
    fun nonTurkishJapaneseLocaleFallsBackToEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(AppLocale.isTurkish(context))
        assertEquals("Calculator", context.getString(R.string.app_name))
        assertEquals("Label Archive", context.getString(R.string.archive_title))
    }
}
