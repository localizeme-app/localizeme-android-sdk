package app.localizeme.sdk

/**
 * Buffers what the SDK wants to tell the dashboard and sends it with the next
 * check, so reporting never costs a request of its own on start.
 */
internal class Reporter {
    private val errors = ArrayList<Map<String, String>>()
    private val seenErrorKinds = HashSet<String>()
    private val missing = LinkedHashMap<String, Map<String, String>>()
    private val fallback = LinkedHashMap<String, Map<String, String>>()
    /** Every fallback key recorded since start, sent or not: each is reported once per start. */
    private val seenFallback = HashSet<String>()
    private var enabled = true

    /** Off below full consent: nothing is recorded, and what was buffered is dropped. */
    @Synchronized
    fun setEnabled(on: Boolean) {
        enabled = on
        if (!on) {
            errors.clear()
            seenErrorKinds.clear()
            missing.clear()
            fallback.clear()
            seenFallback.clear()
        }
    }

    @Synchronized
    fun recordError(error: LocalizeMeException) {
        // One report per kind per start: a failing cache read would otherwise
        // report once per string lookup.
        if (!enabled || error.kind.wireName in seenErrorKinds || errors.size >= MAX_ERRORS) return
        seenErrorKinds += error.kind.wireName
        errors += mapOf("type" to error.kind.wireName, "message" to (error.message ?: "").take(500))
    }

    @Synchronized
    fun recordMissingKey(key: String, language: String?) {
        if (!enabled || missing.size >= MAX_MISSING_KEYS) return
        val id = "${language ?: ""}\u0000$key"
        if (id !in missing) {
            val entry = HashMap<String, String>()
            entry["key"] = key
            if (language != null) entry["language"] = language
            missing[id] = entry
        }
    }

    /**
     * A key the live strings did not have, so the app showed its own text for
     * it, which [value] reads (unformatted; empty for a plural). Once per key
     * and language per start, so [value] is read once, not on every lookup.
     */
    @Synchronized
    fun recordFallbackKey(key: String, language: String, value: () -> String) {
        val id = "$language\u0000$key"
        if (!enabled || id in seenFallback || seenFallback.size >= MAX_FALLBACK_KEYS) return
        seenFallback += id
        fallback[id] = mapOf("key" to key, "language" to language, "value" to value().take(MAX_FALLBACK_VALUE_LENGTH))
    }

    /** Everything buffered, cleared. Put it back with [restore] if sending fails. */
    @Synchronized
    fun drain(): Report {
        val out = Report(errors.toList(), missing.values.toList(), fallback.values.toList())
        errors.clear()
        missing.clear()
        fallback.clear()
        return out
    }

    @Synchronized
    fun restore(report: Report) {
        if (!enabled) return
        errors.addAll(0, report.errors)
        for (entry in report.missingKeys) {
            val id = "${entry["language"] ?: ""}\u0000${entry["key"] ?: ""}"
            missing.putIfAbsent(id, entry)
        }
        for (entry in report.fallbackKeys) {
            val id = "${entry["language"] ?: ""}\u0000${entry["key"] ?: ""}"
            fallback.putIfAbsent(id, entry)
        }
    }

    val isEmpty: Boolean
        @Synchronized get() = errors.isEmpty() && missing.isEmpty() && fallback.isEmpty()

    data class Report(
        val errors: List<Map<String, String>> = emptyList(),
        val missingKeys: List<Map<String, String>> = emptyList(),
        val fallbackKeys: List<Map<String, String>> = emptyList(),
    )

    companion object {
        const val MAX_ERRORS = 20
        const val MAX_MISSING_KEYS = 200
        const val MAX_FALLBACK_KEYS = 500
        /** The server keeps this much of a text; there is no use sending more. */
        const val MAX_FALLBACK_VALUE_LENGTH = 1000
    }
}
