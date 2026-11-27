package com.eli.towerdefense.core.platform

enum class HapticKind {
    LIGHT,
    MEDIUM,
    HEAVY,
    WARNING
}

interface PlatformBridge {
    fun triggerHaptic(kind: HapticKind)
    fun setPanicButtonEnabled(enabled: Boolean)

    /** Called once when a run ends, so hosts can record the outcome locally. */
    fun onRunFinished(victory: Boolean) = Unit
}

object NoOpPlatformBridge : PlatformBridge {
    override fun triggerHaptic(kind: HapticKind) = Unit
    override fun setPanicButtonEnabled(enabled: Boolean) = Unit
}
