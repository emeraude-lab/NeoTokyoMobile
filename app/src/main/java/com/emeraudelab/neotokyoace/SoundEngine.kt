package com.emeraudelab.neotokyoace

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

class SoundEngine(context: Context) {
    var enabled: Boolean = true

    private val soundPool: SoundPool
    private val laserId: Int
    private val explosionId: Int
    private val hitId: Int
    private val powerUpId: Int
    private val ultimateId: Int
    private val bossWarnId: Int

    private var lastLaserMs = 0L
    private var lastHitMs = 0L

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()

        laserId = soundPool.load(context, R.raw.laser, 1)
        explosionId = soundPool.load(context, R.raw.explosion, 1)
        hitId = soundPool.load(context, R.raw.hit, 1)
        powerUpId = soundPool.load(context, R.raw.powerup, 1)
        ultimateId = soundPool.load(context, R.raw.ultimate, 1)
        bossWarnId = soundPool.load(context, R.raw.boss_warn, 1)
    }

    fun playLaser() {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (now - lastLaserMs < 95L) return
        lastLaserMs = now
        soundPool.play(laserId, 0.55f, 0.55f, 1, 0, 1f)
    }

    fun playHit() {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (now - lastHitMs < 70L) return
        lastHitMs = now
        soundPool.play(hitId, 0.5f, 0.5f, 1, 0, 1f)
    }

    fun playExplosion() {
        if (!enabled) return
        soundPool.play(explosionId, 0.85f, 0.85f, 2, 0, 1f)
    }

    fun playPowerUp() {
        if (!enabled) return
        soundPool.play(powerUpId, 0.8f, 0.8f, 2, 0, 1f)
    }

    fun playUltimate() {
        if (!enabled) return
        soundPool.play(ultimateId, 0.9f, 0.9f, 3, 0, 1f)
    }

    fun playBossWarning() {
        if (!enabled) return
        soundPool.play(bossWarnId, 0.85f, 0.85f, 3, 0, 1f)
    }

    fun release() {
        soundPool.release()
    }
}
