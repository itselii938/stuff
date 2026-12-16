package com.eli.cpp.ui

import androidx.compose.ui.graphics.Color

/** Bridge between the Compose surface and the OpenGL simulation in MainActivity. */
interface ParticleEngine {
    fun init(count: Int, width: Float, height: Float)
    fun step()
    fun render()
    fun resize(width: Int, height: Int)
    fun setParticleCount(count: Int)
    fun setInteraction(id: Int, x: Float, y: Float, active: Boolean)
    fun setCutout(left: Float, top: Float, right: Float, bottom: Float)
    fun setInteractionType(repulsive: Boolean)
    fun setBackgroundColor(color: Color)
    fun setParticleColor(color: Color)
    fun setQuality(level: Int)
    fun setViscosity(viscosity: Float)
}
