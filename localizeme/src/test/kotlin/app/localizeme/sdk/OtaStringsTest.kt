package app.localizeme.sdk

import android.content.res.Configuration
import android.content.res.Resources
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Plain strings read without arguments: apps often format the result of
 * `getString(id)` themselves, so a template is checked there too, while text
 * that only has a percent sign in it is not mistaken for one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaStringsTest {

    /** An app whose only string is [text]. */
    @Suppress("DEPRECATION")
    private class Shipped(app: Resources, private val text: String) :
        Resources(app.assets, app.displayMetrics, Configuration(app.configuration).apply { setLocale(Locale.ENGLISH) }) {
        override fun getResourcePackageName(id: Int): String = PACKAGE
        override fun getResourceEntryName(id: Int): String = "text"
        override fun getString(id: Int): String = text
        override fun getString(id: Int, vararg formatArgs: Any?): String = String.format(Locale.ENGLISH, text, *formatArgs)
        override fun getText(id: Int): CharSequence = text
        override fun getText(id: Int, def: CharSequence?): CharSequence? = text
    }

    private val noted = ArrayList<String>()

    private fun resources(shipped: String, live: () -> String?): OtaResources =
        OtaResources(Shipped(RuntimeEnvironment.getApplication().resources, shipped), PACKAGE, { name, _ -> noted += name }) { live() }

    /** What each lookup without arguments returns; they have to agree. */
    private fun unformatted(shipped: String, live: String): String {
        val ota = resources(shipped) { live }
        val text = ota.getString(ID)
        assertEquals(text, ota.getText(ID).toString())
        assertEquals(text, ota.getText(ID, "default").toString())
        assertEquals(text, ota.otaTextOrNote(ID)?.toString() ?: shipped)
        return text
    }

    @Test
    fun aTemplateWhosePlaceholdersDifferKeepsTheShippedString() {
        for (live in listOf("Hallo %1\$d", "Hallo %1\$s %2\$s", "Hallo %i", "Hallo %@", "Hallo")) {
            val template = unformatted("Hi %1\$s", live)
            assertEquals("Hi %1\$s", template)
            assertEquals("Hi Ana", String.format(template, "Ana"))
        }
    }

    @Test
    fun aTemplateWithTheSamePlaceholdersIsUsed() {
        assertEquals("Hallo Ana", String.format(unformatted("Hi %1\$s", "Hallo %1\$s"), "Ana"))
        assertEquals("%2\$d Artikel bei %1\$s", unformatted("%1\$s has %2\$d items", "%2\$d Artikel bei %1\$s"))
        assertEquals("%d %% Rabatt", unformatted("%d%% off", "%d %% Rabatt"))
    }

    @Test
    fun anUnescapedPercentInATemplateKeepsTheShippedString() {
        // Formatted, "%1$d % de" would print the number twice and "%d%" throw.
        for (live in listOf("%1\$d % de réduction", "%1\$d% Rabatt", "-%1\$d%")) {
            assertEquals("5% off", String.format(unformatted("%1\$d%% off", live), 5))
        }
        assertEquals("100%% natural", unformatted("100%% natural", "100% natürlich"))
    }

    @Test
    fun aPercentSignInOrdinaryTextIsNotAPlaceholder() {
        for ((shipped, live) in listOf(
            "50% off" to "50% Rabatt",
            "50% off" to "50 % de réduction",
            "Half price" to "50 % de descuento",
            "Save 20% today" to "Spare heute 20%",
            "100% safe" to "100%ig sicher",
            "50% off" to "%50'ye varan indirim",
            "https://x.test/a%20b" to "https://x.test/de/c%20d",
            "https://x.test/Z%C3%BCrich" to "https://x.test/Gen%C3%A8ve",
        )) assertEquals(live, unformatted(shipped, live))
    }

    @Test
    fun aRefusedStringIsNotReportedAsMissing() {
        unformatted("Hi %1\$s", "Hallo %1\$d")
        assertEquals(emptyList<String>(), noted)
        resources("Hi %1\$s") { null }.getString(ID)
        assertEquals(listOf("text"), noted)
    }

    @Test
    fun aFormattedCallIsCheckedAsBefore() {
        assertEquals("Hallo Ana", resources("Hi %1\$s") { "Hallo %1\$s" }.getString(ID, "Ana"))
        assertEquals("Hi Ana", resources("Hi %1\$s") { "Hallo %1\$d" }.getString(ID, "Ana"))
        // The text goes through String.format here, so its "% d" is one.
        val ota = resources("Half price") { "50 % de descuento" }
        assertEquals("50 % de descuento", ota.getString(ID))
        assertEquals("Half price", ota.getString(ID, 5))
    }

    @Test
    fun aNewBundleValueIsCheckedAgain() {
        var live = "Hallo %1\$d"
        val ota = resources("Hi %1\$s") { live }
        assertEquals("Hi %1\$s", ota.getString(ID))
        live = "Hallo %1\$s"
        assertEquals("Hallo %1\$s", ota.getString(ID))
    }

    private companion object {
        const val PACKAGE = "app.localizeme.sdk.test"
        const val ID = 0x7f990000
    }
}
