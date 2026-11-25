package com.eli.towerdefense.core.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Music
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.utils.Disposable
import kotlin.random.Random

enum class SoundId(val filePath: String, val minCooldownSec: Float = 0.05f, val pitchJitter: Float = 0.07f) {
    SENTRY("audio/sfx_sentry.wav", 0.065f, 0.10f),
    SNIPER("audio/sfx_sniper.wav", 0.09f, 0.06f),
    CANNON("audio/sfx_cannon.wav", 0.10f, 0.07f),
    EXPLOSION("audio/sfx_explosion.wav", 0.08f, 0.10f),
    MISSILE("audio/sfx_missile.wav", 0.08f, 0.08f),
    CRYO("audio/sfx_cryo.wav", 0.12f, 0.08f),
    EMP("audio/sfx_emp.wav", 0.10f, 0.09f),
    MINE("audio/sfx_mine.wav", 0.09f, 0.09f),
    PLACE("audio/sfx_place.wav", 0.05f, 0.04f),
    UPGRADE("audio/sfx_upgrade.wav", 0.06f, 0.03f),
    SELL("audio/sfx_sell.wav", 0.06f, 0.04f),
    UI_CLICK("audio/sfx_ui_click.wav", 0.04f, 0.03f),
    UI_DENY("audio/sfx_ui_deny.wav", 0.08f, 0.0f),
    WAVE_START("audio/sfx_wave_start.wav", 0.25f, 0.0f),
    LEAK("audio/sfx_leak.wav", 0.20f, 0.03f),
    BOSS("audio/sfx_boss.wav", 0.40f, 0.0f),
    VICTORY("audio/sfx_victory.wav", 0.50f, 0.0f),
    DEFEAT("audio/sfx_defeat.wav", 0.50f, 0.0f)
}

enum class BgmMode(val filePath: String?) {
    NONE(null),
    PREP("audio/bgm_prep.ogg"),
    COMBAT("audio/bgm_combat.ogg"),
    BOSS("audio/bgm_boss.ogg")
}

interface AudioController : Disposable {
    fun playSfx(id: SoundId, volumeScale: Float = 1f)
    fun setBgmMode(mode: BgmMode)
    fun update(delta: Float)
    fun setVolumes(sfxVolume: Float, musicVolume: Float)
}

object NoOpAudioController : AudioController {
    override fun playSfx(id: SoundId, volumeScale: Float) = Unit
    override fun setBgmMode(mode: BgmMode) = Unit
    override fun update(delta: Float) = Unit
    override fun setVolumes(sfxVolume: Float, musicVolume: Float) = Unit
    override fun dispose() = Unit
}

class LibGdxAudioController(
    private var sfxVolume: Float = 0.85f,
    private var musicVolume: Float = 0.65f
) : AudioController {
    private val sounds = mutableMapOf<SoundId, Sound>()
    private val lastPlayedAt = mutableMapOf<SoundId, Float>()
    private var elapsed = 0f

    private val musics = mutableMapOf<BgmMode, Music>()
    private var activeBgm: BgmMode = BgmMode.NONE
    private var targetBgm: BgmMode = BgmMode.NONE
    private var fadeAlpha = 1f

    fun loadAll() {
        SoundId.entries.forEach { id ->
            val file = Gdx.files.internal(id.filePath)
            if (file.exists()) {
                sounds[id] = Gdx.audio.newSound(file)
            }
        }
        BgmMode.entries.forEach { mode ->
            val path = mode.filePath ?: return@forEach
            val file = Gdx.files.internal(path)
            if (file.exists()) {
                val music = Gdx.audio.newMusic(file)
                music.isLooping = true
                music.volume = 0f
                musics[mode] = music
            }
        }
    }

    override fun playSfx(id: SoundId, volumeScale: Float) {
        if (sfxVolume <= 0.01f) return
        val sound = sounds[id] ?: return
        val prev = lastPlayedAt[id] ?: -99f
        if (elapsed - prev < id.minCooldownSec) return
        lastPlayedAt[id] = elapsed
        val pitch = if (id.pitchJitter > 0f) {
            1f + (Random.nextFloat() * 2f - 1f) * id.pitchJitter
        } else 1f
        sound.play((sfxVolume * volumeScale).coerceIn(0f, 1f), pitch, 0f)
    }

    override fun setBgmMode(mode: BgmMode) {
        if (targetBgm == mode) return
        if (targetBgm != activeBgm) {
            musics[targetBgm]?.let { prevCandidate ->
                if (prevCandidate.isPlaying) prevCandidate.pause()
            }
        }
        targetBgm = mode
        fadeAlpha = 0f
        if (mode != BgmMode.NONE && mode != activeBgm) {
            val next = musics[mode]
            if (next != null && !next.isPlaying && musicVolume > 0.01f) {
                next.volume = 0f
                next.play()
            }
        }
    }

    override fun update(delta: Float) {
        val dt = delta.coerceIn(0f, 0.1f)
        elapsed += dt
        for ((mode, music) in musics) {
            if (mode != activeBgm && mode != targetBgm && music.isPlaying) {
                music.pause()
            }
        }
        if (activeBgm != targetBgm) {
            fadeAlpha = (fadeAlpha + dt * 1.4f).coerceAtMost(1f)
            val prevMusic = musics[activeBgm]
            val nextMusic = musics[targetBgm]
            prevMusic?.volume = musicVolume * (1f - fadeAlpha)
            if (nextMusic != null) {
                if (musicVolume <= 0.01f) {
                    if (nextMusic.isPlaying) nextMusic.pause()
                } else {
                    if (!nextMusic.isPlaying) nextMusic.play()
                    nextMusic.volume = musicVolume * fadeAlpha
                }
            }
            if (fadeAlpha >= 1f) {
                prevMusic?.pause()
                activeBgm = targetBgm
            }
        } else {
            val cur = musics[activeBgm]
            if (cur != null) {
                if (musicVolume <= 0.01f) {
                    if (cur.isPlaying) cur.pause()
                } else {
                    if (!cur.isPlaying) cur.play()
                    cur.volume = musicVolume
                }
            }
        }
    }

    override fun setVolumes(sfxVolume: Float, musicVolume: Float) {
        this.sfxVolume = sfxVolume.coerceIn(0f, 1f)
        this.musicVolume = musicVolume.coerceIn(0f, 1f)
    }

    override fun dispose() {
        sounds.values.forEach { it.dispose() }
        sounds.clear()
        musics.values.forEach { it.dispose() }
        musics.clear()
    }
}
