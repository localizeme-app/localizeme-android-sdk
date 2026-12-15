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
 * [OtaResources] noting the app's strings the live release lacks, with the
 * shipped text the app shows for them instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaFallbackTest {

    /** An app's shipped strings and `<plurals>`, one id per name. */
    @Suppress("DEPRECATION")
    private class Shipped(
        app: Resources,
        private val strings: Map<String, String>,
        private val plurals: Map<String, Map<String, String>>,
    ) : Resources(app.assets, app.displayMetrics, Configuration(app.configuration).apply { setLocale(Locale.GERMAN) }) {
        private val names = strings.keys.toList() + plurals.keys.toList()

        fun id(name: String): Int = FIRST_ID + names.indexOf(name).also { require(it >= 0) }

        private fun name(id: Int): String = names.getOrNull(id - FIRST_ID) ?: throw NotFoundException("#$id")

        override fun getResourcePackageName(id: Int): String = name(id).let { PACKAGE }
        override fun getResourceEntryName(id: Int): String = name(id)
        override fun getString(id: Int): String = strings[name(id)] ?: throw NotFoundException(name(id))
        override fun getString(id: Int, vararg formatArgs: Any?): String = String.format(Locale.GERMAN, getString(id), *formatArgs)
        override fun getText(id: Int): CharSequence = getString(id)
        override fun getText(id: Int, def: CharSequence?): CharSequence? = strings[name(id)] ?: def
        override fun getQuantityString(id: Int, quantity: Int): String =
            plurals.getValue(name(id)).let { it[if (quantity == 1) "one" else "other"]!! }
        override fun getQuantityText(id: Int, quantity: Int): CharSequence = getQuantityString(id, quantity)
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
            String.format(Locale.GERMAN, getQuantityString(id, quantity), *formatArgs)
    }

    private val base by lazy {
        Shipped(
            RuntimeEnvironment.getApplication().resources,
            mapOf(
                "home_title" to "Start (shipped)",
                "redelivery_error" to "Zustellung fehlgeschlagen: %1\$s",
                "storage_hint" to "Speicher",
            ),
            mapOf("files" to mapOf("one" to "%d Datei", "other" to "%d Dateien"), "items" to mapOf("one" to "%d Artikel", "other" to "%d Artikel")),
        )
    }
    private val bundle = mapOf("home_title" to "Startseite", "items_other" to "%d Stück")
    private val noted = LinkedHashMap<String, String>()
    private val ota by lazy { OtaResources(base, PACKAGE, { name, value -> noted.putIfAbsent(name, value()) }) { bundle[it] } }

    @Test
    fun aStringTheReleaseLacksIsNotedWithItsShippedText() {
        assertEquals("Startseite", ota.getString(base.id("home_title")))
        assertEquals("Zustellung fehlgeschlagen: x", ota.getString(base.id("redelivery_error"), "x"))
        assertEquals("Speicher", ota.getText(base.id("storage_hint")).toString())
        // Unformatted: the text the app holds, placeholders and all.
        assertEquals(
            mapOf("redelivery_error" to "Zustellung fehlgeschlagen: %1\$s", "storage_hint" to "Speicher"),
            noted,
        )
    }

    @Test
    fun aPluralTheReleaseHasNoFormsOfIsNotedWithoutText() {
        assertEquals("2 Dateien", ota.getQuantityString(base.id("files"), 2, 2))
        // The release has forms of this one; the missing `one` is not a missing key.
        assertEquals("1 Artikel", ota.getQuantityString(base.id("items"), 1, 1))
        assertEquals(mapOf("files" to ""), noted)
    }

    @Test
    fun anotherPackagesStringsAreNotNoted() {
        val app = RuntimeEnvironment.getApplication()
        val other = OtaResources(app.resources, "some.other.app", { name, value -> noted[name] = value() }) { null }
        other.getString(android.R.string.ok)
        assertEquals(emptyMap<String, String>(), noted)
    }

    private companion object {
        const val PACKAGE = "app.localizeme.sdk.test"
        const val FIRST_ID = 0x7f990000
    }
}
