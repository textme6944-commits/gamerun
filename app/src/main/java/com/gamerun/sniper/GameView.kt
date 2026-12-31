package com.gamerun.sniper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * تک‌تیرانداز دونده
 * سرباز به جلو می‌دود، از موانع می‌پرد، سوار دوچرخه/موتور/جیپ می‌شود،
 * دشمن‌ها را با تک‌تیر می‌زند و پشت خاکریز با فرمانده‌ها می‌جنگد.
 */
class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private enum class State { MENU, PLAY, OVER }

    private enum class Biome(val title: String, val sky: Int, val ground: Int, val dirt: Int) {
        CITY("شهر", Color.rgb(118, 156, 196), Color.rgb(82, 82, 88), Color.rgb(60, 60, 64)),
        VILLAGE("روستا", Color.rgb(140, 192, 232), Color.rgb(104, 146, 66), Color.rgb(120, 90, 50)),
        DESERT("بیابان", Color.rgb(244, 206, 146), Color.rgb(222, 182, 116), Color.rgb(196, 152, 90)),
        ROAD("جاده", Color.rgb(168, 190, 212), Color.rgb(66, 66, 70), Color.rgb(150, 130, 90))
    }

    private enum class VType(val title: String, val speedMul: Float, val duration: Float, val color: Int, val seat: Float) {
        BIKE("دوچرخه", 1.3f, 8f, Color.rgb(30, 120, 210), 5f),
        MOTOR("موتور", 1.6f, 10f, Color.rgb(205, 40, 40), 6f),
        CAR("جیپ", 1.9f, 10f, Color.rgb(70, 96, 52), 8f)
    }

    private class Obstacle(var x: Float, val w: Float, val h: Float, val kind: Int) {
        var hit = false
    }

    private class Enemy(var x: Float, val boss: Boolean, var hp: Int, var fireT: Float, val bermGuard: Boolean) {
        val maxHp = hp
        var dead = false
        var deadT = 0f
        var flash = 0f
    }

    private class Bullet(var x: Float, var y: Float, val vx: Float, val vy: Float)
    private class Pickup(var x: Float, val type: VType) {
        var taken = false
    }

    private class Tracer(val x1: Float, val y1: Float, val x2: Float, val y2: Float, var t: Float)
    private class Berm(var x: Float) {
        var cleared = false
    }

    companion object {
        private const val MAG = 6
        private const val RELOAD = 1.1f
    }

    private var thread: Thread? = null
    @Volatile
    private var running = false
    private val lock = Any()
    private val rnd = Random(System.nanoTime())
    private val prefs = context.getSharedPreferences("gamerun", Context.MODE_PRIVATE)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()
    private val path = Path()

    private var w = 1f
    private var h = 1f
    private var u = 1f
    private var groundY = 1f
    private var playerX = 1f

    private var state = State.MENU
    private var stateT = 0f
    private var time = 0f
    private var py = 0f
    private var vy = 0f
    private var onGround = true
    private var hearts = 3
    private var invuln = 0f
    private var points = 0
    private var best = 0
    private var dist = 0f
    private var farOff = 0f
    private var nearOff = 0f
    private var vehicle: VType? = null
    private var vehicleT = 0f
    private var ammo = MAG
    private var reloadT = 0f
    private var berm: Berm? = null
    private var inCover = false
    private var exposedT = 0f
    private var nextObstacle = 0f
    private var nextEnemy = 0f
    private var nextPickup = 0f
    private var nextBerm = 0f
    private var aimX = 0f
    private var aimY = 0f
    private var aimT = 0f
    private var shake = 0f
    private var message = ""
    private var messageT = 0f
    private var kills = 0

    private val obstacles = ArrayList<Obstacle>()
    private val enemies = ArrayList<Enemy>()
    private val bullets = ArrayList<Bullet>()
    private val pickups = ArrayList<Pickup>()
    private val tracers = ArrayList<Tracer>()

    init {
        holder.addCallback(this)
        isFocusable = true
        best = prefs.getInt("best", 0)
    }

    // ---------------------------------------------------------------- lifecycle

    override fun surfaceCreated(holder: SurfaceHolder) {
        running = true
        thread = Thread(this).also { it.start() }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(lock) {
            w = width.toFloat()
            h = height.toFloat()
            u = h / 100f
            groundY = h * 0.82f
            playerX = w * 0.18f
            if (state != State.PLAY || py > groundY || py <= 0f) py = groundY
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        running = false
        try {
            thread?.join(500)
        } catch (ignored: InterruptedException) {
        }
        thread = null
    }

    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            var dt = (now - last) / 1_000_000_000f
            last = now
            if (dt > 0.05f) dt = 0.05f
            synchronized(lock) { update(dt) }
            val c = holder.lockCanvas()
            if (c == null) {
                try {
                    Thread.sleep(5)
                } catch (ignored: InterruptedException) {
                }
                continue
            }
            try {
                synchronized(lock) { render(c) }
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }

    // ---------------------------------------------------------------- input

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val a = ev.actionMasked
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            val i = ev.actionIndex
            val x = ev.getX(i)
            val y = ev.getY(i)
            synchronized(lock) { tap(x, y) }
        }
        return true
    }

    private fun tap(x: Float, y: Float) {
        when (state) {
            State.MENU -> reset()
            State.OVER -> if (stateT > 0.8f) reset()
            State.PLAY -> if (!inCover && x < w * 0.3f) jump() else shoot(x, y)
        }
    }

    private fun jump() {
        if (onGround) {
            vy = -107f * u
            onGround = false
        }
    }

    private fun shoot(x: Float, y: Float) {
        if (reloadT > 0f) return
        ammo--
        if (ammo <= 0) {
            ammo = 0
            reloadT = RELOAD
        }
        if (inCover) exposedT = 0.8f
        aimX = x
        aimY = y
        aimT = 0.35f
        tracers.add(Tracer(playerX + 7f * u, riderFeet() - 10.5f * u, x, y, 0.15f))

        val pad = 3f * u
        var target: Enemy? = null
        for (e in enemies) {
            if (e.dead) continue
            val s = if (e.boss) 1.25f else 1f
            val half = 3.5f * u * s
            val top = groundY - 16f * u * s
            if (x > e.x - half - pad && x < e.x + half + pad && y > top - pad && y < groundY + pad) {
                if (target == null || e.x < target.x) target = e
            }
        }
        val t = target
        if (t != null) {
            t.hp--
            t.flash = 0.15f
            if (t.hp <= 0) {
                t.dead = true
                kills++
                points += if (t.boss) 300 else 100
                if (t.boss) showMessage("فرمانده نابود شد! +300")
            }
            return
        }
        // بشکه‌های قرمز با تیر منفجر می‌شوند
        for (o in obstacles) {
            if (o.kind == 0 && !o.hit && x > o.x - pad && x < o.x + o.w + pad && y > groundY - o.h - pad && y < groundY + pad) {
                o.hit = true
                o.x = -10000f
                points += 30
                shake = 8f
                return
            }
        }
    }

    // ---------------------------------------------------------------- game logic

    private fun reset() {
        obstacles.clear(); enemies.clear(); bullets.clear(); pickups.clear(); tracers.clear()
        time = 0f; py = groundY; vy = 0f; onGround = true
        hearts = 3; invuln = 1.5f; points = 0; dist = 0f; kills = 0
        vehicle = null; vehicleT = 0f; ammo = MAG; reloadT = 0f
        berm = null; inCover = false; exposedT = 0f
        nextObstacle = 40f; nextEnemy = 70f; nextPickup = 150f; nextBerm = 350f
        state = State.PLAY
        stateT = 0f
        showMessage("برو! " + biome().title)
    }

    private fun score(): Int = dist.toInt() + points

    private fun speed(): Float {
        val base = u * (55f + min(dist / 25f, 45f))
        return base * (vehicle?.speedMul ?: 1f)
    }

    private fun biome(): Biome = Biome.values()[(dist / 450f).toInt() % 4]

    private fun riderFeet(): Float = py - (vehicle?.seat ?: 0f) * u

    private fun showMessage(m: String) {
        message = m
        messageT = 2f
    }

    private fun update(dt: Float) {
        time += dt
        stateT += dt
        if (aimT > 0f) aimT -= dt
        if (messageT > 0f) messageT -= dt
        if (shake > 0f) shake = max(0f, shake - dt * 30f)
        for (t in tracers) t.t -= dt
        tracers.removeAll { it.t <= 0f }

        if (state != State.PLAY) {
            if (state == State.MENU) {
                farOff += 20f * u * dt
                nearOff += 40f * u * dt
            }
            return
        }

        val prevBiome = biome()
        val dx = if (inCover) 0f else speed() * dt
        dist += dx / (4f * u)
        farOff += dx * 0.3f
        nearOff += dx
        if (biome() != prevBiome) showMessage("رسیدی به " + biome().title)

        // فیزیک بازیکن
        vy += 260f * u * dt
        py += vy * dt
        if (py >= groundY) {
            py = groundY
            vy = 0f
            onGround = true
        }
        if (invuln > 0f) invuln -= dt
        if (exposedT > 0f) exposedT -= dt
        if (reloadT > 0f) {
            reloadT -= dt
            if (reloadT <= 0f) ammo = MAG
        }
        val v = vehicle
        if (v != null) {
            vehicleT -= dt
            if (vehicleT <= 0f) {
                vehicle = null
                showMessage("از " + v.title + " پیاده شدی")
            }
        }

        // حرکت دنیا
        for (o in obstacles) o.x -= dx
        for (e in enemies) {
            e.x -= dx
            if (e.dead) e.deadT += dt
            if (e.flash > 0f) e.flash -= dt
        }
        for (p in pickups) p.x -= dx
        berm?.let { it.x -= dx }
        for (b in bullets) {
            b.x += b.vx * dt
            b.y += b.vy * dt
        }

        // ساختن چیزهای جدید
        if (!inCover && berm == null) {
            if (dist >= nextBerm) {
                spawnBerm()
            } else {
                if (dist >= nextObstacle) {
                    spawnObstacle()
                    nextObstacle = dist + 25f + rnd.nextFloat() * 35f
                }
                if (dist >= nextEnemy) {
                    spawnEnemy()
                    nextEnemy = dist + 28f + rnd.nextFloat() * 40f
                }
                if (dist >= nextPickup) {
                    spawnPickup()
                    nextPickup = dist + 160f + rnd.nextFloat() * 120f
                }
            }
        }

        // خاکریز
        val bm = berm
        if (bm != null && !bm.cleared && !inCover && bm.x <= playerX + 5f * u) {
            bm.x = playerX + 5f * u
            inCover = true
            if (vehicle != null) vehicle = null
            showMessage("پشت خاکریز! لمس کن، بلند شو و بزن")
        }
        if (inCover && bm != null && enemies.none { it.bermGuard && !it.dead }) {
            inCover = false
            bm.cleared = true
            points += 250
            showMessage("خاکریز پاک شد! +250")
            nextBerm = dist + 380f + rnd.nextFloat() * 150f
            nextObstacle = dist + 30f
            nextEnemy = dist + 40f
            if (onGround) {
                vy = -95f * u
                onGround = false
            }
        }
        if (bm != null && bm.x + 20f * u < 0f) berm = null

        // شلیک دشمن‌ها
        for (e in enemies) {
            if (e.dead) continue
            if (e.x > w - 2f * u || e.x < playerX + 6f * u) continue
            e.fireT -= dt
            if (e.fireT <= 0f) {
                e.fireT = if (e.boss) 1.4f + rnd.nextFloat() * 0.6f else 2.2f + rnd.nextFloat() * 1.5f
                val s = if (e.boss) 1.25f else 1f
                val sx = e.x - 8f * u * s
                val sy = groundY - 10.5f * u * s
                val tx = playerX
                val ty = riderFeet() - 9f * u
                val ddx = tx - sx
                val ddy = ty - sy
                val len = max(1f, sqrt(ddx * ddx + ddy * ddy))
                val bs = 120f * u
                bullets.add(Bullet(sx, sy, ddx / len * bs, ddy / len * bs))
                e.flash = 0.1f
            }
        }

        // برخورد دشمن معمولی با بازیکن
        for (e in enemies) {
            if (!e.dead && !e.bermGuard && e.x < playerX + 3f * u) {
                e.dead = true
                hitPlayer()
            }
        }

        // تیرها
        val hidden = inCover && exposedT <= 0f
        val crouchTop = groundY - 8f * u
        val bit = bullets.iterator()
        while (bit.hasNext()) {
            val b = bit.next()
            if (b.x < -10f * u || b.y > h || b.y < -h) {
                bit.remove(); continue
            }
            val bb = berm
            if (bb != null && inCover && b.x <= bb.x + 16f * u && b.y > groundY - 9f * u) {
                bit.remove(); continue
            }
            val top = if (hidden) crouchTop else riderFeet() - 16f * u
            if (abs(b.x - playerX) < 3f * u && b.y > top && b.y < py) {
                bit.remove()
                if (!hidden) hitPlayer()
            }
        }

        // موانع
        for (o in obstacles) {
            if (o.hit) continue
            if (playerX + 2.5f * u > o.x && playerX - 2.5f * u < o.x + o.w && py > groundY - o.h + 0.5f * u) {
                o.hit = true
                if (vehicle == VType.CAR) {
                    points += 20
                    shake = 6f
                    o.x = -10000f
                } else {
                    hitPlayer()
                }
            }
        }

        // وسیله‌ها
        for (p in pickups) {
            if (!p.taken && abs(p.x - playerX) < 6f * u && py > groundY - 10f * u) {
                p.taken = true
                vehicle = p.type
                vehicleT = p.type.duration
                showMessage("سوار " + p.type.title + " شدی!")
            }
        }

        // پاکسازی
        val off = -30f * u
        obstacles.removeAll { it.x + it.w < off }
        enemies.removeAll { it.x < off || (it.dead && it.deadT > 1.5f) }
        pickups.removeAll { it.taken || it.x < off }
    }

    private fun hitPlayer() {
        if (invuln > 0f) return
        shake = 10f
        val v = vehicle
        if (v != null) {
            showMessage(v.title + " از دست رفت!")
            vehicle = null
            invuln = 1f
            return
        }
        hearts--
        invuln = 1.3f
        if (hearts <= 0) {
            state = State.OVER
            stateT = 0f
            if (score() > best) {
                best = score()
                prefs.edit().putInt("best", best).apply()
            }
        }
    }

    private fun spawnObstacle() {
        val kind = when (biome()) {
            Biome.CITY -> if (rnd.nextBoolean()) 2 else rnd.nextInt(4)
            Biome.VILLAGE -> if (rnd.nextBoolean()) 1 else rnd.nextInt(4)
            Biome.DESERT -> if (rnd.nextBoolean()) 0 else rnd.nextInt(4)
            Biome.ROAD -> if (rnd.nextBoolean()) 3 else rnd.nextInt(4)
        }
        val (ow, oh) = when (kind) {
            0 -> 5f to 7f
            1 -> 7f to 7f
            2 -> 10f to 6f
            else -> 6f to 9f
        }
        obstacles.add(Obstacle(w + 5f * u, ow * u, oh * u, kind))
    }

    private fun spawnEnemy() {
        enemies.add(Enemy(w + 6f * u, false, 1, 0.6f + rnd.nextFloat() * 1.2f, false))
    }

    private fun spawnPickup() {
        val t = when (biome()) {
            Biome.ROAD, Biome.DESERT -> if (rnd.nextFloat() < 0.5f) VType.CAR else VType.values()[rnd.nextInt(3)]
            else -> VType.values()[rnd.nextInt(3)]
        }
        pickups.add(Pickup(w + 8f * u, t))
    }

    private fun spawnBerm() {
        val bx = w + 4f * u
        berm = Berm(bx)
        obstacles.removeAll { it.x > bx - 30f * u }
        val bossHp = 4 + min((dist / 600f).toInt(), 6)
        enemies.add(Enemy(bx + w * 0.55f, true, bossHp, 1.5f, true))
        enemies.add(Enemy(bx + w * 0.30f, false, 1, 2f, true))
        if (dist > 800f) enemies.add(Enemy(bx + w * 0.42f, false, 1, 2.6f, true))
    }

    // ---------------------------------------------------------------- rendering

    private fun hash(i: Int): Float {
        val v = i * 1103515245 + 12345
        return ((v ushr 8) and 0xFFFF) / 65535f
    }

    private fun render(c: Canvas) {
        val bio = biome()
        c.save()
        if (shake > 0f) {
            c.translate((rnd.nextFloat() - 0.5f) * shake * u * 0.3f, (rnd.nextFloat() - 0.5f) * shake * u * 0.3f)
        }
        c.drawColor(bio.sky)
        drawBackground(c, bio)
        drawGround(c, bio)
        for (o in obstacles) drawObstacle(c, o)
        for (p in pickups) drawPickup(c, p)
        for (e in enemies) drawEnemy(c, e)
        drawPlayer(c)
        berm?.let { drawBerm(c, it) }

        line.color = Color.rgb(255, 220, 80)
        line.strokeWidth = 0.7f * u
        for (b in bullets) {
            val len = sqrt(b.vx * b.vx + b.vy * b.vy)
            c.drawLine(b.x, b.y, b.x - b.vx / len * 2.5f * u, b.y - b.vy / len * 2.5f * u, line)
        }
        line.strokeWidth = 0.4f * u
        for (t in tracers) {
            line.color = Color.argb((255 * (t.t / 0.15f)).toInt().coerceIn(0, 255), 255, 255, 230)
            c.drawLine(t.x1, t.y1, t.x2, t.y2, line)
        }
        if (aimT > 0f && state == State.PLAY) {
            line.color = Color.argb(220, 230, 40, 40)
            line.strokeWidth = 0.4f * u
            c.drawCircle(aimX, aimY, 3f * u, line)
            c.drawLine(aimX - 4.5f * u, aimY, aimX + 4.5f * u, aimY, line)
            c.drawLine(aimX, aimY - 4.5f * u, aimX, aimY + 4.5f * u, line)
        }
        c.restore()

        when (state) {
            State.PLAY -> drawHud(c, bio)
            State.MENU -> drawMenu(c)
            State.OVER -> {
                drawHud(c, bio)
                drawOver(c)
            }
        }
    }

    private fun drawBackground(c: Canvas, bio: Biome) {
        paint.color = if (bio == Biome.DESERT) Color.rgb(255, 238, 170) else Color.rgb(255, 250, 222)
        c.drawCircle(w * 0.82f, h * 0.17f, 7f * u, paint)

        val spacing = when (bio) {
            Biome.CITY -> 18f * u
            Biome.VILLAGE -> 26f * u
            Biome.DESERT -> 40f * u
            Biome.ROAD -> 30f * u
        }
        val start = floor(farOff / spacing).toInt()
        val count = (w / spacing).toInt() + 3
        for (k in -1 until count) {
            val idx = start + k
            val x = idx * spacing - farOff
            val r = hash(idx)
            when (bio) {
                Biome.CITY -> {
                    val bw = spacing * 0.85f
                    val bh = (25f + r * 35f) * u
                    val shade = (r * 40).toInt()
                    paint.color = Color.rgb(70 + shade, 78 + shade, 92 + shade)
                    c.drawRect(x, groundY - bh, x + bw, groundY, paint)
                    paint.color = Color.argb(190, 255, 228, 140)
                    var row = 0
                    var wy = groundY - bh + 2f * u
                    while (wy < groundY - 5f * u) {
                        var col = 0
                        var wx = x + 2f * u
                        while (wx < x + bw - 3f * u) {
                            if (hash(idx * 97 + row * 13 + col) > 0.45f) c.drawRect(wx, wy, wx + 2f * u, wy + 2.5f * u, paint)
                            wx += 4f * u
                            col++
                        }
                        wy += 5f * u
                        row++
                    }
                }
                Biome.VILLAGE -> {
                    if (r > 0.35f) {
                        val hw = 14f * u
                        val hh = 10f * u
                        paint.color = Color.rgb(196, 160, 110)
                        c.drawRect(x, groundY - hh, x + hw, groundY, paint)
                        paint.color = Color.rgb(150, 70, 50)
                        path.reset()
                        path.moveTo(x - 1.5f * u, groundY - hh)
                        path.lineTo(x + hw / 2f, groundY - hh - 7f * u)
                        path.lineTo(x + hw + 1.5f * u, groundY - hh)
                        path.close()
                        c.drawPath(path, paint)
                        paint.color = Color.rgb(90, 60, 40)
                        c.drawRect(x + hw * 0.4f, groundY - 5.5f * u, x + hw * 0.6f, groundY, paint)
                    } else {
                        paint.color = Color.rgb(100, 70, 40)
                        c.drawRect(x + 4f * u, groundY - 9f * u, x + 5.5f * u, groundY, paint)
                        paint.color = Color.rgb(60, 130, 60)
                        c.drawCircle(x + 4.75f * u, groundY - 12f * u, 5.5f * u, paint)
                    }
                }
                Biome.DESERT -> {
                    paint.color = Color.rgb(232, 190, 120)
                    rect.set(x - spacing * 0.2f, groundY - 10f * u - r * 8f * u, x + spacing * 1.2f, groundY + 10f * u)
                    c.drawOval(rect, paint)
                    if (r > 0.55f) {
                        paint.color = Color.rgb(70, 130, 70)
                        val cx = x + spacing * 0.5f
                        rect.set(cx - 1.2f * u, groundY - 11f * u, cx + 1.2f * u, groundY)
                        c.drawRoundRect(rect, u, u, paint)
                        rect.set(cx - 4f * u, groundY - 8f * u, cx - 2.6f * u, groundY - 4f * u)
                        c.drawRoundRect(rect, u, u, paint)
                        c.drawRect(cx - 4f * u, groundY - 5f * u, cx, groundY - 3.8f * u, paint)
                    }
                }
                Biome.ROAD -> {
                    paint.color = Color.rgb(130, 160, 120)
                    rect.set(x - spacing * 0.3f, groundY - 14f * u - r * 6f * u, x + spacing * 1.3f, groundY + 14f * u)
                    c.drawOval(rect, paint)
                    paint.color = Color.rgb(90, 70, 50)
                    c.drawRect(x, groundY - 30f * u, x + 1f * u, groundY, paint)
                    c.drawRect(x - 3f * u, groundY - 28f * u, x + 4f * u, groundY - 27f * u, paint)
                    line.color = Color.rgb(40, 40, 40)
                    line.strokeWidth = 0.25f * u
                    c.drawLine(x + 4f * u, groundY - 27.5f * u, x + spacing - 3f * u, groundY - 27.5f * u + 2f * u, line)
                }
            }
        }
    }

    private fun drawGround(c: Canvas, bio: Biome) {
        paint.color = bio.ground
        c.drawRect(0f, groundY, w, h, paint)
        paint.color = bio.dirt
        c.drawRect(0f, groundY, w, groundY + 1.2f * u, paint)
        if (bio == Biome.CITY || bio == Biome.ROAD) {
            paint.color = Color.rgb(230, 220, 120)
            val sp = 14f * u
            var x = -(nearOff % sp)
            while (x < w) {
                c.drawRect(x, groundY + 8f * u, x + 7f * u, groundY + 9.2f * u, paint)
                x += sp
            }
        } else {
            paint.color = bio.dirt
            val sp = 9f * u
            val start = floor(nearOff / sp).toInt()
            for (k in 0..(w / sp).toInt() + 1) {
                val idx = start + k
                val x = idx * sp - nearOff
                val r = hash(idx * 7)
                c.drawCircle(x, groundY + (3f + r * 12f) * u, (0.4f + r * 0.6f) * u, paint)
            }
        }
    }

    private fun drawObstacle(c: Canvas, o: Obstacle) {
        if (o.x > w + 20f * u || o.x < -20f * u) return
        val alpha = if (o.hit) 140 else 255
        val top = groundY - o.h
        rect.set(o.x, top, o.x + o.w, groundY)
        when (o.kind) {
            0 -> {
                paint.color = Color.argb(alpha, 200, 40, 30)
                c.drawRoundRect(rect, u, u, paint)
                paint.color = Color.argb(alpha, 120, 20, 15)
                c.drawRect(o.x, top + o.h * 0.25f, o.x + o.w, top + o.h * 0.33f, paint)
                c.drawRect(o.x, top + o.h * 0.67f, o.x + o.w, top + o.h * 0.75f, paint)
            }
            1 -> {
                paint.color = Color.argb(alpha, 160, 110, 60)
                c.drawRect(rect, paint)
                line.color = Color.argb(alpha, 100, 65, 30)
                line.strokeWidth = 0.6f * u
                c.drawRect(rect, line)
                c.drawLine(o.x, top, o.x + o.w, groundY, line)
                c.drawLine(o.x + o.w, top, o.x, groundY, line)
            }
            2 -> {
                paint.color = Color.argb(alpha, 170, 170, 165)
                path.reset()
                path.moveTo(o.x, groundY)
                path.lineTo(o.x + o.w * 0.2f, top)
                path.lineTo(o.x + o.w * 0.8f, top)
                path.lineTo(o.x + o.w, groundY)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.argb(alpha, 230, 120, 30)
                c.drawRect(o.x + o.w * 0.2f, top + 1f * u, o.x + o.w * 0.8f, top + 2f * u, paint)
            }
            else -> {
                paint.color = Color.argb(alpha, 30, 30, 30)
                val th = o.h / 3f
                for (i in 0 until 3) {
                    rect.set(o.x, groundY - (i + 1) * th, o.x + o.w, groundY - i * th + 0.3f * u)
                    c.drawOval(rect, paint)
                }
                paint.color = Color.argb(alpha, 80, 80, 80)
                rect.set(o.x + o.w * 0.3f, top + 0.6f * u, o.x + o.w * 0.7f, top + th - 0.6f * u)
                c.drawOval(rect, paint)
            }
        }
    }

    private fun drawPickup(c: Canvas, p: Pickup) {
        if (p.x > w + 25f * u) return
        val bob = sin(time * 5f) * 1f * u
        paint.color = Color.argb(70, 255, 230, 80)
        c.drawCircle(p.x, groundY - 6f * u + bob, 11f * u, paint)
        drawVehicle(c, p.type, p.x, groundY + bob)
        text.textSize = 3.2f * u
        text.color = Color.WHITE
        c.drawText(p.type.title, p.x, groundY - 16f * u + bob, text)
    }

    private fun drawVehicle(c: Canvas, t: VType, x: Float, y: Float) {
        when (t) {
            VType.BIKE -> {
                line.color = Color.rgb(25, 25, 25)
                line.strokeWidth = 0.6f * u
                c.drawCircle(x - 4.5f * u, y - 3f * u, 3f * u, line)
                c.drawCircle(x + 4.5f * u, y - 3f * u, 3f * u, line)
                line.color = t.color
                line.strokeWidth = 0.8f * u
                c.drawLine(x - 4.5f * u, y - 3f * u, x, y - 6f * u, line)
                c.drawLine(x, y - 6f * u, x + 4.5f * u, y - 3f * u, line)
                c.drawLine(x - 4.5f * u, y - 3f * u, x + 1f * u, y - 3f * u, line)
                c.drawLine(x + 1f * u, y - 3f * u, x, y - 6f * u, line)
                c.drawLine(x + 4.5f * u, y - 3f * u, x + 3.5f * u, y - 8f * u, line)
                c.drawLine(x + 3.5f * u, y - 8f * u, x + 5f * u, y - 8.5f * u, line)
            }
            VType.MOTOR -> {
                paint.color = Color.rgb(20, 20, 20)
                c.drawCircle(x - 5f * u, y - 3.2f * u, 3.2f * u, paint)
                c.drawCircle(x + 5f * u, y - 3.2f * u, 3.2f * u, paint)
                paint.color = Color.rgb(150, 150, 150)
                c.drawCircle(x - 5f * u, y - 3.2f * u, 1.2f * u, paint)
                c.drawCircle(x + 5f * u, y - 3.2f * u, 1.2f * u, paint)
                paint.color = t.color
                rect.set(x - 5.5f * u, y - 8f * u, x + 4.5f * u, y - 4f * u)
                c.drawRoundRect(rect, 1.5f * u, 1.5f * u, paint)
                paint.color = Color.rgb(40, 40, 40)
                rect.set(x - 4.5f * u, y - 8.8f * u, x + 0.5f * u, y - 7.4f * u)
                c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
                line.color = Color.rgb(60, 60, 60)
                line.strokeWidth = 0.7f * u
                c.drawLine(x + 3.5f * u, y - 7.5f * u, x + 5.5f * u, y - 10.5f * u, line)
            }
            VType.CAR -> {
                paint.color = t.color
                rect.set(x - 10f * u, y - 10f * u, x + 10f * u, y - 3f * u)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(50, 72, 38)
                rect.set(x - 7f * u, y - 14f * u, x + 3f * u, y - 10f * u)
                c.drawRect(rect, paint)
                paint.color = Color.rgb(160, 200, 220)
                rect.set(x + 3f * u, y - 14f * u, x + 4.5f * u, y - 10f * u)
                c.drawRect(rect, paint)
                paint.color = Color.rgb(20, 20, 20)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 3.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 3.2f * u, paint)
                paint.color = Color.rgb(140, 140, 140)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 1.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(255, 240, 150)
                c.drawRect(x + 9f * u, y - 9f * u, x + 10.2f * u, y - 7.5f * u, paint)
            }
        }
    }

    /**
     * یک سرباز ساده. dir = 1 یعنی رو به راست، -1 رو به چپ.
     */
    private fun drawSoldier(
        c: Canvas, x: Float, feet: Float, s: Float, dir: Float, uniform: Int, helmet: Int,
        phase: Float, running: Boolean, crouch: Boolean, sitting: Boolean,
        aimToX: Float?, aimToY: Float?, camo: Boolean
    ) {
        val k = u * s
        val drop = if (crouch) 6f * k else 0f
        val hipY = feet - 6f * k + drop
        // پاها
        line.color = Color.rgb(45, 55, 30)
        line.strokeWidth = 1.6f * k
        if (sitting) {
            c.drawLine(x, hipY, x + dir * 3f * k, hipY + 1f * k, line)
            c.drawLine(x + dir * 3f * k, hipY + 1f * k, x + dir * 3.5f * k, feet, line)
        } else if (crouch) {
            c.drawLine(x, hipY, x + dir * 2.5f * k, feet - 2f * k, line)
            c.drawLine(x + dir * 2.5f * k, feet - 2f * k, x + dir * 1.5f * k, feet, line)
            c.drawLine(x, hipY, x - dir * 2f * k, feet, line)
        } else {
            val sw = if (running) sin(phase) * 2.8f * k else 1.2f * k
            c.drawLine(x, hipY, x + sw, feet, line)
            c.drawLine(x, hipY, x - sw, feet, line)
        }
        // بدن
        paint.color = uniform
        rect.set(x - 2.2f * k, feet - 12.5f * k + drop, x + 2.2f * k, hipY + 0.5f * k)
        c.drawRoundRect(rect, 0.8f * k, 0.8f * k, paint)
        if (camo) {
            paint.color = Color.rgb(52, 70, 34)
            c.drawCircle(x - 1f * k, feet - 10.5f * k + drop, 0.7f * k, paint)
            c.drawCircle(x + 1.1f * k, feet - 8.5f * k + drop, 0.8f * k, paint)
            paint.color = Color.rgb(120, 110, 70)
            c.drawCircle(x + 0.6f * k, feet - 11.3f * k + drop, 0.5f * k, paint)
            c.drawCircle(x - 1.2f * k, feet - 7.8f * k + drop, 0.5f * k, paint)
        }
        // سر و کلاه
        val headY = feet - 14.3f * k + drop
        paint.color = Color.rgb(222, 180, 140)
        c.drawCircle(x, headY, 1.8f * k, paint)
        paint.color = helmet
        rect.set(x - 2.3f * k, headY - 2.4f * k, x + 2.3f * k, headY + 1.6f * k)
        c.drawArc(rect, 180f, 180f, true, paint)
        c.drawRect(x - 2.6f * k, headY - 0.5f * k, x + 2.6f * k, headY, paint)
        // تفنگ
        val gx = x + dir * 0.5f * k
        val gy = feet - 10.5f * k + drop
        var ex = gx + dir * 9f * k
        var ey = gy - 0.3f * k
        if (aimToX != null && aimToY != null) {
            val ddx = aimToX - gx
            val ddy = aimToY - gy
            val len = max(1f, sqrt(ddx * ddx + ddy * ddy))
            ex = gx + ddx / len * 9f * k
            ey = gy + ddy / len * 9f * k
        }
        line.color = Color.rgb(25, 25, 25)
        line.strokeWidth = 0.9f * k
        c.drawLine(gx, gy, ex, ey, line)
        line.strokeWidth = 0.7f * k
        val mx = gx + (ex - gx) * 0.35f
        val my = gy + (ey - gy) * 0.35f - 0.9f * k
        c.drawLine(mx - (ex - gx) * 0.12f, my, mx + (ex - gx) * 0.12f, my + (ey - gy) * 0.12f, line)
        // دست
        line.color = uniform
        line.strokeWidth = 1.1f * k
        c.drawLine(x, gy - 1f * k, gx + (ex - gx) * 0.4f, gy + (ey - gy) * 0.4f, line)
    }

    private fun drawPlayer(c: Canvas) {
        if (invuln > 0f && state == State.PLAY && ((time * 12f).toInt() % 2 == 0)) return
        val v = vehicle
        if (v != null) drawVehicle(c, v, playerX, py)
        val crouch = inCover && exposedT <= 0f
        val aiming = aimT > 0f || (inCover && exposedT > 0f)
        drawSoldier(
            c, playerX, riderFeet(), 1f, 1f,
            Color.rgb(84, 104, 56), Color.rgb(64, 82, 42),
            time * 14f, v == null && onGround && !inCover && state == State.PLAY,
            crouch, v != null,
            if (aiming) aimX else null, if (aiming) aimY else null, true
        )
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        if (e.x > w + 20f * u) return
        val s = if (e.boss) 1.25f else 1f
        c.save()
        if (e.dead) c.rotate(min(e.deadT * 300f, 90f), e.x, groundY)
        val uniform = if (e.flash > 0f && !e.dead) Color.WHITE else if (e.boss) Color.rgb(55, 55, 60) else Color.rgb(125, 55, 45)
        val helmet = if (e.boss) Color.rgb(30, 30, 30) else Color.rgb(90, 40, 30)
        drawSoldier(c, e.x, groundY, s, -1f, uniform, helmet, 0f, false, false, false, null, null, false)
        c.restore()
        if (e.dead) return
        if (e.flash > 0f) {
            paint.color = Color.rgb(255, 210, 60)
            c.drawCircle(e.x - 9f * u * s, groundY - 10.8f * u * s, 1.4f * u, paint)
        }
        if (e.boss) {
            val bw = 10f * u
            val by = groundY - 21f * u * s
            paint.color = Color.argb(160, 0, 0, 0)
            c.drawRect(e.x - bw / 2f, by, e.x + bw / 2f, by + 1.4f * u, paint)
            paint.color = Color.rgb(230, 50, 40)
            c.drawRect(e.x - bw / 2f, by, e.x - bw / 2f + bw * e.hp / e.maxHp, by + 1.4f * u, paint)
            paint.color = Color.rgb(240, 200, 60)
            c.drawCircle(e.x, groundY - 10f * u * s, 0.7f * u, paint)
        }
    }

    private fun drawBerm(c: Canvas, b: Berm) {
        if (b.x > w + 20f * u) return
        val bagW = 5f * u
        val bagH = 3.2f * u
        line.color = Color.rgb(120, 100, 60)
        line.strokeWidth = 0.3f * u
        for (row in 0 until 3) {
            val y = groundY - (row + 1) * 3f * u
            var bx = b.x + row * 1f * u + (if (row % 2 == 1) 2.5f * u else 0f)
            val end = b.x + 16f * u - row * 1f * u
            while (bx + bagW <= end + 0.1f) {
                rect.set(bx, y, bx + bagW, y + bagH)
                paint.color = Color.rgb(190, 170, 115)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, line)
                bx += bagW
            }
        }
    }

    private fun drawHud(c: Canvas, bio: Biome) {
        // قلب‌ها
        text.textAlign = Paint.Align.LEFT
        text.textSize = 6f * u
        for (i in 0 until 3) {
            text.color = if (i < hearts) Color.rgb(230, 40, 50) else Color.argb(110, 0, 0, 0)
            c.drawText("♥", 3f * u + i * 6.5f * u, 8f * u, text)
        }
        // امتیاز
        text.textAlign = Paint.Align.CENTER
        text.color = Color.WHITE
        text.textSize = 5f * u
        c.drawText("امتیاز " + score(), w / 2f, 7f * u, text)
        text.textSize = 3.2f * u
        c.drawText(bio.title + "  •  " + dist.toInt() + " متر  •  " + kills + " هدف", w / 2f, 11.5f * u, text)
        // رکورد
        text.textAlign = Paint.Align.RIGHT
        text.textSize = 3.2f * u
        c.drawText("رکورد " + best, w - 3f * u, 6f * u, text)
        // خشاب
        if (reloadT > 0f) {
            text.color = Color.rgb(255, 210, 80)
            c.drawText("در حال خشاب‌گذاری...", w - 3f * u, h - 4f * u, text)
        } else {
            paint.color = Color.rgb(230, 190, 70)
            for (i in 0 until ammo) {
                val x = w - 4f * u - i * 2.4f * u
                rect.set(x - 1.4f * u, h - 9f * u, x, h - 3f * u)
                c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
            }
        }
        // وسیله
        val v = vehicle
        if (v != null) {
            val bw = 22f * u
            val x0 = w / 2f - bw / 2f
            paint.color = Color.argb(140, 0, 0, 0)
            c.drawRect(x0, 14f * u, x0 + bw, 15.6f * u, paint)
            paint.color = v.color
            c.drawRect(x0, 14f * u, x0 + bw * (vehicleT / v.duration).coerceIn(0f, 1f), 15.6f * u, paint)
            text.textAlign = Paint.Align.CENTER
            text.color = Color.WHITE
            text.textSize = 2.8f * u
            c.drawText(v.title, w / 2f, 19f * u, text)
        }
        // دکمه پرش
        if (!inCover && state == State.PLAY) {
            paint.color = Color.argb(45, 255, 255, 255)
            c.drawCircle(10f * u, h - 10f * u, 7f * u, paint)
            text.textAlign = Paint.Align.CENTER
            text.color = Color.argb(200, 255, 255, 255)
            text.textSize = 3.2f * u
            c.drawText("پرش", 10f * u, h - 9f * u, text)
        }
        // پیام
        if (messageT > 0f) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 5f * u
            val a = (min(1f, messageT) * 255).toInt()
            text.color = Color.argb(a, 0, 0, 0)
            c.drawText(message, w / 2f + 0.4f * u, h * 0.32f + 0.4f * u, text)
            text.color = Color.argb(a, 255, 235, 120)
            c.drawText(message, w / 2f, h * 0.32f, text)
        }
        text.textAlign = Paint.Align.CENTER
        text.color = Color.WHITE
    }

    private fun drawMenu(c: Canvas) {
        paint.color = Color.argb(150, 0, 0, 0)
        c.drawRect(0f, 0f, w, h, paint)
        text.textAlign = Paint.Align.CENTER
        text.color = Color.rgb(255, 220, 90)
        text.textSize = 10f * u
        c.drawText("تک‌تیرانداز دونده", w / 2f, h * 0.27f, text)
        text.color = Color.WHITE
        text.textSize = 4f * u
        c.drawText("سمت چپ صفحه: پرش   |   هر جای دیگه: شلیک به همون نقطه", w / 2f, h * 0.43f, text)
        c.drawText("سوار دوچرخه، موتور و جیپ شو تا سریع‌تر بری", w / 2f, h * 0.51f, text)
        c.drawText("پشت خاکریز: لمس کن تا بلند شی و فرمانده رو بزنی", w / 2f, h * 0.59f, text)
        c.drawText("بشکه‌های قرمز با تیر منفجر می‌شن!", w / 2f, h * 0.67f, text)
        text.color = Color.rgb(255, 220, 90)
        text.textSize = 5.5f * u
        val pulse = (180 + 75 * sin(time * 4f)).toInt().coerceIn(0, 255)
        text.color = Color.argb(pulse, 255, 220, 90)
        c.drawText("برای شروع لمس کن", w / 2f, h * 0.82f, text)
        if (best > 0) {
            text.color = Color.WHITE
            text.textSize = 3.5f * u
            c.drawText("رکورد: " + best, w / 2f, h * 0.9f, text)
        }
    }

    private fun drawOver(c: Canvas) {
        paint.color = Color.argb(170, 0, 0, 0)
        c.drawRect(0f, 0f, w, h, paint)
        text.textAlign = Paint.Align.CENTER
        text.color = Color.rgb(240, 80, 70)
        text.textSize = 10f * u
        c.drawText("شکست خوردی!", w / 2f, h * 0.33f, text)
        text.color = Color.WHITE
        text.textSize = 5f * u
        c.drawText("امتیاز: " + score() + "   •   " + dist.toInt() + " متر   •   " + kills + " هدف", w / 2f, h * 0.5f, text)
        c.drawText("رکورد: " + best, w / 2f, h * 0.6f, text)
        if (stateT > 0.8f) {
            text.color = Color.rgb(255, 220, 90)
            c.drawText("برای شروع دوباره لمس کن", w / 2f, h * 0.78f, text)
        }
    }
}
