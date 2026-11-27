package com.yilai.stuff.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Condition driven card colours. The same mapping feeds the launcher widget and the
 * weather app hero so the two never disagree about what the sky looks like.
 */
enum class StuffWeatherMood { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

object StuffWeatherPalette {

    fun moodFor(wmoCode: Int): StuffWeatherMood = when (wmoCode) {
        0 -> StuffWeatherMood.CLEAR
        1, 2 -> StuffWeatherMood.PARTLY
        3 -> StuffWeatherMood.CLOUDY
        45, 48 -> StuffWeatherMood.FOG
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> StuffWeatherMood.RAIN
        71, 73, 75, 77, 85, 86 -> StuffWeatherMood.SNOW
        95, 96, 99 -> StuffWeatherMood.STORM
        else -> StuffWeatherMood.CLOUDY
    }

    fun gradient(mood: StuffWeatherMood, isDay: Boolean, dark: Boolean): Pair<Color, Color> {
        if (dark) return when (mood) {
            StuffWeatherMood.CLEAR ->
                if (isDay) Color(0xFF1E3A5F) to Color(0xFF31567F)
                else Color(0xFF101A28) to Color(0xFF26374D)
            StuffWeatherMood.PARTLY -> Color(0xFF23303F) to Color(0xFF3A4A5C)
            StuffWeatherMood.CLOUDY -> Color(0xFF25292E) to Color(0xFF3A4047)
            StuffWeatherMood.FOG -> Color(0xFF2C3035) to Color(0xFF42474D)
            StuffWeatherMood.RAIN -> Color(0xFF1B2F40) to Color(0xFF2F4A60)
            StuffWeatherMood.SNOW -> Color(0xFF25313B) to Color(0xFF41535F)
            StuffWeatherMood.STORM -> Color(0xFF242237) to Color(0xFF3C3A55)
        }
        return when (mood) {
            StuffWeatherMood.CLEAR ->
                if (isDay) Color(0xFF7FB0E4) to Color(0xFFD8E7F6)
                else Color(0xFF2A3B57) to Color(0xFF5A6F8C)
            StuffWeatherMood.PARTLY -> Color(0xFFA9C4DC) to Color(0xFFE3ECF3)
            StuffWeatherMood.CLOUDY -> Color(0xFFB9C1CB) to Color(0xFFE6E9ED)
            StuffWeatherMood.FOG -> Color(0xFFCDD2D8) to Color(0xFFF0F2F4)
            StuffWeatherMood.RAIN -> Color(0xFF6C8AA6) to Color(0xFFA9BFD1)
            StuffWeatherMood.SNOW -> Color(0xFFDDE9F5) to Color(0xFFFDFEFF)
            StuffWeatherMood.STORM -> Color(0xFF5A5F7E) to Color(0xFF8E93AC)
        }
    }

    /** Text that stays readable on both ends of the gradient. */
    fun contentColor(start: Color, end: Color): Color {
        val avg = (start.luminance() + end.luminance()) / 2f
        return if (avg > 0.55f) Color(0xFF10233A) else Color.White
    }
}
