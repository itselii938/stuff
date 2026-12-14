package com.eli.screentime.data.usage

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Calendar

data class BatteryAndBackgroundReport(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val temperatureC: Float = 0f,
    val healthLabel: String = "Good",
    val totalForegroundMillis: Long = 0L,
    val totalBackgroundMillis: Long = 0L,
    val backgroundByPackage: Map<String, Long> = emptyMap()
)

object BatteryAndBackgroundHelper {

    fun collectToday(context: Context): BatteryAndBackgroundReport {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
            ?: BatteryManager.BATTERY_HEALTH_GOOD
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Normal"
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = System.currentTimeMillis()

        var fgTotal = 0L
        var bgTotal = 0L
        val bgMap = mutableMapOf<String, Long>()

        if (usm != null) {
            runCatching {
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now).orEmpty()
                for (s in stats) {
                    val fg = s.totalTimeInForeground.coerceAtLeast(0L)
                    val bg = s.totalTimeForegroundServiceUsed.coerceAtLeast(0L)
                    fgTotal += fg
                    bgTotal += bg
                    if (bg > 0L) {
                        bgMap[s.packageName] = (bgMap[s.packageName] ?: 0L) + bg
                    }
                }
            }
        }

        return BatteryAndBackgroundReport(
            batteryPercent = pct,
            isCharging = isCharging,
            temperatureC = tempTenths / 10f,
            healthLabel = healthLabel,
            totalForegroundMillis = fgTotal,
            totalBackgroundMillis = bgTotal,
            backgroundByPackage = bgMap
        )
    }
}
