package com.chevstrap.rbx.utility.fflags

/**
 * Pure validation helpers for FastFlags. Kept free of Android dependencies so the behaviour can
 * be unit tested without an emulator.
 */
object FastFlagValidator {

    fun isWellFormedName(name: String): Boolean = name.matches(Regex("[A-Za-z][A-Za-z0-9]*"))

    fun isAllowed(name: String, allowlist: Set<String>, validationEnabled: Boolean): Boolean {
        if (!validationEnabled) return true
        return allowlist.contains(name.trim())
    }

    fun disallowedFlags(
        flags: Map<String, String>,
        allowlist: Set<String>,
        validationEnabled: Boolean = true
    ): List<String> {
        if (!validationEnabled) return emptyList()
        return flags.keys
            .map { it.trim() }
            .filter { it.isNotEmpty() && !allowlist.contains(it) }
            .distinct()
            .sorted()
    }

    fun hasDisallowed(flags: Map<String, String>, allowlist: Set<String>): Boolean =
        flags.isNotEmpty() && disallowedFlags(flags, allowlist, true).isNotEmpty()

    /** Drops every flag that is not on the allowlist. Duplicate/blank keys are handled. */
    fun clean(flags: Map<String, String>, allowlist: Set<String>): Map<String, String> {
        val cleaned = LinkedHashMap<String, String>()
        flags.forEach { (key, value) ->
            val trimmed = key.trim()
            if (trimmed.isNotEmpty() && allowlist.contains(trimmed)) {
                cleaned[trimmed] = value
            }
        }
        return cleaned
    }

    fun summary(
        flags: Map<String, String>,
        allowlist: Set<String>,
        validationEnabled: Boolean
    ): String {
        if (!validationEnabled) return "Allowlist validation is off"
        if (flags.isEmpty()) return "No flags to validate"
        val invalid = disallowedFlags(flags, allowlist, true)
        return if (invalid.isEmpty()) {
            "All ${flags.size} flags are allowed"
        } else {
            "${invalid.size} of ${flags.size} flags are not on the allowlist"
        }
    }
}
