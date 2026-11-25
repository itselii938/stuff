package com.yilai.pao.data.db

data class RunEntity(
    val id: Long = 0,
    val startTimeMillis: Long,
    val endTimeMillis: Long = 0,
    val durationMillis: Long = 0,
    val distanceMeters: Double = 0.0,
    val avgPaceSecPerKm: Int = 0,
    val maxSpeedMps: Double = 0.0,
    val totalSteps: Int = 0,
    val avgCadenceSpm: Int = 0,
    val elevationGainMeters: Double = 0.0,
    val caloriesBurned: Int = 0,
    val avgVerticalOscillation: Double = 0.0,
    val avgTemperature: Float = 0f,
    val avgHumidity: Float = 0f,
    val avgLightLux: Float = 0f,
    val aiInsightsText: String? = null,
    val isCompleted: Boolean = false
)
