package com.chevstrap.rbx.models.persistable

import kotlinx.serialization.Serializable

@Serializable

@Serializable
    var type: MacroActionType = MacroActionType.TAP,
    var x: Float = 0.5f,
    var y: Float = 0.5f,
    var endX: Float = 0.5f,
    var endY: Float = 0.5f,
    var durationMs: Int = 80
)

@Serializable
    var id: String,
    var name: String,
    var steps: List<MacroStep> = emptyList(),
    /** -1 repeats until stopped; positive values are bounded. */
    var repeatCount: Int = 1
)
