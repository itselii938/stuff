package com.yilai.pao.data.db

data class LocationPointEntity(
    val id: Long = 0,
    val runId: Long,
    val timestampMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double = 0.0,
    val speedMps: Float = 0f,
    val stepCountAtPoint: Int = 0,
    val cadenceSpm: Int = 0,
    val verticalOscillation: Double = 0.0,
    val temperature: Float = 0f,
    val lightLux: Float = 0f
)
