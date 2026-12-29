package app.localizeme.sdk

/**
 * Checks on an OTA string before it replaces the shipped one: its format
 * placeholders, and which of its angle brackets are styling.
 *
 * Pure Kotlin so it is unit-tested without Android; [OtaResources] caches the
 * verdicts per resource id.
 */
internal object Formats {
    /**
     * One `java.util.Formatter` specifier: an optional explicit index, flags,
     * width, precision, the `t`/`T` date prefix and the conversion character.
     */
    private val SPECIFIER = Regex("%(\\d+\\$)?([-#+ 0,(<]*)\\d*(\\.\\d+)?([tT])?([a-zA-Z%])")

    /** The conversions `java.util.Formatter` knows, next to the `t`/`T` dates. */
    private const val CONVERSIONS = "bBhHsScCdoxXeEfgGaA%n"

    /** A percent-encoded byte of a link, `%20` or `%C3`. */
    private val URL_ESCAPE = Regex("%[1-9A-F][0-9A-F]")

    /**
     * The inline tags Android's resource compiler turns into styled spans in a
     * `<string>` (`android.content.res.StringBlock`). In a LocalizeMe value
     * these eleven are markup and anything else in angle brackets is text. The
     * LocalizeMe server writes exported strings.xml files by the same rule, so
     * a value looks the same in an exported build and over the air.
     */
    /**
     * The CLDR plural categories, in the server's order. LocalizeMe stores
     * each `<plurals>` item as its own key, `<name>_<category>`; the server's
     * `ANDROID_PLURAL_FORMS` and `PLURAL_KEY` (api/translations/utils.py) use
     * this same list, so keep the two identical.
     */
    val PLURAL_FORMS: List<String> = listOf("zero", "one", "two", "few", "many", "other")

    val STYLE_TAGS: Set<String> = setOf(
        "b", "i", "u", "font", "a", "big", "small", "sup", "sub", "strike", "tt",
    )

    // Explicit ASCII classes rather than \s and \w, which mean different
    // things on the JVM the tests run on and on Android's ICU regex engine.
    private const val SPACE = "[ \\t\\n\\r\\f\\u000B]"
    private const val NOT_VALUE = "[^ \\t\\n\\r\\f\\u000B\"'<>=`]"
    private const val ATTRIBUTE =
        "(?:$SPACE+[A-Za-z_:][-A-Za-z0-9_:.]*(?:$SPACE*=$SPACE*(?:\"[^\"]*\"|'[^']*'|$NOT_VALUE+))?)"
    private val TAG_NAMES = STYLE_TAGS.sortedByDescending { it.length }.joinToString("|")

    /**
     * A CDATA section, kept in a stored value as written: how a strings.xml
     * ships HTML for the app to render itself with `Html.fromHtml`. aapt keeps
     * every tag inside one as text, so it is text here too, once the escapes
     * and whitespace folding aapt applies to it are applied (see [compiled]).
     * Case-sensitive, as XML is; the tags are not.
     */
    private const val CDATA = "<!\\[CDATA\\[[\\s\\S]*?\\]\\]>"

    /**
     * An open tag (group 1, attributes in 2, `/` of a self-closing tag in 3),
     * a close tag (4) or a CDATA section (5).
     */
    private val TAG = Regex(
        "<($TAG_NAMES)($ATTRIBUTE*)$SPACE*(/)?>|</($TAG_NAMES)$SPACE*>|((?-i:$CDATA))",
        RegexOption.IGNORE_CASE,
    )

    private enum class Kind { TEXT, OPEN, EMPTY, CLOSE, CDATA }

    private class Token(var kind: Kind, val name: String, val source: String)

    /**
     * [value] split into runs of text and recognised tags. A tag is markup only
     * when it pairs up with its close, properly nested, or closes itself; an
     * unpaired one is text like any other character. Mirrors the server's
     * strings.xml exporter token for token.
     */
    private fun tokens(value: String): List<Token> {
        val out = ArrayList<Token>()
        var position = 0
        for (match in TAG.findAll(value)) {
            if (match.range.first > position) {
                out += Token(Kind.TEXT, "", value.substring(position, match.range.first))
            }
            val close = match.groups[4]
            out += when {
                match.groups[5] != null -> Token(Kind.CDATA, "", match.value)
                close != null -> Token(Kind.CLOSE, close.value.lowercase(), match.value)
                else -> {
                    val kind = if (match.groups[3] != null) Kind.EMPTY else Kind.OPEN
                    Token(kind, match.groups[1]!!.value.lowercase(), match.value)
                }
            }
            position = match.range.last + 1
        }
        if (position < value.length) out += Token(Kind.TEXT, "", value.substring(position))

        val open = ArrayList<Int>()
        for ((index, token) in out.withIndex()) {
            when (token.kind) {
                Kind.OPEN -> open += index
                Kind.CLOSE ->
                    if (open.isNotEmpty() && out[open[open.lastIndex]].name == token.name) {
                        open.removeAt(open.lastIndex)
                    } else {
                        token.kind = Kind.TEXT
                    }
                else -> Unit
            }
        }
        for (index in open) out[index].kind = Kind.TEXT
        return out
    }

    /**
     * Whether [ota] can be formatted with the arguments the app passes for
     * [shipped]: the same set of (argument index, conversion) pairs, in any
     * order. `%%` and `%n` take no argument and are ignored; the conversion
     * character is compared case-insensitively, so `%S` and `%s` agree.
     *
     * For a text that is about to be formatted, where every `%` counts. See
     * [compatibleUnformatted] for one handed to the app as it is.
     */
    fun compatible(shipped: String, ota: String): Boolean {
        if ('%' !in shipped && '%' !in ota) return true
        return specifiers(SPECIFIER.findAll(shipped)) == specifiers(SPECIFIER.findAll(ota))
    }

    /**
     * Whether the app can use [ota] where it reads [shipped] without passing
     * arguments, to show it or to format it itself.
     *
     * Nothing says which of the two it does, and `50% off` holds a `% o` that
     * `java.util.Formatter` would take for a specifier. So only the
     * [placeholders] have to agree, and a percent sign that is not part of one
     * is text, unless [shipped] can be formatted and [ota] then could not
     * (`%d% Rabatt` for `%d%% off`).
     */
    fun compatibleUnformatted(shipped: String, ota: String): Boolean {
        if ('%' !in shipped && '%' !in ota) return true
        if (specifiers(placeholders(shipped)) != specifiers(placeholders(ota))) return false
        val template = '%' in shipped && !hasStrayPercent(shipped)
        return !template || !hasStrayPercent(ota)
    }

    /**
     * The specifiers in [text] that are meant as such. One with an explicit
     * index always is. Otherwise a space after the sign (`50% off`,
     * `50 % de`), a hyphen with no width after it (`20%-os`, which Java
     * refuses to format), a letter Java has no conversion for (`100%ig`) and a
     * link's `%20` make it text: the space flag and a width of ten or more are
     * valid Java, but far rarer in an app's strings than those.
     */
    private fun placeholders(text: String): Sequence<MatchResult> = SPECIFIER.findAll(text).filter { match ->
        val (index, flags, _, date, conversion) = match.destructured
        val start = match.range.first
        val hyphen = '-' in flags && text[start + 1 + flags.length] !in '0'..'9'
        index.isNotEmpty() ||
            (' ' !in flags && !hyphen && !URL_ESCAPE.matchesAt(text, start) && (date.isNotEmpty() || conversion in CONVERSIONS))
    }

    /** Whether [text] has a percent sign outside its [placeholders], `%%` and `%n`. */
    private fun hasStrayPercent(text: String): Boolean =
        text.count { it == '%' } > placeholders(text).sumOf { match -> match.value.count { it == '%' } }

    private fun specifiers(matches: Sequence<MatchResult>): List<String> {
        val out = ArrayList<String>()
        var ordinal = 0
        var last = 0
        for (match in matches) {
            val conversion = match.groupValues[5]
            if (conversion == "%" || conversion == "n") continue
            val explicit = match.groupValues[1]
            val index = when {
                explicit.isNotEmpty() -> explicit.dropLast(1).toIntOrNull() ?: continue
                '<' in match.groupValues[2] -> last.takeIf { it > 0 } ?: continue
                else -> ++ordinal
            }
            last = index
            out += "$index:${match.groupValues[4].lowercase()}${conversion.lowercase()}"
        }
        out.sort()
        return out
    }

    /**
     * Whether [value] holds at least one of the [STYLE_TAGS], paired. A bare
     * `<` in prose (`5 < 6`), a tag outside the eleven (`<em>`, `<br>`), an
     * unpaired `<b>` or a tag inside a CDATA section is not markup.
     */
    fun hasMarkup(value: String): Boolean =
        '<' in value && tokens(value).any { it.kind == Kind.OPEN || it.kind == Kind.EMPTY }

    /**
     * [value] as input for `Html.fromHtml`: the recognised tags passed through
     * as written, every other `&`, `<` and `>` escaped, so `fromHtml` draws the
     * eleven tags and shows anything else, `<em>` or `&amp;` included, exactly
     * as an exported strings.xml would. A CDATA section is text like any
     * other, as [compiled]. A newline becomes `<br>`, because `fromHtml` folds
     * a plain one into a space.
     */
    fun toHtml(value: String): String {
        val out = StringBuilder(value.length + 16)
        for (token in tokens(value)) {
            when (token.kind) {
                Kind.TEXT -> appendEscaped(out, token.source)
                Kind.CDATA -> appendEscaped(out, compiled(token.source))
                else -> out.append(token.source)
            }
        }
        return out.toString()
    }

    private fun appendEscaped(out: StringBuilder, text: String) {
        for (char in text) {
            when (char) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '\n' -> out.append("<br>")
                else -> out.append(char)
            }
        }
    }

    /**
     * [value] as `getString` returns it when nothing in it is styled: every
     * CDATA section replaced by the text aapt compiles it to, tags and all,
     * everything else as written.
     */
    fun text(value: String): String {
        if (!value.contains("<![CDATA[")) return value
        val out = StringBuilder(value.length)
        for (token in tokens(value)) {
            out.append(if (token.kind == Kind.CDATA) compiled(token.source) else token.source)
        }
        return out.toString()
    }

    private const val ASCII_SPACE = " \t\n\r\u000B\u000C"

    /**
     * The text aapt compiles a CDATA section to, the way aapt2's
     * ResourceUtils::StringBuilder reads it (the server's importer mirrors the
     * same rules): outside double quotes a run of whitespace is one space and
     * none survives at either end; a double quote toggles quoting and is
     * dropped; `\n`, `\t` and `\uXXXX` are the escapes, and any other
     * backslash keeps the character after it.
     */
    internal fun compiled(section: String): String {
        val raw = section.removePrefix("<![CDATA[").removeSuffix("]]>")
        val out = StringBuilder(raw.length)
        var quoted = false
        var afterSpace = true // nothing yet, so leading whitespace is dropped
        var i = 0
        while (i < raw.length) {
            val char = raw[i]
            if (!quoted && char in ASCII_SPACE) {
                if (!afterSpace) {
                    out.append(' ')
                    afterSpace = true
                }
                i++
                continue
            }
            afterSpace = false
            if (char == '\\' && i + 1 < raw.length) {
                val following = raw[i + 1]
                i += 2
                when {
                    following == 'n' -> out.append('\n')
                    following == 't' -> out.append('\t')
                    following == 'u' && isHex4(raw, i) -> {
                        out.append(raw.substring(i, i + 4).toInt(16).toChar())
                        i += 4
                    }
                    else -> out.append(following)
                }
                continue
            }
            if (char == '"') quoted = !quoted else out.append(char)
            i++
        }
        // A folded space is the only way the text can end in one.
        if (afterSpace && out.isNotEmpty()) out.setLength(out.length - 1)
        return out.toString()
    }

    private fun isHex4(text: String, from: Int): Boolean =
        from + 4 <= text.length && (from until from + 4).all {
            text[it] in '0'..'9' || text[it] in 'a'..'f' || text[it] in 'A'..'F'
        }
}
