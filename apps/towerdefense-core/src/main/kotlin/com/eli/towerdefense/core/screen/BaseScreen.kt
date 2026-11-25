package com.eli.towerdefense.core.screen

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.viewport.FitViewport
import com.eli.towerdefense.core.TowerDefenseGame
import com.eli.towerdefense.core.model.WorldMetrics

abstract class BaseScreen(protected val game: TowerDefenseGame) : ScreenAdapter() {
    protected val camera = OrthographicCamera()
    protected val viewport = FitViewport(WorldMetrics.WORLD_WIDTH, WorldMetrics.WORLD_HEIGHT, camera)
    private val tmpVec = Vector2()

    override fun show() {
        viewport.update(Gdx.graphics.width, Gdx.graphics.height, true)
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer != 0) return false
                unproject(screenX, screenY)
                return onTouchDown(tmpVec.x, tmpVec.y)
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if (pointer != 0) return false
                unproject(screenX, screenY)
                return onTouchDragged(tmpVec.x, tmpVec.y)
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer != 0) return false
                unproject(screenX, screenY)
                return onTouchUp(tmpVec.x, tmpVec.y)
            }

            override fun keyDown(keycode: Int): Boolean {
                if (keycode == Input.Keys.BACK || keycode == Input.Keys.ESCAPE) {
                    return onBackPressed()
                }
                return false
            }
        }
    }

    private fun unproject(screenX: Int, screenY: Int) {
        tmpVec.set(screenX.toFloat(), screenY.toFloat())
        viewport.unproject(tmpVec)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
    }

    protected fun clearScreen(r: Float = 0.05f, g: Float = 0.07f, b: Float = 0.09f) {
        Gdx.gl.glClearColor(r, g, b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
    }

    protected fun beginDraw() {
        camera.update()
        game.batch.projectionMatrix = camera.combined
        game.batch.begin()
    }

    protected fun endDraw() {
        game.batch.end()
    }

    protected fun Rect(x: Float, y: Float, w: Float, h: Float) = Rectangle(x, y, w, h)

    open fun onTouchDown(wx: Float, wy: Float): Boolean = false
    open fun onTouchDragged(wx: Float, wy: Float): Boolean = false
    open fun onTouchUp(wx: Float, wy: Float): Boolean = false
    open fun onBackPressed(): Boolean = false
}
