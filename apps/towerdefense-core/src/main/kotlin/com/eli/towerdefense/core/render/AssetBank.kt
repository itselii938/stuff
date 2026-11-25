package com.eli.towerdefense.core.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.utils.Disposable
import space.earlygrey.shapedrawer.ShapeDrawer

class AssetBank : Disposable {
    val atlas: TextureAtlas = TextureAtlas(Gdx.files.internal("atlas/game.atlas"))
    private val regionCache = mutableMapOf<String, TextureRegion>()

    val whitePixelRegion: TextureRegion
    val panelPatch: NinePatch
    val buttonPatch: NinePatch
    val buttonActivePatch: NinePatch
    val titleFont: BitmapFont
    val headingFont: BitmapFont
    val bodyFont: BitmapFont
    val smallFont: BitmapFont
    val monoFont: BitmapFont
    val monoSmallFont: BitmapFont

    init {
        val rawWhite = atlas.findRegion("white_pixel")
        // Sub-sample inner 2x2 pixels to prevent linear filtering edge bleeding
        whitePixelRegion = TextureRegion(
            rawWhite.texture,
            rawWhite.regionX + 2,
            rawWhite.regionY + 2,
            4,
            4
        )
        panelPatch = NinePatch(region("ui_panel"), 16, 16, 16, 16)
        buttonPatch = NinePatch(region("ui_button"), 16, 16, 16, 16)
        buttonActivePatch = NinePatch(region("ui_button_active"), 16, 16, 16, 16)

        titleFont = buildFont("fonts/SourceSansPro-Bold.ttf", 72, shadow = true, border = 2.5f)
        headingFont = buildFont("fonts/SourceSansPro-Bold.ttf", 34, shadow = true, border = 1.5f)
        bodyFont = buildFont("fonts/SourceSansPro-SemiBold.ttf", 24, shadow = false, border = 1.0f)
        smallFont = buildFont("fonts/SourceSansPro-Regular.ttf", 19, shadow = false, border = 0.8f)
        monoFont = buildFont("fonts/JetBrainsMono-Bold.ttf", 26, shadow = true, border = 1.2f)
        monoSmallFont = buildFont("fonts/JetBrainsMono-Bold.ttf", 18, shadow = false, border = 1.0f)
    }

    private fun buildFont(path: String, size: Int, shadow: Boolean, border: Float): BitmapFont {
        val gen = FreeTypeFontGenerator(Gdx.files.internal(path))
        val param = FreeTypeFontGenerator.FreeTypeFontParameter().apply {
            this.size = size
            color = Color.WHITE
            minFilter = Texture.TextureFilter.Linear
            magFilter = Texture.TextureFilter.Linear
            if (border > 0f) {
                borderWidth = border
                borderColor = Color(0.05f, 0.07f, 0.10f, 0.88f)
            }
            if (shadow) {
                shadowOffsetX = 2
                shadowOffsetY = 2
                shadowColor = Color(0f, 0f, 0f, 0.55f)
            }
        }
        val font = gen.generateFont(param)
        gen.dispose()
        return font
    }

    fun region(name: String): TextureRegion =
        regionCache.getOrPut(name) {
            atlas.findRegion(name) ?: whitePixelRegion
        }

    fun createShapeDrawer(batch: SpriteBatch): ShapeDrawer = ShapeDrawer(batch, whitePixelRegion)

    override fun dispose() {
        atlas.dispose()
        titleFont.dispose()
        headingFont.dispose()
        bodyFont.dispose()
        smallFont.dispose()
        monoFont.dispose()
        monoSmallFont.dispose()
    }
}

object UiText {
    private val layout = GlyphLayout()

    fun drawCentered(batch: SpriteBatch, font: BitmapFont, text: String, cx: Float, cy: Float, color: Color = Color.WHITE) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, cx - layout.width * 0.5f, cy + layout.height * 0.5f)
    }

    fun drawLeft(batch: SpriteBatch, font: BitmapFont, text: String, x: Float, cy: Float, color: Color = Color.WHITE) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, x, cy + layout.height * 0.5f)
    }

    fun drawRight(batch: SpriteBatch, font: BitmapFont, text: String, rightX: Float, cy: Float, color: Color = Color.WHITE) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, rightX - layout.width, cy + layout.height * 0.5f)
    }

    fun drawWrapped(batch: SpriteBatch, font: BitmapFont, text: String, x: Float, topY: Float, maxWidth: Float, color: Color = Color.WHITE) {
        font.color = color
        layout.setText(font, text, color, maxWidth, com.badlogic.gdx.utils.Align.left, true)
        font.draw(batch, layout, x, topY)
    }
}
