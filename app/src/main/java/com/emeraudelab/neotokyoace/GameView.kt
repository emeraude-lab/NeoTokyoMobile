package com.emeraudelab.neotokyoace

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.*
import kotlin.random.Random

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    companion object {
        const val WORLD_W = 1280f
        const val WORLD_H = 720f
    }

    private var gameThread: Thread? = null
    @Volatile private var running = false

    private val sound = SoundEngine(context)
    private val prefs = context.getSharedPreferences("neotokyo_ace_prefs", Context.MODE_PRIVATE)

    // Bitmaps
    private val bgBitmap: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.bg_neotokyo)
    private val heroBitmap: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.hero)
    private val droneBitmap: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.drone)
    private val bossBitmap: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.boss)
    private val explosionSheet: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.explosion)

    // Game state
    private var state = GameState.TITLE
    private val player = Player()
    private val afterImages = ArrayList<AfterImage>()
    private val bullets = ArrayList<Bullet>()
    private val enemies = ArrayList<Enemy>()
    private val explosions = ArrayList<ExplosionAnim>()
    private val particles = ArrayList<Particle>()
    private val shockwaves = ArrayList<Shockwave>()
    private val texts = ArrayList<FloatingText>()
    private val powerUps = ArrayList<PowerUp>()
    private val petals = ArrayList<CherryPetal>()

    private var score = 0
    private var highScore = 0
    private var wave = 1
    private var combo = 0
    private var comboTimer = 0f
    private var enemiesDefeatedInWave = 0
    private var enemiesTargetInWave = 10
    private var bossSpawnedThisWave = false

    private var bgScrollX = 0f
    private var screenShake = 0f
    private var flashAlpha = 0f
    private var bossWarningTimer = 0f
    private var globalTime = 0f
    private var spawnTimer = 0.7f
    private var afterImageTimer = 0f

    // Screen scaling to virtual 1280x720
    private var scaleFactor = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    // Multi-touch controls
    private var dragPointerId = -1
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var moveVelX = 0f
    private var moveVelY = 0f

    // Touch button zones in virtual coordinates (1280x720)
    private val dashBtnX = 1145f
    private val dashBtnY = 605f
    private val dashBtnR = 64f
    private val odBtnX = 1000f
    private val odBtnY = 625f
    private val odBtnR = 60f
    private val pauseBtnRect = RectF(1195f, 102f, 1260f, 152f)
    private val soundBtnRect = RectF(1118f, 102f, 1185f, 152f)

    // Reusable drawing objects
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val playerBox = RectF()
    private val enemyBox = RectF()
    private val puBox = RectF()
    private val flamePath = Path()

    init {
        holder.addCallback(this)
        isFocusable = true
        highScore = prefs.getInt("highscore", 0)
        initPetals()
        resetPlayer()
    }

    private fun initPetals() {
        petals.clear()
        repeat(24) { petals.add(newPetal(randomX = true)) }
    }

    private fun newPetal(randomX: Boolean): CherryPetal {
        return CherryPetal(
            x = if (randomX) Random.nextFloat() * WORLD_W else WORLD_W + Random.nextFloat() * 120f,
            y = Random.nextFloat() * WORLD_H,
            speedX = -(55f + Random.nextFloat() * 75f),
            speedY = 20f + Random.nextFloat() * 42f,
            size = 5f + Random.nextFloat() * 6f,
            angle = Random.nextFloat() * (PI.toFloat() * 2f),
            spin = Random.nextFloat() * 3.5f - 1.75f,
            alpha = 0.45f + Random.nextFloat() * 0.45f
        )
    }

    private fun resetPlayer() {
        player.x = 185f
        player.y = WORLD_H * 0.5f
        player.tilt = 0f
        player.hp = player.maxHp
        player.invincibleTimer = 1.0f
        player.fireCooldown = 0f
        player.tripleShotTimer = 0f
        player.dashTimer = 0f
        player.dashCooldown = 0f
        player.overdrive = 60f
        moveVelX = 0f
        moveVelY = 0f
    }

    private fun startNewGame() {
        score = 0
        wave = 1
        combo = 0
        comboTimer = 0f
        enemiesDefeatedInWave = 0
        enemiesTargetInWave = 10
        bossSpawnedThisWave = false
        spawnTimer = 0.6f
        bossWarningTimer = 0f
        screenShake = 0f
        flashAlpha = 0f

        afterImages.clear()
        bullets.clear()
        enemies.clear()
        explosions.clear()
        particles.clear()
        shockwaves.clear()
        texts.clear()
        powerUps.clear()

        resetPlayer()
        state = GameState.PLAYING
        addFloatingText(WORLD_W * 0.5f, WORLD_H * 0.36f, "VAGUE $wave", Color.rgb(0, 240, 255), 1.6f)
    }

    private fun triggerDash() {
        if (state != GameState.PLAYING) return
        if (player.dashCooldown > 0f || player.dashTimer > 0f) return

        var dx = moveVelX
        var dy = moveVelY
        if (abs(dx) < 5f && abs(dy) < 5f) {
            dx = 1f
            dy = 0f
        }
        val len = max(1f, hypot(dx, dy))
        player.dashDirX = dx / len
        player.dashDirY = dy / len
        player.dashTimer = player.dashDuration
        player.dashCooldown = player.dashCooldownMax
        player.invincibleTimer = max(player.invincibleTimer, player.dashDuration + 0.1f)
        spawnParticles(player.x - 24f, player.y, 14, Color.rgb(0, 240, 255), 240f)
        sound.playLaser()
    }

    private fun triggerOverdrive() {
        if (state != GameState.PLAYING) return
        if (player.overdrive < player.maxOverdrive) return

        player.overdrive = 0f
        player.invincibleTimer = max(player.invincibleTimer, 1.2f)
        screenShake = 18f
        flashAlpha = 0.72f
        sound.playUltimate()

        shockwaves.add(Shockwave(player.x, player.y, 20f, 1100f, 1f, Color.rgb(255, 110, 220)))
        shockwaves.add(Shockwave(player.x, player.y, 10f, 850f, 0.9f, Color.rgb(0, 245, 255)))

        for (i in bullets.indices.reversed()) {
            if (!bullets[i].fromPlayer) {
                spawnParticles(bullets[i].x, bullets[i].y, 3, Color.rgb(255, 160, 220), 120f)
                bullets.removeAt(i)
            }
        }
        for (i in enemies.indices.reversed()) {
            val e = enemies[i]
            e.hp -= if (e.kind == EnemyKind.BOSS) 22 else 999
            e.hitFlashTimer = 0.25f
            if (e.hp <= 0) destroyEnemy(e, i)
        }
        addFloatingText(player.x + 40f, player.y - 48f, "SAKURA OVERDRIVE !", Color.rgb(255, 130, 225), 1.35f)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        resumeGame()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        val sx = width / WORLD_W
        val sy = height / WORLD_H
        scaleFactor = min(sx, sy)
        offsetX = (width - WORLD_W * scaleFactor) * 0.5f
        offsetY = (height - WORLD_H * scaleFactor) * 0.5f
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        pauseGame()
    }

    fun resumeGame() {
        if (running) return
        running = true
        gameThread = Thread(this, "NeoTokyoAceLoop").apply { start() }
    }

    fun pauseGame() {
        running = false
        try {
            gameThread?.join(500)
        } catch (_: InterruptedException) {}
        gameThread = null
    }

    fun releaseResources() {
        pauseGame()
        sound.release()
        bgBitmap.recycle()
        heroBitmap.recycle()
        droneBitmap.recycle()
        bossBitmap.recycle()
        explosionSheet.recycle()
    }

    override fun run() {
        var lastNs = System.nanoTime()
        while (running) {
            val nowNs = System.nanoTime()
            val dt = ((nowNs - lastNs) / 1_000_000_000.0f).coerceAtMost(0.05f)
            lastNs = nowNs

            synchronized(this) {
                update(dt)
            }

            val canvas = holder.lockCanvas()
            if (canvas != null) {
                try {
                    synchronized(this) {
                        drawGame(canvas)
                    }
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
            }

            val frameMs = (System.nanoTime() - nowNs) / 1_000_000L
            val sleepMs = 16L - frameMs
            if (sleepMs > 0L) {
                try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val pointerId = event.getPointerId(idx)

        val vx = (event.getX(idx) - offsetX) / scaleFactor
        val vy = (event.getY(idx) - offsetY) / scaleFactor

        synchronized(this) {
            when (action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (state == GameState.TITLE || state == GameState.GAME_OVER) {
                        startNewGame()
                        return true
                    }
                    if (pauseBtnRect.contains(vx, vy)) {
                        state = if (state == GameState.PLAYING) GameState.PAUSED else GameState.PLAYING
                        return true
                    }
                    if (soundBtnRect.contains(vx, vy)) {
                        sound.enabled = !sound.enabled
                        return true
                    }
                    if (state == GameState.PAUSED) {
                        state = GameState.PLAYING
                        return true
                    }
                    // Check Dash button
                    if (hypot(vx - dashBtnX, vy - dashBtnY) <= dashBtnR * 1.25f) {
                        triggerDash()
                        return true
                    }
                    // Check Overdrive button
                    if (hypot(vx - odBtnX, vy - odBtnY) <= odBtnR * 1.25f) {
                        triggerOverdrive()
                        return true
                    }
                    // Start dragging player ship
                    if (dragPointerId == -1) {
                        dragPointerId = pointerId
                        lastTouchX = vx
                        lastTouchY = vy
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    val pIndex = event.findPointerIndex(dragPointerId)
                    if (pIndex != -1 && state == GameState.PLAYING) {
                        val nx = (event.getX(pIndex) - offsetX) / scaleFactor
                        val ny = (event.getY(pIndex) - offsetY) / scaleFactor
                        val dx = (nx - lastTouchX) * 1.28f
                        val dy = (ny - lastTouchY) * 1.28f
                        if (player.dashTimer <= 0f) {
                            player.x = (player.x + dx).coerceIn(68f, WORLD_W - 90f)
                            player.y = (player.y + dy).coerceIn(52f, WORLD_H - 52f)
                        }
                        moveVelX = dx
                        moveVelY = dy
                        lastTouchX = nx
                        lastTouchY = ny
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    if (pointerId == dragPointerId) {
                        dragPointerId = -1
                        moveVelX = 0f
                        moveVelY = 0f
                    }
                }
            }
        }
        return true
    }

    private fun update(dt: Float) {
        globalTime += dt
        val scrollSpeed = if (state == GameState.PLAYING) 115f + min(wave * 10f, 80f) else 48f
        bgScrollX = (bgScrollX + scrollSpeed * dt) % WORLD_W
        updatePetals(dt)

        if (state != GameState.PLAYING) {
            updateParticles(dt)
            updateExplosions(dt)
            return
        }

        screenShake = max(0f, screenShake - dt * 36f)
        flashAlpha = max(0f, flashAlpha - dt * 2.2f)
        bossWarningTimer = max(0f, bossWarningTimer - dt)
        if (comboTimer > 0f) {
            comboTimer -= dt
            if (comboTimer <= 0f) combo = 0
        }

        updatePlayer(dt)
        updateSpawning(dt)
        updateBullets(dt)
        updateEnemies(dt)
        updatePowerUps(dt)
        updateParticles(dt)
        updateExplosions(dt)
        updateShockwaves(dt)
        updateTexts(dt)
        updateAfterImages(dt)
    }

    private fun updatePetals(dt: Float) {
        for (i in petals.indices) {
            val p = petals[i]
            p.x += p.speedX * dt
            p.y += (p.speedY + sin(globalTime * 2f + i) * 14f) * dt
            p.angle += p.spin * dt
            if (p.x < -20f || p.y > WORLD_H + 20f) {
                petals[i] = newPetal(randomX = false)
            }
        }
    }

    private fun updatePlayer(dt: Float) {
        player.invincibleTimer = max(0f, player.invincibleTimer - dt)
        player.fireCooldown = max(0f, player.fireCooldown - dt)
        player.dashCooldown = max(0f, player.dashCooldown - dt)
        player.tripleShotTimer = max(0f, player.tripleShotTimer - dt)
        player.overdrive = min(player.maxOverdrive, player.overdrive + dt * 2.8f)

        var targetTilt = (moveVelY * 0.015f).coerceIn(-0.22f, 0.22f)
        if (player.dashTimer > 0f) {
            player.dashTimer -= dt
            player.x += player.dashDirX * 1100f * dt
            player.y += player.dashDirY * 1100f * dt
            targetTilt = player.dashDirY * 0.25f

            afterImageTimer -= dt
            if (afterImageTimer <= 0f) {
                afterImageTimer = 0.03f
                afterImages.add(AfterImage(player.x, player.y, 0.65f, player.tilt))
            }
        }
        player.tilt += (targetTilt - player.tilt) * min(1f, dt * 12f)
        moveVelY *= 0.85f
        moveVelX *= 0.85f

        player.x = player.x.coerceIn(68f, WORLD_W - 90f)
        player.y = player.y.coerceIn(52f, WORLD_H - 52f)

        // Auto-fire always active on mobile for smooth play
        if (player.fireCooldown <= 0f) {
            firePlayerWeapon()
        }
    }

    private fun firePlayerWeapon() {
        val triple = player.tripleShotTimer > 0f
        player.fireCooldown = if (triple) 0.145f else 0.13f

        bullets.add(Bullet(player.x + 54f, player.y + 2f, 980f, 0f, 6f, 1, true, Color.rgb(220, 255, 255), Color.rgb(0, 225, 255)))
        if (triple) {
            bullets.add(Bullet(player.x + 46f, player.y - 10f, 950f, -145f, 5f, 1, true, Color.rgb(255, 225, 255), Color.rgb(255, 95, 210)))
            bullets.add(Bullet(player.x + 46f, player.y + 14f, 950f, 145f, 5f, 1, true, Color.rgb(255, 225, 255), Color.rgb(255, 95, 210)))
        }
        sound.playLaser()
    }

    private fun updateSpawning(dt: Float) {
        if (enemies.any { it.kind == EnemyKind.BOSS }) return

        if (!bossSpawnedThisWave && enemiesDefeatedInWave >= enemiesTargetInWave) {
            bossSpawnedThisWave = true
            spawnBoss()
            return
        }

        spawnTimer -= dt
        if (spawnTimer <= 0f && enemies.size < 8 + wave) {
            spawnTimer = max(0.45f, 1.35f - wave * 0.08f) + Random.nextFloat() * 0.35f
            val spawnRusher = wave >= 2 && Random.nextFloat() < 0.32f
            val y = 85f + Random.nextFloat() * (WORLD_H - 180f)
            val hp = (if (spawnRusher) 2 else 3) + wave / 2
            enemies.add(
                Enemy(
                    kind = if (spawnRusher) EnemyKind.RUSHER else EnemyKind.DRONE,
                    x = WORLD_W + 80f,
                    y = y,
                    baseY = y,
                    vx = -(if (spawnRusher) 240f + wave * 16f else 145f + wave * 12f),
                    width = if (spawnRusher) 96f else 112f,
                    height = if (spawnRusher) 52f else 60f,
                    hp = hp,
                    maxHp = hp,
                    scoreValue = if (spawnRusher) 180 else 120,
                    phase = Random.nextFloat() * PI.toFloat() * 2f,
                    fireTimer = 0.85f + Random.nextFloat() * 1.1f
                )
            )
        }
    }

    private fun spawnBoss() {
        val hp = 55 + (wave - 1) * 32
        enemies.add(
            Enemy(
                kind = EnemyKind.BOSS,
                x = WORLD_W + 190f,
                y = WORLD_H * 0.5f,
                baseY = WORLD_H * 0.5f,
                vx = -130f,
                width = 280f,
                height = 153f,
                hp = hp,
                maxHp = hp,
                scoreValue = 1500 + wave * 500,
                phase = 0f,
                fireTimer = 1.6f,
                entering = true
            )
        )
        bossWarningTimer = 2.6f
        screenShake = 10f
        sound.playBossWarning()
        addFloatingText(WORLD_W * 0.5f, WORLD_H * 0.3f, "ALERTE : CUIRASSÉ DÉTECTÉ !", Color.rgb(255, 95, 195), 1.3f)
    }

    private fun updateBullets(dt: Float) {
        player.getHitbox(playerBox)
        for (i in bullets.indices.reversed()) {
            val b = bullets[i]
            b.x += b.vx * dt
            b.y += b.vy * dt
            if (b.x < -40f || b.x > WORLD_W + 60f || b.y < -40f || b.y > WORLD_H + 40f) {
                bullets.removeAt(i)
                continue
            }
            if (b.fromPlayer) {
                var hit = false
                for (j in enemies.indices.reversed()) {
                    val e = enemies[j]
                    if (e.getHitbox(enemyBox).contains(b.x, b.y)) {
                        e.hp -= b.damage
                        e.hitFlashTimer = 0.08f
                        player.overdrive = min(player.maxOverdrive, player.overdrive + 1.15f)
                        spawnParticles(b.x, b.y, 4, Color.rgb(140, 250, 255), 140f)
                        sound.playHit()
                        hit = true
                        if (e.hp <= 0) destroyEnemy(e, j)
                        break
                    }
                }
                if (hit) bullets.removeAt(i)
            } else {
                if (player.invincibleTimer <= 0f && playerBox.contains(b.x, b.y)) {
                    bullets.removeAt(i)
                    damagePlayer()
                }
            }
        }
    }

    private fun updateEnemies(dt: Float) {
        player.getHitbox(playerBox)
        for (i in enemies.indices.reversed()) {
            val e = enemies[i]
            e.phase += dt * (if (e.kind == EnemyKind.RUSHER) 4.2f else 2.3f)
            e.hitFlashTimer = max(0f, e.hitFlashTimer - dt)

            if (e.kind == EnemyKind.BOSS) {
                if (e.entering) {
                    e.x -= 145f * dt
                    if (e.x <= WORLD_W - 210f) {
                        e.x = WORLD_W - 210f
                        e.entering = false
                    }
                } else {
                    e.y = WORLD_H * 0.5f + sin(e.phase * 0.6f) * 190f
                    e.fireTimer -= dt
                    if (e.fireTimer <= 0f) fireBossPattern(e)
                }
            } else {
                e.x += e.vx * dt
                val amp = if (e.kind == EnemyKind.RUSHER) 75f else 38f
                e.y = (e.baseY + sin(e.phase) * amp).coerceIn(55f, WORLD_H - 55f)
                e.fireTimer -= dt
                if (e.fireTimer <= 0f && e.x < WORLD_W - 60f && e.x > 120f) {
                    e.fireTimer = if (e.kind == EnemyKind.RUSHER) 1.55f else max(1.05f, 1.95f - wave * 0.08f)
                    fireAimedBullet(e.x - 42f, e.y + 4f, 330f + wave * 16f, Color.rgb(255, 80, 90))
                }
                if (e.x < -120f) {
                    enemies.removeAt(i)
                    continue
                }
            }

            if (player.invincibleTimer <= 0f && RectF.intersects(e.getHitbox(enemyBox), playerBox)) {
                damagePlayer()
                if (e.kind != EnemyKind.BOSS) destroyEnemy(e, i)
            }
        }
    }

    private fun fireAimedBullet(sx: Float, sy: Float, speed: Float, glow: Int) {
        val dx = player.x - sx
        val dy = player.y - sy
        val len = max(1f, hypot(dx, dy))
        bullets.add(Bullet(sx, sy, dx / len * speed, dy / len * speed, 7f, 1, false, Color.WHITE, glow))
    }

    private fun fireBossPattern(boss: Enemy) {
        boss.patternStep = (boss.patternStep + 1) % 3
        val sx = boss.x - 115f
        val sy = boss.y + 12f
        when (boss.patternStep) {
            0 -> {
                for (k in -2..2) {
                    val angle = PI.toFloat() + k * 0.22f
                    val speed = 325f + wave * 14f
                    bullets.add(Bullet(sx, sy, cos(angle) * speed, sin(angle) * speed, 9f, 1, false, Color.rgb(255, 230, 255), Color.rgb(255, 65, 210)))
                }
                boss.fireTimer = 1.25f
            }
            1 -> {
                fireAimedBullet(sx, boss.y - 22f, 405f + wave * 15f, Color.rgb(255, 70, 140))
                fireAimedBullet(sx, boss.y + 26f, 405f + wave * 15f, Color.rgb(255, 70, 140))
                boss.fireTimer = 0.85f
            }
            else -> {
                for (k in -1..1) {
                    bullets.add(Bullet(sx, sy + k * 34f, -420f, k * 35f, 8f, 1, false, Color.WHITE, Color.rgb(190, 90, 255)))
                }
                boss.fireTimer = 1.05f
            }
        }
    }

    private fun destroyEnemy(e: Enemy, index: Int) {
        enemies.removeAt(index)
        combo++
        comboTimer = 3.2f
        val mult = 1f + min(combo * 0.1f, 3.0f)
        val gained = (e.scoreValue * mult).toInt()
        score += gained
        if (score > highScore) {
            highScore = score
            prefs.edit().putInt("highscore", highScore).apply()
        }

        val isBoss = e.kind == EnemyKind.BOSS
        player.overdrive = min(player.maxOverdrive, player.overdrive + if (isBoss) 40f else 9f)
        sound.playExplosion()
        screenShake = max(screenShake, if (isBoss) 22f else 6.5f)
        explosions.add(ExplosionAnim(e.x, e.y, if (isBoss) 280f else 120f, if (isBoss) 0.85f else 0.48f))
        spawnParticles(e.x, e.y, if (isBoss) 42 else 15, if (isBoss) Color.rgb(255, 95, 225) else Color.rgb(255, 130, 80), if (isBoss) 360f else 220f)
        addFloatingText(e.x, e.y - 12f, "+$gained", if (combo >= 5) Color.rgb(255, 225, 80) else Color.WHITE, if (isBoss) 1.4f else 1f)

        if (isBoss) {
            wave++
            enemiesDefeatedInWave = 0
            enemiesTargetInWave = 10 + wave * 3
            bossSpawnedThisWave = false
            spawnTimer = 1.8f
            flashAlpha = 0.55f
            spawnPowerUp(e.x - 20f, e.y - 30f, PowerUpKind.HEAL)
            spawnPowerUp(e.x + 20f, e.y + 30f, PowerUpKind.TRIPLE_SHOT)
            addFloatingText(WORLD_W * 0.5f, WORLD_H * 0.36f, "VAGUE $wave", Color.rgb(0, 240, 255), 1.65f)
        } else {
            enemiesDefeatedInWave++
            if (Random.nextFloat() < 0.16f) {
                val r = Random.nextFloat()
                val pk = when {
                    r < 0.35f -> PowerUpKind.HEAL
                    r < 0.72f -> PowerUpKind.TRIPLE_SHOT
                    else -> PowerUpKind.OVERDRIVE
                }
                spawnPowerUp(e.x, e.y, pk)
            }
        }
    }

    private fun spawnPowerUp(x: Float, y: Float, kind: PowerUpKind) {
        powerUps.add(PowerUp(kind, x, y.coerceIn(70f, WORLD_H - 70f), -110f, Random.nextFloat() * PI.toFloat() * 2f))
    }

    private fun updatePowerUps(dt: Float) {
        player.getHitbox(playerBox)
        for (i in powerUps.indices.reversed()) {
            val p = powerUps[i]
            p.x += p.vx * dt
            p.bobPhase += dt * 4.5f
            val py = p.y + sin(p.bobPhase) * 10f
            if (p.x < -40f) {
                powerUps.removeAt(i)
                continue
            }
            puBox.set(p.x - 22f, py - 22f, p.x + 22f, py + 22f)
            if (RectF.intersects(playerBox, puBox)) {
                sound.playPowerUp()
                when (p.kind) {
                    PowerUpKind.HEAL -> {
                        player.hp = min(player.maxHp, player.hp + 1)
                        addFloatingText(p.x, py - 18f, "+1 COEUR", Color.rgb(90, 255, 160), 1.1f)
                    }
                    PowerUpKind.TRIPLE_SHOT -> {
                        player.tripleShotTimer = 9.0f
                        addFloatingText(p.x, py - 18f, "TRIPLE TIR !", Color.rgb(255, 130, 230), 1.1f)
                    }
                    PowerUpKind.OVERDRIVE -> {
                        player.overdrive = min(player.maxOverdrive, player.overdrive + 35f)
                        addFloatingText(p.x, py - 18f, "+35% OVERDRIVE", Color.rgb(0, 240, 255), 1.1f)
                    }
                }
                spawnParticles(p.x, py, 10, Color.rgb(255, 255, 180), 160f)
                powerUps.removeAt(i)
            }
        }
    }

    private fun damagePlayer() {
        player.hp--
        player.invincibleTimer = 1.45f
        combo = 0
        comboTimer = 0f
        screenShake = 16f
        flashAlpha = 0.45f
        sound.playExplosion()
        spawnParticles(player.x, player.y, 20, Color.rgb(255, 85, 105), 260f)
        explosions.add(ExplosionAnim(player.x, player.y, 100f, 0.4f))
        if (player.hp <= 0) state = GameState.GAME_OVER
    }

    private fun spawnParticles(x: Float, y: Float, count: Int, color: Int, maxSpeed: Float) {
        repeat(count) {
            val angle = Random.nextFloat() * PI.toFloat() * 2f
            val speed = Random.nextFloat() * maxSpeed
            val life = 0.28f + Random.nextFloat() * 0.42f
            particles.add(Particle(x, y, cos(angle) * speed, sin(angle) * speed, 2.5f + Random.nextFloat() * 4.5f, life, life, color))
        }
    }

    private fun updateParticles(dt: Float) {
        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.96f
            p.vy *= 0.96f
            p.life -= dt
            if (p.life <= 0f) particles.removeAt(i)
        }
    }

    private fun updateExplosions(dt: Float) {
        for (i in explosions.indices.reversed()) {
            explosions[i].time += dt
            if (explosions[i].finished) explosions.removeAt(i)
        }
    }

    private fun updateShockwaves(dt: Float) {
        for (i in shockwaves.indices.reversed()) {
            val s = shockwaves[i]
            s.radius += 1550f * dt
            s.alpha = max(0f, 1f - s.radius / s.maxRadius)
            if (s.radius >= s.maxRadius) shockwaves.removeAt(i)
        }
    }

    private fun updateTexts(dt: Float) {
        for (i in texts.indices.reversed()) {
            val t = texts[i]
            t.y += t.vy * dt
            t.life -= dt
            if (t.life <= 0f) texts.removeAt(i)
        }
    }

    private fun updateAfterImages(dt: Float) {
        for (i in afterImages.indices.reversed()) {
            afterImages[i].alpha -= dt * 3.4f
            if (afterImages[i].alpha <= 0f) afterImages.removeAt(i)
        }
    }

    private fun addFloatingText(x: Float, y: Float, text: String, color: Int, scale: Float = 1f) {
        texts.add(FloatingText(x, y, -52f, text, color, 1.05f, 1.05f, scale))
    }

    // ==================== RENDERING ====================
    private fun drawGame(c: Canvas) {
        c.drawColor(Color.rgb(12, 9, 28))
        c.save()
        c.translate(offsetX, offsetY)
        c.scale(scaleFactor, scaleFactor)
        c.clipRect(0f, 0f, WORLD_W, WORLD_H)

        if (screenShake > 0.2f) {
            c.translate((Random.nextFloat() * 2f - 1f) * screenShake, (Random.nextFloat() * 2f - 1f) * screenShake)
        }

        // 1. Background scroll
        dstRect.set(-bgScrollX, 0f, -bgScrollX + WORLD_W, WORLD_H)
        c.drawBitmap(bgBitmap, null, dstRect, null)
        dstRect.set(-bgScrollX + WORLD_W, 0f, -bgScrollX + WORLD_W * 2f, WORLD_H)
        c.drawBitmap(bgBitmap, null, dstRect, null)

        // 2. Sakura petals
        for (p in petals) {
            c.save()
            c.translate(p.x, p.y)
            c.rotate(p.angle * 57.2958f)
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((p.alpha * 210).toInt(), 255, 175, 212)
            dstRect.set(-p.size * 0.6f, -p.size * 0.32f, p.size * 0.6f, p.size * 0.32f)
            c.drawOval(dstRect, paint)
            c.restore()
        }

        // 3. Shockwaves
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        for (s in shockwaves) {
            val a = (s.alpha * 210).toInt()
            if (a <= 2) continue
            paint.color = Color.argb(a, Color.red(s.color), Color.green(s.color), Color.blue(s.color))
            c.drawCircle(s.x, s.y, s.radius, paint)
        }
        paint.style = Paint.Style.FILL

        // 4. Dash afterimages
        for (img in afterImages) {
            drawSprite(c, heroBitmap, img.x, img.y, player.width, player.height, img.tilt, img.alpha * 0.55f)
        }

        // 5. Power-ups
        for (p in powerUps) {
            val py = p.y + sin(p.bobPhase) * 10f
            val col = when (p.kind) {
                PowerUpKind.HEAL -> Color.rgb(80, 255, 160)
                PowerUpKind.TRIPLE_SHOT -> Color.rgb(255, 110, 225)
                PowerUpKind.OVERDRIVE -> Color.rgb(0, 235, 255)
            }
            val label = when (p.kind) {
                PowerUpKind.HEAL -> "+"
                PowerUpKind.TRIPLE_SHOT -> "III"
                PowerUpKind.OVERDRIVE -> "OD"
            }
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(95, Color.red(col), Color.green(col), Color.blue(col))
            c.drawCircle(p.x, py, 24f, paint)
            paint.color = Color.argb(220, 22, 18, 45)
            c.drawCircle(p.x, py, 17f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            paint.color = col
            c.drawCircle(p.x, py, 17f, paint)
            paint.style = Paint.Style.FILL
            drawCenteredText(c, label, p.x, py + 5f, 15f, col, true)
        }

        // 6. Bullets
        for (b in bullets) {
            if (b.fromPlayer) {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = b.radius * 1.9f
                paint.color = Color.argb(145, Color.red(b.glowColor), Color.green(b.glowColor), Color.blue(b.glowColor))
                c.drawLine(b.x - 26f, b.y - b.vy * 0.02f, b.x + 4f, b.y, paint)
                paint.strokeWidth = b.radius * 0.85f
                paint.color = b.coreColor
                c.drawLine(b.x - 16f, b.y - b.vy * 0.015f, b.x + 4f, b.y, paint)
            } else {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(150, Color.red(b.glowColor), Color.green(b.glowColor), Color.blue(b.glowColor))
                c.drawCircle(b.x, b.y, b.radius * 1.65f, paint)
                paint.color = b.coreColor
                c.drawCircle(b.x, b.y, b.radius * 0.78f, paint)
            }
        }
        paint.style = Paint.Style.FILL

        // 7. Enemies
        for (e in enemies) {
            val bmp = if (e.kind == EnemyKind.BOSS) bossBitmap else droneBitmap
            if (e.kind == EnemyKind.BOSS) {
                val pulse = 36f + 12f * sin(globalTime * 7f)
                paint.color = Color.argb(85, 255, 50, 210)
                c.drawCircle(e.x + 18f, e.y + 2f, pulse, paint)
            }
            drawSprite(c, bmp, e.x, e.y, e.width, e.height, 0f, if (e.hitFlashTimer > 0f) 0.55f else 1f)
            if (e.kind != EnemyKind.BOSS && e.hp < e.maxHp) {
                val bw = 54f
                val pct = (e.hp.toFloat() / e.maxHp).coerceIn(0f, 1f)
                paint.color = Color.BLACK
                c.drawRect(e.x - bw * 0.5f, e.y - e.height * 0.5f - 10f, e.x + bw * 0.5f, e.y - e.height * 0.5f - 5f, paint)
                paint.color = Color.rgb(255, 70, 95)
                c.drawRect(e.x - bw * 0.5f, e.y - e.height * 0.5f - 10f, e.x - bw * 0.5f + bw * pct, e.y - e.height * 0.5f - 5f, paint)
            }
        }

        // 8. Player
        if (state != GameState.GAME_OVER) {
            val blinkHide = player.invincibleTimer > 0f && player.dashTimer <= 0f && ((globalTime * 22f).toInt() % 2 == 0)
            if (!blinkHide) {
                val flicker = 0.85f + 0.3f * sin(globalTime * 55f)
                val flameLen = (if (player.dashTimer > 0f) 78f else 42f) * flicker
                flamePath.reset()
                flamePath.moveTo(player.x - 44f, player.y - 10f)
                flamePath.lineTo(player.x - 44f - flameLen, player.y)
                flamePath.lineTo(player.x - 44f, player.y + 10f)
                flamePath.close()
                paint.color = Color.argb(215, 0, 235, 255)
                c.drawPath(flamePath, paint)
                drawSprite(c, heroBitmap, player.x, player.y, player.width, player.height, player.tilt, 1f)
            }
        }

        // 9. Explosions
        val fs = explosionSheet.height
        for (ex in explosions) {
            val f = ex.frameIndex
            srcRect.set(f * fs, 0, (f + 1) * fs, fs)
            dstRect.set(ex.x - ex.size * 0.5f, ex.y - ex.size * 0.5f, ex.x + ex.size * 0.5f, ex.y + ex.size * 0.5f)
            c.drawBitmap(explosionSheet, srcRect, dstRect, null)
        }

        // 10. Particles
        for (p in particles) {
            val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
            paint.color = Color.argb((ratio * 240).toInt(), Color.red(p.color), Color.green(p.color), Color.blue(p.color))
            c.drawCircle(p.x, p.y, p.size * 0.5f, paint)
        }

        // 11. Floating texts
        for (t in texts) {
            val ratio = (t.life / t.maxLife).coerceIn(0f, 1f)
            val a = (ratio * 255).toInt()
            val col = Color.argb(a, Color.red(t.color), Color.green(t.color), Color.blue(t.color))
            drawCenteredText(c, t.text, t.x, t.y, 24f * t.scale, col, true)
        }

        // 12. Flash overlay
        if (flashAlpha > 0.01f) {
            paint.color = Color.argb((flashAlpha * 165).toInt(), 255, 210, 250)
            c.drawRect(0f, 0f, WORLD_W, WORLD_H, paint)
        }

        // 13. HUD & Touch controls
        if (state == GameState.PLAYING || state == GameState.PAUSED) {
            drawHud(c)
            drawTouchButtons(c)
        }

        when (state) {
            GameState.TITLE -> drawTitleOverlay(c)
            GameState.PAUSED -> drawPausedOverlay(c)
            GameState.GAME_OVER -> drawGameOverOverlay(c)
            else -> {}
        }

        c.restore()
    }

    private fun drawSprite(c: Canvas, bmp: Bitmap, cx: Float, cy: Float, w: Float, h: Float, angleRad: Float, alpha: Float) {
        c.save()
        c.translate(cx, cy)
        if (abs(angleRad) > 0.001f) c.rotate(angleRad * 57.2958f)
        dstRect.set(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        c.drawBitmap(bmp, null, dstRect, paint)
        paint.alpha = 255
        c.restore()
    }

    private fun drawHud(c: Canvas) {
        // Left panel
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(145, 14, 12, 34)
        c.drawRect(14f, 12f, 330f, 94f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.argb(140, 0, 230, 255)
        c.drawRect(14f, 12f, 330f, 94f, paint)
        paint.style = Paint.Style.FILL

        drawLeftText(c, "COQUE : ${player.hp}/${player.maxHp}", 26f, 34f, 18f, Color.WHITE)
        drawBar(c, 26f, 42f, 290f, 13f, player.hp.toFloat() / player.maxHp, Color.rgb(75, 255, 165), Color.rgb(255, 70, 110))

        val odReady = player.overdrive >= player.maxOverdrive
        val odCol = if (odReady) Color.rgb(255, 120, 235) else Color.rgb(0, 225, 255)
        drawLeftText(c, if (odReady) "OVERDRIVE PRÊT !" else "OVERDRIVE : ${player.overdrive.toInt()}%", 26f, 71f, 16f, odCol)
        drawBar(c, 26f, 77f, 290f, 10f, player.overdrive / player.maxOverdrive, odCol, odCol)

        // Right score panel
        paint.color = Color.argb(145, 14, 12, 34)
        c.drawRect(WORLD_W - 270f, 12f, WORLD_W - 14f, 92f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(140, 0, 230, 255)
        c.drawRect(WORLD_W - 270f, 12f, WORLD_W - 14f, 92f, paint)
        paint.style = Paint.Style.FILL

        drawLeftText(c, "SCORE : $score", WORLD_W - 256f, 36f, 22f, Color.WHITE)
        drawLeftText(c, "RECORD : $highScore", WORLD_W - 256f, 60f, 16f, Color.LTGRAY)
        val waveStr = if (combo >= 2) "VAGUE $wave  •  x$combo" else "VAGUE $wave"
        drawLeftText(c, waveStr, WORLD_W - 256f, 82f, 16f, Color.rgb(255, 210, 110))

        // Pause & Sound mini buttons
        paint.color = Color.argb(150, 18, 16, 42)
        c.drawRoundRect(pauseBtnRect, 10f, 10f, paint)
        c.drawRoundRect(soundBtnRect, 10f, 10f, paint)
        drawCenteredText(c, "II", pauseBtnRect.centerX(), pauseBtnRect.centerY() + 7f, 20f, Color.WHITE, true)
        drawCenteredText(c, if (sound.enabled) "ON" else "OFF", soundBtnRect.centerX(), soundBtnRect.centerY() + 6f, 16f, if (sound.enabled) Color.CYAN else Color.GRAY, true)

        // Boss HP bar
        val boss = enemies.firstOrNull { it.kind == EnemyKind.BOSS }
        if (boss != null) {
            val bx = WORLD_W * 0.5f - 220f
            paint.color = Color.argb(160, 14, 12, 34)
            c.drawRect(bx - 10f, 12f, bx + 450f, 56f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.rgb(255, 90, 210)
            c.drawRect(bx - 10f, 12f, bx + 450f, 56f, paint)
            paint.style = Paint.Style.FILL
            drawCenteredText(c, "CUIRASSÉ KURO-IX", WORLD_W * 0.5f, 30f, 16f, Color.rgb(255, 130, 230), true)
            drawBar(c, bx, 38f, 440f, 11f, boss.hp.toFloat() / boss.maxHp, Color.rgb(255, 70, 200), Color.rgb(255, 60, 90))
        }

        if (bossWarningTimer > 0f && ((globalTime * 8f).toInt() % 2 == 0)) {
            drawCenteredText(c, "⚠  ALERTE BOSS  ⚠", WORLD_W * 0.5f, 102f, 34f, Color.rgb(255, 95, 210), true)
        }
    }

    private fun drawTouchButtons(c: Canvas) {
        // Dash button
        val dashReady = player.dashCooldown <= 0f
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(if (dashReady) 140 else 75, 0, 225, 255)
        c.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = if (dashReady) Color.CYAN else Color.DKGRAY
        c.drawCircle(dashBtnX, dashBtnY, dashBtnR, paint)
        paint.style = Paint.Style.FILL
        drawCenteredText(c, "DASH", dashBtnX, dashBtnY + 8f, 22f, Color.WHITE, true)

        // Overdrive button
        val odReady = player.overdrive >= player.maxOverdrive
        val pulseR = if (odReady) odBtnR + sin(globalTime * 8f) * 5f else odBtnR
        paint.color = Color.argb(if (odReady) 175 else 70, 255, 85, 215)
        c.drawCircle(odBtnX, odBtnY, pulseR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = if (odReady) Color.rgb(255, 130, 235) else Color.GRAY
        c.drawCircle(odBtnX, odBtnY, pulseR, paint)
        paint.style = Paint.Style.FILL
        drawCenteredText(c, if (odReady) "OD !" else "${player.overdrive.toInt()}%", odBtnX, odBtnY + 8f, 22f, Color.WHITE, true)
    }

    private fun drawBar(c: Canvas, x: Float, y: Float, w: Float, h: Float, pct: Float, full: Int, low: Int) {
        val p = pct.coerceIn(0f, 1f)
        paint.color = Color.argb(180, 28, 26, 48)
        c.drawRect(x, y, x + w, y + h, paint)
        paint.color = if (p < 0.3f) low else full
        c.drawRect(x, y, x + w * p, y + h, paint)
    }

    private fun drawTitleOverlay(c: Canvas) {
        paint.color = Color.argb(115, 10, 8, 28)
        c.drawRect(0f, 0f, WORLD_W, WORLD_H, paint)
        drawCenteredText(c, "NEOTOKYO ACE", WORLD_W * 0.5f + 4f, 238f, 76f, Color.rgb(0, 240, 255), true)
        drawCenteredText(c, "NEOTOKYO ACE", WORLD_W * 0.5f, 234f, 76f, Color.WHITE, true)
        drawCenteredText(c, "ÉDITION MOBILE ANDROID", WORLD_W * 0.5f, 294f, 28f, Color.rgb(255, 155, 220), true)

        val pulse = 0.65f + 0.35f * sin(globalTime * 4.5f)
        drawCenteredText(c, "TOUCHE L'ÉCRAN POUR JOUER", WORLD_W * 0.5f, 405f, 26f, Color.argb((pulse * 255).toInt(), 255, 255, 255), true)
        drawCenteredText(c, "Glisse pour piloter  •  Tir auto actif  •  Boutons DASH & OD", WORLD_W * 0.5f, 475f, 20f, Color.rgb(215, 220, 255), false)
        drawCenteredText(c, "RECORD : $highScore", WORLD_W * 0.5f, 540f, 24f, Color.rgb(255, 215, 95), true)
    }

    private fun drawPausedOverlay(c: Canvas) {
        paint.color = Color.argb(155, 10, 8, 28)
        c.drawRect(0f, 0f, WORLD_W, WORLD_H, paint)
        drawCenteredText(c, "PAUSE", WORLD_W * 0.5f, 330f, 72f, Color.WHITE, true)
        drawCenteredText(c, "Touche l'écran pour reprendre", WORLD_W * 0.5f, 400f, 28f, Color.rgb(0, 240, 255), true)
    }

    private fun drawGameOverOverlay(c: Canvas) {
        paint.color = Color.argb(175, 16, 8, 26)
        c.drawRect(0f, 0f, WORLD_W, WORLD_H, paint)
        drawCenteredText(c, "MISSION ÉCHOUÉE", WORLD_W * 0.5f, 255f, 68f, Color.rgb(255, 85, 125), true)
        drawCenteredText(c, "SCORE : $score   •   VAGUE : $wave", WORLD_W * 0.5f, 335f, 30f, Color.WHITE, true)
        drawCenteredText(c, "RECORD : $highScore", WORLD_W * 0.5f, 385f, 24f, Color.rgb(255, 215, 95), true)
        val pulse = 0.65f + 0.35f * sin(globalTime * 5f)
        drawCenteredText(c, "TOUCHE POUR REJOUER", WORLD_W * 0.5f, 465f, 28f, Color.argb((pulse * 255).toInt(), 0, 240, 255), true)
    }

    private fun drawCenteredText(c: Canvas, text: String, cx: Float, y: Float, size: Float, color: Int, bold: Boolean) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(text, cx, y, textPaint)
    }

    private fun drawLeftText(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.DEFAULT_BOLD
        c.drawText(text, x, y, textPaint)
    }
}
