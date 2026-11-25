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
}

object NoOpPlatformBridge : PlatformBridge {
    override fun triggerHaptic(kind: HapticKind) = Unit
    override fun setPanicButtonEnabled(enabled: Boolean) = Unit
}
