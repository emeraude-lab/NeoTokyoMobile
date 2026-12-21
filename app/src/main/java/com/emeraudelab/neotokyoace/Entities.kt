package com.emeraudelab.neotokyoace

import android.graphics.Color
import android.graphics.RectF

enum class GameState {
    TITLE,
    PLAYING,
    PAUSED,
    GAME_OVER
}

enum class EnemyKind {
    DRONE,
    RUSHER,
    BOSS
}

enum class PowerUpKind {
    HEAL,
    TRIPLE_SHOT,
    OVERDRIVE
}

class Player {
    var x = 180f
    var y = 360f
    val width = 126f
    val height = 64f
    var tilt = 0f

    var hp = 5
    val maxHp = 5
    var invincibleTimer = 0f
    var fireCooldown = 0f
    var tripleShotTimer = 0f

    var dashTimer = 0f
    var dashCooldown = 0f
    val dashDuration = 0.18f
    val dashCooldownMax = 1.35f
    var dashDirX = 1f
    var dashDirY = 0f

    var overdrive = 60f
    val maxOverdrive = 100f

    fun getHitbox(out: RectF): RectF {
        out.set(x - width * 0.28f, y - height * 0.26f, x + width * 0.28f, y + height * 0.26f)
        return out
    }
}

data class AfterImage(
    var x: Float,
    var y: Float,
    var alpha: Float,
    var tilt: Float
)

data class Bullet(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var damage: Int,
    var fromPlayer: Boolean,
    var coreColor: Int = Color.WHITE,
    var glowColor: Int = Color.CYAN
)

class Enemy(
    val kind: EnemyKind,
    var x: Float,
    var y: Float,
    var baseY: Float,
    var vx: Float,
    val width: Float,
    val height: Float,
    var hp: Int,
    val maxHp: Int,
    val scoreValue: Int,
    var phase: Float,
    var fireTimer: Float,
    var entering: Boolean = false
) {
    var hitFlashTimer = 0f
    var patternStep = 0

    fun getHitbox(out: RectF): RectF {
        val fx = if (kind == EnemyKind.BOSS) 0.36f else 0.38f
        val fy = 0.36f
        out.set(x - width * fx, y - height * fy, x + width * fx, y + height * fy)
        return out
    }
}

class ExplosionAnim(
    val x: Float,
    val y: Float,
    val size: Float,
    val duration: Float
) {
    var time = 0f
    val finished: Boolean get() = time >= duration
    val frameIndex: Int get() = ((time / duration) * 8f).toInt().coerceIn(0, 7)
}

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var size: Float,
    var life: Float,
    val maxLife: Float,
    val color: Int
)

data class Shockwave(
    val x: Float,
    val y: Float,
    var radius: Float,
    val maxRadius: Float,
    var alpha: Float,
    val color: Int
)

data class FloatingText(
    var x: Float,
    var y: Float,
    val vy: Float,
    val text: String,
    val color: Int,
    var life: Float,
    val maxLife: Float,
    val scale: Float = 1f
)

data class PowerUp(
    val kind: PowerUpKind,
    var x: Float,
    val y: Float,
    val vx: Float,
    var bobPhase: Float
)

data class CherryPetal(
    var x: Float,
    var y: Float,
    val speedX: Float,
    val speedY: Float,
    val size: Float,
    var angle: Float,
    val spin: Float,
    val alpha: Float
)
