package com.chevstrap.rbx.utility.fflags

data class FastFlagPreview(
    val added: Map<String, String>,
    val changed: Map<String, Pair<String, String>>,
    val unchanged: Set<String>,
    val unlisted: Set<String>,
    val invalidNames: Set<String>
) {
    val hasChanges: Boolean get() = added.isNotEmpty() || changed.isNotEmpty()
    val hasErrors: Boolean get() = invalidNames.isNotEmpty()

    fun summary(): String = buildString {
        append("${added.size} new · ${changed.size} changed · ${unchanged.size} unchanged")
        if (unlisted.isNotEmpty()) append("\n${unlisted.size} flag(s) are not in the current reference list.")
        if (changed.isNotEmpty()) append("\nChanged keys replace the currently saved values.")
        if (invalidNames.isNotEmpty()) append("\n${invalidNames.size} malformed flag name(s) must be fixed before applying.")
    }

    companion object {
        fun compare(
            current: Map<String, String>,
            proposed: Map<String, String>,
            allowlist: Set<String>,
            validateAllowlist: Boolean
        ): FastFlagPreview {
            val added = LinkedHashMap<String, String>()
            val changed = LinkedHashMap<String, Pair<String, String>>()
            val unchanged = LinkedHashSet<String>()
            proposed.forEach { (name, value) ->
                val old = current[name]
                when {
                    old == null -> added[name] = value
                    old == value -> unchanged.add(name)
                    else -> changed[name] = old to value
                }
            }
            val unlisted = if (validateAllowlist) proposed.keys.filterNotTo(LinkedHashSet()) { it in allowlist } else emptySet()
            val invalid = proposed.keys.filterNotTo(LinkedHashSet()) { FastFlagValidator.isWellFormedName(it) }
            return FastFlagPreview(added, changed, unchanged, unlisted, invalid)
        }
    }
}
