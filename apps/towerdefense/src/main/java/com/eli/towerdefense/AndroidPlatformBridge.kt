package com.eli.towerdefense

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import com.eli.towerdefense.core.platform.HapticKind
import com.eli.towerdefense.core.platform.PlatformBridge

class AndroidPlatformBridge(
    context: Context,
    private val isHapticsEnabled: () -> Boolean
) : PlatformBridge {
    private val appContext = context.applicationContext
    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator

    @Volatile
    var panicButtonEnabled: Boolean = true
        private set

    override fun triggerHaptic(kind: HapticKind) {
        if (!isHapticsEnabled() || vibrator == null || !vibrator.hasVibrator()) return
        val effect = when (kind) {
            HapticKind.LIGHT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            HapticKind.MEDIUM -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            HapticKind.HEAVY -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            HapticKind.WARNING -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
        vibrator.vibrate(effect)
    }

    override fun setPanicButtonEnabled(enabled: Boolean) {
        panicButtonEnabled = enabled
    }

    override fun onRunFinished(victory: Boolean) {
        runCatching {
            com.yilai.stuff.core.telemetry.StuffTelemetry
                .recordTowerDefenseResult(appContext, victory)
        }
    }
}
