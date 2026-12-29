package app.localizeme.sdk

import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.TypedArray
import android.content.res.XmlResourceParser
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.icu.text.PluralRules
import android.text.Html
import android.text.SpannedString
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.LayoutInflater
import java.util.IllegalFormatException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * A [Resources] that answers string lookups from the OTA bundle first.
 *
 * `getString`, `getText` and the formatting variants map the resource id back
 * to its entry name and look that up; anything the bundle does not have falls
 * through to the shipped resource. `getQuantityText` and `getQuantityString`
 * pick the CLDR category for the quantity and look up `<name>_<category>`, the
 * key LocalizeMe stores each `<plurals>` item under. String arrays are left to
 * the shipped resources.
 *
 * The deprecated constructor gives this object its own `ResourcesImpl` over
 * the app's asset manager. The framework never updates that copy, so every
 * getter that depends on configuration or density first calls [sync], which
 * re-applies [base]'s configuration and metrics when they have moved on
 * (rotation, night mode, a locale change). `ViewRootImpl` reads
 * `getConfiguration()` on every change and every inflate starts with
 * `getLayout()`, so the copy is repaired before anything is drawn with it.
 *
 * Known gap, shared with every wrapper of this kind: a custom
 * `<drawable class="…">` cannot be loaded through this object, because the
 * deprecated constructor uses the system class loader.
 */
@Suppress("DEPRECATION")
internal class OtaResources(
    internal val base: Resources,
    private val appPackage: String,
    /** Told about an app string the live strings lack, with a reader for the shipped text. */
    private val noteFallback: (String, () -> String) -> Unit = { _, _ -> },
    private val lookup: (String) -> String?,
) : Resources(base.assets, base.displayMetrics, base.configuration) {

    private val names = ConcurrentHashMap<Int, String>()
    /** id → (OTA value it was built from, the CharSequence to hand out) */
    private val texts = ConcurrentHashMap<Int, Pair<String, CharSequence>>()
    /** (id, whether the SDK formats it) → (OTA value, whether its placeholders match the shipped string's) */
    private val formatVerdicts = ConcurrentHashMap<Pair<Int, Boolean>, Pair<String, Boolean>>()
    /** (id, plural category) → (OTA value it was built from, the CharSequence to hand out) */
    private val quantityTexts = ConcurrentHashMap<Pair<Int, String>, Pair<String, CharSequence>>()
    /** → (OTA value, whether its placeholders match the shipped item's) */
    private val quantityVerdicts = ConcurrentHashMap<QuantityKey, Pair<String, Boolean>>()
    /** Set on a thread while it is inside [synced]. Before `init`: [LocalizeMe.syncResources] can reach this object as soon as it is registered. */
    private val syncing = ThreadLocal<Boolean>()

    init {
        LocalizeMe.register(this)
    }

    /**
     * What a plural form's verdict depends on. The locale is part of it because
     * the shipped item the form was checked against depends on it.
     */
    private data class QuantityKey(val id: Int, val category: String, val locale: Locale, val formatted: Boolean)

    // MARK: configuration

    /** Brings this object's private configuration and metrics up to [base]'s. */
    internal fun sync() = synced {}

    /**
     * Runs [sync], then [read], skipping nested syncs on this thread until
     * both are done.
     *
     * Vendor builds call back into this object from the framework getters:
     * MIUI's `Resources.getDisplayMetrics()` reads `getConfiguration()` for its
     * font scale and freeform windows. A nested call gets the configuration as
     * it stands, which the sync it is nested in has just brought up to date.
     */
    private inline fun <T> synced(read: () -> T): T {
        if (syncing.get() == true) return read()
        syncing.set(true)
        try {
            val configuration = base.configuration
            val metrics = base.displayMetrics
            if (super.getConfiguration().diff(configuration) != 0 || super.getDisplayMetrics() != metrics) {
                super.updateConfiguration(configuration, metrics)
            }
            return read()
        } finally {
            syncing.set(false)
        }
    }

    override fun getConfiguration(): Configuration = synced { super.getConfiguration() }

    override fun getDisplayMetrics(): DisplayMetrics = synced { super.getDisplayMetrics() }

    override fun getLayout(id: Int): XmlResourceParser {
        sync()
        return super.getLayout(id)
    }

    override fun getXml(id: Int): XmlResourceParser {
        sync()
        return super.getXml(id)
    }

    override fun getAnimation(id: Int): XmlResourceParser {
        sync()
        return super.getAnimation(id)
    }

    override fun getDimension(id: Int): Float {
        sync()
        return super.getDimension(id)
    }

    override fun getDimensionPixelSize(id: Int): Int {
        sync()
        return super.getDimensionPixelSize(id)
    }

    override fun getDimensionPixelOffset(id: Int): Int {
        sync()
        return super.getDimensionPixelOffset(id)
    }

    override fun getValue(id: Int, outValue: TypedValue, resolveRefs: Boolean) {
        sync()
        super.getValue(id, outValue, resolveRefs)
    }

    override fun obtainAttributes(set: AttributeSet?, attrs: IntArray?): TypedArray {
        sync()
        return super.obtainAttributes(set, attrs)
    }

    override fun obtainTypedArray(id: Int): TypedArray {
        sync()
        return super.obtainTypedArray(id)
    }

    override fun getDrawable(id: Int): Drawable? {
        sync()
        return super.getDrawable(id)
    }

    override fun getDrawable(id: Int, theme: Theme?): Drawable? {
        sync()
        return super.getDrawable(id, theme)
    }

    override fun getDrawableForDensity(id: Int, density: Int, theme: Theme?): Drawable? {
        sync()
        return super.getDrawableForDensity(id, density, theme)
    }

    override fun getFont(id: Int): Typeface {
        sync()
        return super.getFont(id)
    }

    override fun getColor(id: Int): Int {
        sync()
        return super.getColor(id)
    }

    override fun getColor(id: Int, theme: Theme?): Int {
        sync()
        return super.getColor(id, theme)
    }

    override fun getColorStateList(id: Int): ColorStateList {
        sync()
        return super.getColorStateList(id)
    }

    override fun getColorStateList(id: Int, theme: Theme?): ColorStateList {
        sync()
        return super.getColorStateList(id, theme)
    }

    override fun getBoolean(id: Int): Boolean {
        sync()
        return super.getBoolean(id)
    }

    override fun getInteger(id: Int): Int {
        sync()
        return super.getInteger(id)
    }

    override fun getFloat(id: Int): Float {
        sync()
        return super.getFloat(id)
    }

    override fun getFraction(id: Int, base: Int, pbase: Int): Float {
        sync()
        return super.getFraction(id, base, pbase)
    }

    override fun getIntArray(id: Int): IntArray {
        sync()
        return super.getIntArray(id)
    }

    // MARK: strings

    private fun nameFor(id: Int): String? {
        names[id]?.let { return if (it.isEmpty()) null else it }
        val name = try {
            // Only the app's own strings; android.* and library strings keep their values.
            if (base.getResourcePackageName(id) == appPackage) base.getResourceEntryName(id) else ""
        } catch (e: NotFoundException) {
            ""
        }
        names[id] = name
        return if (name.isEmpty()) null else name
    }

    private fun ota(id: Int): String? = nameFor(id)?.let(lookup)

    /**
     * The OTA value for [id], or null when the app should use its own. A value
     * holding one of [Formats.STYLE_TAGS] comes back styled, as the framework
     * styles the same tags in `res/values`; any other tag, and any `&` or `<`
     * in the text, is shown as written, as aapt would show it. A CDATA section
     * comes back as the text aapt compiles it to, tags and all, for the app to
     * render itself.
     */
    internal fun otaText(id: Int): CharSequence? {
        val value = ota(id) ?: return null
        texts[id]?.let { (source, text) -> if (source == value) return text }
        val text = styled(value)
        texts[id] = value to text
        return text
    }

    /**
     * The OTA value for a lookup without arguments, or null when the app should
     * use its own: there is none, which is noted, or its placeholders differ
     * from the shipped string's. Checked although nothing is formatted here:
     * apps often format the result of `getString(id)` themselves.
     */
    internal fun otaTextOrNote(id: Int): CharSequence? =
        uncheckedTextOrNote(id)?.takeIf { compatible(id, it.toString(), formatted = false) }

    /**
     * [otaText], noting a miss on one of the app's strings: the app is about
     * to show its own text for it.
     */
    private fun uncheckedTextOrNote(id: Int): CharSequence? {
        otaText(id)?.let { return it }
        val name = nameFor(id) ?: return null
        noteFallback(name) { shippedText(id) }
        return null
    }

    /** The shipped string, unformatted, or empty when there is none. */
    private fun shippedText(id: Int): String = try {
        base.getString(id)
    } catch (e: NotFoundException) {
        ""
    }

    /** A `<plurals>` the live strings have no forms of; its text is not one string, so none is sent. */
    private fun noteQuantityFallback(id: Int) {
        val name = nameFor(id) ?: return
        if (lookup("${name}_other") == null) noteFallback(name) { "" }
    }

    private fun styled(value: String): CharSequence = if (Formats.hasMarkup(value)) {
        SpannedString(Html.fromHtml(Formats.toHtml(value), Html.FROM_HTML_MODE_COMPACT))
    } else {
        Formats.text(value)
    }

    /** The locale strings are formatted and plurals selected in, as the framework does. */
    private fun locale(): Locale = base.configuration.locales[0] ?: Locale.getDefault()

    override fun getString(id: Int): String = otaTextOrNote(id)?.toString() ?: base.getString(id)

    override fun getString(id: Int, vararg formatArgs: Any?): String {
        val value = uncheckedTextOrNote(id)?.toString() ?: return base.getString(id, *formatArgs)
        if (!compatible(id, value, formatted = true)) return base.getString(id, *formatArgs)
        return try {
            String.format(locale(), value, *formatArgs)
        } catch (e: IllegalFormatException) {
            base.getString(id, *formatArgs)
        }
    }

    /**
     * Whether the OTA value takes the arguments the shipped string does; a
     * mismatch keeps the shipped one. [formatted] is whether the SDK formats it
     * now or hands it to the app as it is, see [Formats.compatibleUnformatted].
     */
    private fun compatible(id: Int, value: String, formatted: Boolean): Boolean {
        val key = id to formatted
        formatVerdicts[key]?.let { (source, verdict) -> if (source == value) return verdict }
        val shipped = try {
            base.getString(id)
        } catch (e: NotFoundException) {
            return true
        }
        val verdict = if (formatted) Formats.compatible(shipped, value) else Formats.compatibleUnformatted(shipped, value)
        if (!verdict) Log.d("LocalizeMe", "${nameFor(id)}: placeholders differ from the shipped string, using the shipped one")
        formatVerdicts[key] = value to verdict
        return verdict
    }

    override fun getText(id: Int): CharSequence = otaTextOrNote(id) ?: base.getText(id)

    override fun getText(id: Int, def: CharSequence?): CharSequence? = otaTextOrNote(id) ?: base.getText(id, def)

    // MARK: plurals

    /**
     * The OTA form of the `<plurals>` [id] for [quantity], or null when the app
     * should use its own item for that quantity.
     *
     * The category comes from the CLDR rules of the resources' locale, the
     * same rule the framework picks the shipped item with, and the value from
     * the bundle key `<name>_<category>`. The value is used only when its
     * placeholders match the shipped item for the same quantity; forms of one
     * plural legitimately differ ("one result" against "%d results"), so it is
     * never compared with another form. A category the bundle lacks keeps the
     * shipped item rather than borrowing the OTA `other` the way the framework
     * does for a `<plurals>` without that item: a shipped item for the right
     * quantity is safer than an OTA one for another. Styled like [otaText].
     * [formatted] is whether the SDK is about to format it.
     */
    internal fun otaQuantityText(id: Int, quantity: Int, formatted: Boolean = false): CharSequence? {
        val name = nameFor(id) ?: return null
        val locale = locale()
        val category = try {
            PluralRules.forLocale(locale).select(quantity.toDouble())
        } catch (e: RuntimeException) {
            return null
        }
        if (category !in Formats.PLURAL_FORMS) return null
        val value = lookup("${name}_$category") ?: return null
        val key = id to category
        val text = quantityTexts[key]?.takeIf { it.first == value }?.second
            ?: styled(value).also { quantityTexts[key] = value to it }
        return text.takeIf { quantityCompatible(QuantityKey(id, category, locale, formatted), quantity, value, it.toString()) }
    }

    /**
     * Whether the OTA form, as [text] after styling, takes the arguments the
     * shipped item for [quantity] does; cached against its bundle [value].
     * Checked for every quantity lookup, formatted or not: apps often format
     * the result of `getQuantityString(id, n)` themselves.
     */
    private fun quantityCompatible(key: QuantityKey, quantity: Int, value: String, text: String): Boolean {
        quantityVerdicts[key]?.let { (source, verdict) -> if (source == value) return verdict }
        val shipped = try {
            base.getQuantityString(key.id, quantity)
        } catch (e: NotFoundException) {
            // Not a <plurals> the app ships: leave the call to the framework.
            return false
        }
        val verdict = if (key.formatted) Formats.compatible(shipped, text) else Formats.compatibleUnformatted(shipped, text)
        if (!verdict) Log.d("LocalizeMe", "${nameFor(key.id)}_${key.category}: placeholders differ from the shipped item, using the shipped one")
        quantityVerdicts[key] = value to verdict
        return verdict
    }

    override fun getQuantityText(id: Int, quantity: Int): CharSequence =
        otaQuantityText(id, quantity) ?: base.getQuantityText(id, quantity).also { noteQuantityFallback(id) }

    override fun getQuantityString(id: Int, quantity: Int): String =
        otaQuantityText(id, quantity)?.toString() ?: base.getQuantityString(id, quantity).also { noteQuantityFallback(id) }

    override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String {
        val value = otaQuantityText(id, quantity, formatted = true)?.toString()
            ?: return base.getQuantityString(id, quantity, *formatArgs).also { noteQuantityFallback(id) }
        return try {
            String.format(locale(), value, *formatArgs)
        } catch (e: IllegalFormatException) {
            base.getQuantityString(id, quantity, *formatArgs)
        }
    }

    // Arrays go to the shipped resources unchanged.
    override fun getStringArray(id: Int): Array<String> = base.getStringArray(id)
    override fun getTextArray(id: Int): Array<CharSequence> = base.getTextArray(id)
}

/**
 * Wraps an Activity's base context so its resources, its inflated views and
 * Compose's `stringResource` all resolve through the OTA strings.
 *
 * AppCompat and the framework derive further contexts from this one
 * (`createConfigurationContext` for night mode and app locales,
 * `createDisplayContext`), so those come back wrapped too. The application
 * context does not: apps cast it to their `Application`.
 */
internal class LocalizeMeContextWrapper(
    base: Context,
    private val noteFallback: (String, () -> String) -> Unit,
    private val lookup: (String) -> String?,
) : ContextWrapper(base) {
    private var ota: OtaResources? = null
    private var inflater: LayoutInflater? = null

    init {
        LocalizeMe.noteUiContext(this)
    }

    override fun getResources(): Resources {
        val b = super.getResources()
        return ota?.takeIf { it.base === b } ?: OtaResources(b, packageName, noteFallback, lookup).also { ota = it }
    }

    override fun createConfigurationContext(overrideConfiguration: Configuration): Context =
        LocalizeMeContextWrapper(super.createConfigurationContext(overrideConfiguration), noteFallback, lookup)

    override fun createDisplayContext(display: Display): Context =
        LocalizeMeContextWrapper(super.createDisplayContext(display), noteFallback, lookup)

    override fun getSystemService(name: String): Any? {
        if (name == LAYOUT_INFLATER_SERVICE) {
            return inflater ?: OtaLayoutInflater(LayoutInflater.from(baseContext), this).also { inflater = it }
        }
        return super.getSystemService(name)
    }
}
