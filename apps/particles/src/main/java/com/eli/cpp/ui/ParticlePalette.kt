package com.eli.cpp.ui

import androidx.compose.ui.graphics.Color

/** Fluid colours handed to the renderer. Simulation data, not interface chrome. */
object ParticlePalette {
    val Blue = Color(0xFF3380FF)
    val Orange = Color(0xFFFF4500)
    val Green = Color(0xFF32CD32)
    val White = Color.White
    val Magenta = Color.Magenta

    val Navy = Color(0xFF001A33)
    val Charcoal = Color(0xFF333333)

    val particleColors: List<Pair<String, Color>> = listOf(
        "Blue" to Blue,
        "Orange" to Orange,
        "Green" to Green,
        "White" to White,
        "Magenta" to Magenta
    )

    val backgroundColors: List<Pair<String, Color>> = listOf(
        "Black" to Color.Black,
        "Navy" to Navy,
        "Grey" to Charcoal
    )
}
