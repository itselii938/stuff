package com.eli.towerdefense.core.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import space.earlygrey.shapedrawer.ShapeDrawer
import kotlin.math.cos
import kotlin.math.sin

object TacticalShapes {
    fun drawDashedCircle(sd: ShapeDrawer, cx: Float, cy: Float, radius: Float, color: Color, segments: Int = 44, thickness: Float = 2.5f) {
        sd.setColor(color)
        val step = (Math.PI * 2.0) / segments
        for (i in 0 until segments step 2) {
            val a1 = i * step
            val a2 = (i + 1) * step
            sd.line(
                cx + cos(a1).toFloat() * radius,
                cy + sin(a1).toFloat() * radius,
                cx + cos(a2).toFloat() * radius,
                cy + sin(a2).toFloat() * radius,
                thickness
            )
        }
    }

    fun drawSpriteCentered(
        batch: SpriteBatch,
        region: TextureRegion,
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        rotationDeg: Float = 0f,
        tint: Color = Color.WHITE
    ) {
        batch.color = tint
        batch.draw(
            region,
            cx - width * 0.5f,
            cy - height * 0.5f,
            width * 0.5f,
            height * 0.5f,
            width,
            height,
            1f,
            1f,
            rotationDeg
        )
        batch.color = Color.WHITE
    }

    fun drawPanel(batch: SpriteBatch, assets: AssetBank, x: Float, y: Float, w: Float, h: Float, active: Boolean = false, tint: Color = Color.WHITE) {
        val patch = if (active) assets.buttonActivePatch else assets.panelPatch
        batch.color = tint
        if (w >= 34f && h >= 34f) {
            patch.draw(batch, x, y, w, h)
        } else {
            val reg = assets.region(if (active) "ui_button_active" else "ui_panel")
            batch.draw(reg, x, y, w, h)
        }
        batch.color = Color.WHITE
    }

    fun drawButton(batch: SpriteBatch, assets: AssetBank, x: Float, y: Float, w: Float, h: Float, active: Boolean = false, enabled: Boolean = true) {
        val patch = if (active) assets.buttonActivePatch else assets.buttonPatch
        batch.color = if (enabled) Color.WHITE else Color(0.55f, 0.55f, 0.58f, 0.8f)
        if (w >= 34f && h >= 34f) {
            patch.draw(batch, x, y, w, h)
        } else {
            val reg = assets.region(if (active) "ui_button_active" else "ui_button")
            batch.draw(reg, x, y, w, h)
        }
        batch.color = Color.WHITE
    }

    fun drawStar(
        sd: ShapeDrawer,
        cx: Float,
        cy: Float,
        outerR: Float,
        filled: Boolean,
        fillColor: Color = Color(1f, 0.85f, 0.25f, 1f),
        emptyColor: Color = Color(0.28f, 0.36f, 0.45f, 0.85f),
        outlineColor: Color = Color(1f, 0.94f, 0.55f, 0.9f)
    ) {
        val innerR = outerR * 0.44f
        val pts = FloatArray(20)
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = (Math.PI * 0.5 + i * (Math.PI / 5.0)).toFloat()
            pts[i * 2] = cx + cos(angle) * r
            pts[i * 2 + 1] = cy + sin(angle) * r
        }
        val bodyCol = if (filled) fillColor else emptyColor
        sd.setColor(bodyCol)
        for (i in 0 until 10) {
            val n = (i + 1) % 10
            sd.filledTriangle(cx, cy, pts[i * 2], pts[i * 2 + 1], pts[n * 2], pts[n * 2 + 1])
        }
        val rim = if (filled) outlineColor else Color(0.45f, 0.55f, 0.65f, 0.8f)
        sd.setColor(rim)
        for (i in 0 until 10) {
            val n = (i + 1) % 10
            sd.line(pts[i * 2], pts[i * 2 + 1], pts[n * 2], pts[n * 2 + 1], 1.8f)
        }
    }
}
