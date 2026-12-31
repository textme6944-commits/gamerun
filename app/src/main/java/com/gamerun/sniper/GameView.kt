package com.gamerun.sniper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * تک‌تیرانداز دونده - عملیات ویژه
 */
class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private enum class State { MENU, SETTINGS, ARMORY, PLAY, PAUSE, OVER }

    private enum class Biome(
        val fa: String, val en: String, val skyTop: Int, val skyBottom: Int,
        val ground: Int, val groundDark: Int, val far: Int, val mid: Int
    ) {
        CITY("شهر", "City", Color.rgb(22, 34, 58), Color.rgb(112, 146, 190), Color.rgb(58, 60, 66), Color.rgb(30, 32, 36), Color.rgb(40, 52, 74), Color.rgb(62, 72, 90)),
        VILLAGE("روستا", "Village", Color.rgb(60, 132, 206), Color.rgb(190, 226, 246), Color.rgb(96, 140, 62), Color.rgb(62, 96, 40), Color.rgb(110, 150, 140), Color.rgb(160, 125, 90)),
        DESERT("بیابان", "Desert", Color.rgb(226, 132, 74), Color.rgb(250, 214, 150), Color.rgb(214, 172, 108), Color.rgb(170, 130, 78), Color.rgb(214, 150, 104), Color.rgb(198, 148, 92)),
        ROAD("جاده", "Highway", Color.rgb(48, 66, 110), Color.rgb(214, 172, 150), Color.rgb(54, 54, 58), Color.rgb(28, 28, 32), Color.rgb(86, 94, 120), Color.rgb(108, 118, 108))
    }

    private enum class VType(val fa: String, val en: String, val speedMul: Float, val duration: Float, val color: Int, val seat: Float) {
        BIKE("دوچرخه", "Bicycle", 1.3f, 9f, Color.rgb(0, 170, 255), 5f),
        MOTOR("موتور", "Motorbike", 1.6f, 11f, Color.rgb(235, 40, 60), 6f),
        CAR("جیپ", "Jeep", 1.9f, 11f, Color.rgb(64, 84, 52), 8f)
    }

    private enum class Weapon(
        val fa: String, val en: String, val mag: Int, val reload: Float, val cooldown: Float,
        val pad: Float, val auto: Boolean, val unlock: Int, val startReserve: Int, val color: Int, val length: Float
    ) {
        SNIPER("تک‌تیرانداز", "Sniper", 5, 1.2f, 0.35f, 2f, false, 0, -1, Color.rgb(0, 220, 255), 10.5f),
        ASSAULT("تفنگ تهاجمی", "Assault rifle", 30, 1.4f, 0.09f, 3f, true, 1500, 90, Color.rgb(110, 255, 140), 8.5f),
        SHOTGUN("شاتگان", "Shotgun", 6, 1.3f, 0.55f, 9f, false, 3000, 24, Color.rgb(255, 170, 40), 7.5f),
        MACHINE("مسلسل", "Machine gun", 80, 2.2f, 0.05f, 3f, true, 6000, 160, Color.rgb(255, 80, 130), 9.5f)
    }

    private class Obstacle(var x: Float, val w: Float, val h: Float, val kind: Int) {
        var hit = false
    }

    private class Enemy(var x: Float, val boss: Boolean, var fireT: Float, val bermGuard: Boolean) {
        var dead = false
        var deadT = 0f
        var flash = 0f
        var cycleT = 0f
        var hidden = false
        var nextLow = false
    }

    private class Bullet(var x: Float, var y: Float, val vx: Float, val vy: Float, val low: Boolean)
    private class Pickup(var x: Float, val kind: Int, val vtype: VType?) {
        var taken = false
    }

    private class Star(var x: Float, val y: Float) {
        var taken = false
    }

    private class Grenade(var x: Float, var y: Float, val vx: Float, var vy: Float, val fuse: Float) {
        var t = 0f
    }

    private class Blast(var x: Float, val y: Float) {
        var t = 0f
    }

    private class Tracer(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int) {
        var t = 0.15f
    }

    private class Berm(var x: Float) {
        var cleared = false
    }

    private class UiBtn(val id: Int, val r: RectF)

    companion object {
        private const val P_VEHICLE = 0
        private const val P_AMMO = 1
        private const val P_GRENADE = 2
        private const val P_HEALTH = 3
        private const val STAGE_LEN = 450f
        private val NEON = Color.rgb(0, 229, 255)
        private val PANEL = Color.argb(170, 12, 18, 28)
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
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val skyPaint = Paint()
    private val groundPaint = Paint()
    private var shaderBiome: Biome? = null
    private var shaderH = 0f
    private val rect = RectF()
    private val path = Path()
    private val buttons = ArrayList<UiBtn>()

    private var w = 1f
    private var h = 1f
    private var u = 1f
    private var groundY = 1f
    private var playerX = 1f

    // settings
    private var difficulty = 1
    private var startStage = 0
    private var lang = 0
    private var vibrateOn = true
    private var aimAssist = true
    private var settingsReturn = State.MENU

    private var state = State.MENU
    private var stateT = 0f
    private var time = 0f
    private var py = 0f
    private var vy = 0f
    private var onGround = true
    private var hearts = 3
    private var maxHearts = 3
    private var invuln = 0f
    private var points = 0
    private var best = 0
    private var dist = 0f
    private var distStart = 0f
    private var farOff = 0f
    private var midOff = 0f
    private var nearOff = 0f
    private var vehicle: VType? = null
    private var vehicleT = 0f
    private var weapon = Weapon.SNIPER
    private var selectedWeapon = Weapon.SNIPER
    private var unlockedMask = 1
    private val mags = IntArray(4)
    private val reserve = IntArray(4)
    private var reloadT = 0f
    private var cooldownT = 0f
    private var grenades = 2
    private var berm: Berm? = null
    private var inCover = false
    private var exposedT = 0f
    private var nextObstacle = 0f
    private var nextEnemy = 0f
    private var nextPickup = 0f
    private var nextSupply = 0f
    private var nextBerm = 0f
    private var aimX = 0f
    private var aimY = 0f
    private var aimT = 0f
    private var shake = 0f
    private var message = ""
    private var messageT = 0f
    private var kills = 0
    private var firePointer = -1
    private var fireX = 0f
    private var fireY = 0f
    private var crouchPointer = -1
    private var muzzleX = 0f
    private var muzzleY = 0f

    private val obstacles = ArrayList<Obstacle>()
    private val enemies = ArrayList<Enemy>()
    private val bullets = ArrayList<Bullet>()
    private val pickups = ArrayList<Pickup>()
    private val stars = ArrayList<Star>()
    private val grenadesInAir = ArrayList<Grenade>()
    private val blasts = ArrayList<Blast>()
    private val tracers = ArrayList<Tracer>()

    init {
        holder.addCallback(this)
        isFocusable = true
        best = prefs.getInt("best", 0)
        difficulty = prefs.getInt("difficulty", 1)
        startStage = prefs.getInt("startStage", 0)
        lang = prefs.getInt("lang", 0)
        vibrateOn = prefs.getBoolean("vibrate", true)
        aimAssist = prefs.getBoolean("aimAssist", true)
        unlockedMask = prefs.getInt("unlocked", 1) or 1
        selectedWeapon = Weapon.values()[prefs.getInt("weapon", 0).coerceIn(0, 3)]
        if (!isUnlocked(selectedWeapon)) selectedWeapon = Weapon.SNIPER
    }

    private fun tr(fa: String, en: String) = if (lang == 0) fa else en
    private fun Biome.title() = tr(fa, en)
    private fun VType.title() = tr(fa, en)
    private fun Weapon.title() = tr(fa, en)
    private fun isUnlocked(wp: Weapon) = (unlockedMask and (1 shl wp.ordinal)) != 0

    private fun saveSettings() {
        prefs.edit()
            .putInt("difficulty", difficulty)
            .putInt("startStage", startStage)
            .putInt("lang", lang)
            .putBoolean("vibrate", vibrateOn)
            .putBoolean("aimAssist", aimAssist)
            .putInt("unlocked", unlockedMask)
            .putInt("weapon", selectedWeapon.ordinal)
            .apply()
    }

    @Suppress("DEPRECATION")
    private fun buzz(ms: Long) {
        if (!vibrateOn) return
        try {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                v.vibrate(ms)
            }
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- lifecycle

    fun pauseGame() {
        synchronized(lock) {
            if (state == State.PLAY) {
                state = State.PAUSE
                firePointer = -1
                crouchPointer = -1
            }
        }
    }

    /** returns true if handled */
    fun onBack(): Boolean {
        synchronized(lock) {
            return when (state) {
                State.PLAY -> { pauseGame(); true }
                State.PAUSE -> { state = State.PLAY; true }
                State.SETTINGS -> { saveSettings(); state = settingsReturn; true }
                State.ARMORY, State.OVER -> { state = State.MENU; true }
                State.MENU -> false
            }
        }
    }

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
            playerX = w * 0.2f
            shaderBiome = null
            if (state != State.PLAY && state != State.PAUSE || py > groundY || py <= 0f) py = groundY
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        running = false
        pauseGame()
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

    // ---------------------------------------------------------------- HUD geometry

    private fun jumpCx() = 10f * u
    private fun jumpCy() = h - 25f * u
    private fun crouchCx() = 25f * u
    private fun crouchCy() = h - 10f * u
    private fun grenadeCx() = w - 10f * u
    private fun grenadeCy() = h - 27f * u
    private fun pauseCx() = w - 7f * u
    private fun pauseCy() = 7f * u
    private fun btnR() = 7f * u
    private fun weaponPanel(r: RectF) = r.set(w - 44f * u, h - 15f * u, w - 3f * u, h - 3f * u)

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    // ---------------------------------------------------------------- input

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        synchronized(lock) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val i = ev.actionIndex
                    pointerDown(ev.getPointerId(i), ev.getX(i), ev.getY(i))
                }
                MotionEvent.ACTION_MOVE -> {
                    for (i in 0 until ev.pointerCount) {
                        if (ev.getPointerId(i) == firePointer) {
                            fireX = ev.getX(i)
                            fireY = ev.getY(i)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> pointerUp(ev.getPointerId(ev.actionIndex))
                MotionEvent.ACTION_CANCEL -> {
                    firePointer = -1
                    crouchPointer = -1
                }
            }
        }
        return true
    }

    private fun pointerUp(id: Int) {
        if (id == firePointer) firePointer = -1
        if (id == crouchPointer) crouchPointer = -1
    }

    private fun pointerDown(id: Int, x: Float, y: Float) {
        if (state != State.PLAY) {
            for (b in buttons) {
                if (b.r.contains(x, y)) {
                    onButton(b.id)
                    return
                }
            }
            if (state == State.OVER && stateT > 1f && buttons.isEmpty()) reset()
            return
        }
        // play
        if (inCircle(x, y, pauseCx(), pauseCy(), 6f * u)) {
            pauseGame(); return
        }
        if (inCircle(x, y, grenadeCx(), grenadeCy(), btnR())) {
            throwGrenade(); return
        }
        weaponPanel(rect)
        if (rect.contains(x, y)) {
            switchWeapon(); return
        }
        if (!inCover && inCircle(x, y, jumpCx(), jumpCy(), btnR() * 1.15f)) {
            jump(); return
        }
        if (inCircle(x, y, crouchCx(), crouchCy(), btnR() * 1.15f)) {
            crouchPointer = id; return
        }
        firePointer = id
        fireX = x
        fireY = y
        tryShoot(x, y)
    }

    private fun onButton(id: Int) {
        buzz(8)
        when (id) {
            1 -> reset()
            2 -> state = State.ARMORY
            3 -> { settingsReturn = State.MENU; state = State.SETTINGS }
            4 -> { saveSettings(); state = if (state == State.SETTINGS) settingsReturn else State.MENU }
            in 10..13 -> {
                val wp = Weapon.values()[id - 10]
                if (isUnlocked(wp)) {
                    selectedWeapon = wp
                    saveSettings()
                }
            }
            20 -> difficulty = (difficulty + 1) % 3
            21 -> startStage = (startStage + 1) % 4
            22 -> lang = (lang + 1) % 2
            23 -> vibrateOn = !vibrateOn
            24 -> aimAssist = !aimAssist
            30 -> state = State.PLAY
            31 -> { settingsReturn = State.PAUSE; state = State.SETTINGS }
            32 -> state = State.MENU
            40 -> reset()
            41 -> state = State.MENU
        }
        stateT = 0f
    }

    private fun jump() {
        if (onGround) {
            vy = -107f * u
            onGround = false
        }
    }

    private fun switchWeapon() {
        val all = Weapon.values()
        var i = weapon.ordinal
        for (n in 0 until 4) {
            i = (i + 1) % 4
            if (isUnlocked(all[i])) break
        }
        if (all[i] != weapon) {
            weapon = all[i]
            reloadT = 0f
            cooldownT = 0.2f
            showMessage(weapon.title())
        }
    }

    private fun startReload() {
        val i = weapon.ordinal
        if (reloadT > 0f || mags[i] >= weapon.mag) return
        if (reserve[i] == 0) {
            showMessage(tr("فشنگ تموم شد!", "Out of ammo!"))
            weapon = Weapon.SNIPER
            return
        }
        reloadT = weapon.reload
    }

    private fun finishReload() {
        val i = weapon.ordinal
        val need = weapon.mag - mags[i]
        if (reserve[i] < 0) {
            mags[i] = weapon.mag
        } else {
            val take = min(need, reserve[i])
            mags[i] += take
            reserve[i] -= take
        }
    }

    private fun enemyHit(e: Enemy, x: Float, y: Float, pad: Float): Boolean {
        if (e.dead || e.hidden) return false
        val s = if (e.boss) 1.25f else 1f
        val half = 3.5f * u * s
        val top = groundY - 17.5f * u * s
        return x > e.x - half - pad && x < e.x + half + pad && y > top - pad && y < groundY + pad
    }

    private fun tryShoot(x: Float, y: Float) {
        if (cooldownT > 0f || reloadT > 0f) return
        val i = weapon.ordinal
        if (mags[i] <= 0) {
            startReload(); return
        }
        mags[i]--
        cooldownT = weapon.cooldown
        if (inCover) exposedT = 0.8f
        aimX = x
        aimY = y
        aimT = 0.4f
        tracers.add(Tracer(muzzleX, muzzleY, x, y, weapon.color))
        buzz(if (weapon == Weapon.SNIPER || weapon == Weapon.SHOTGUN) 18L else 6L)

        val pad = weapon.pad * u + if (aimAssist) 3f * u else 0.8f * u
        if (weapon == Weapon.SHOTGUN) {
            for (e in enemies) if (enemyHit(e, x, y, pad)) kill(e)
        } else {
            var target: Enemy? = null
            var bestD = Float.MAX_VALUE
            for (e in enemies) {
                if (enemyHit(e, x, y, pad)) {
                    val d = abs(e.x - x)
                    if (d < bestD) {
                        bestD = d; target = e
                    }
                }
            }
            if (target != null) kill(target)
        }
        // red barrels explode
        for (o in obstacles) {
            if (o.kind == 0 && !o.hit && x > o.x - pad && x < o.x + o.w + pad && y > groundY - o.h - pad && y < groundY + pad) {
                explode(o.x + o.w / 2f, groundY - o.h / 2f)
                break
            }
        }
        if (mags[i] <= 0) startReload()
    }

    private fun kill(e: Enemy) {
        if (e.dead) return
        e.dead = true
        e.flash = 0.15f
        kills++
        points += if (e.boss) 300 else 100
        if (e.boss) showMessage(tr("فرمانده نابود شد! +300", "Commander down! +300"))
        val chance = min(0.4f, 0.12f + score() / 25000f)
        if (!e.bermGuard && rnd.nextFloat() < chance) spawnSupply(e.x)
    }

    private fun throwGrenade() {
        if (grenades <= 0) {
            showMessage(tr("نارنجک نداری", "No grenades"))
            return
        }
        grenades--
        if (inCover) exposedT = 0.8f
        var target = playerX + w * 0.45f
        var bestD = Float.MAX_VALUE
        for (e in enemies) {
            if (!e.dead && e.x > playerX + 8f * u && e.x < w && e.x - playerX < bestD) {
                bestD = e.x - playerX
                target = e.x
            }
        }
        val x0 = playerX + 2f * u
        val y0 = riderFeet() - 15f * u
        val t = 0.9f
        val g = 200f * u
        val vy0 = (groundY - 1f * u - y0 - 0.5f * g * t * t) / t
        grenadesInAir.add(Grenade(x0, y0, (target - x0) / t, vy0, t))
    }

    private fun explode(x: Float, y: Float) {
        blasts.add(Blast(x, y))
        shake = 12f
        buzz(40)
        val r = 18f * u
        for (e in enemies) if (!e.dead && abs(e.x - x) < r) kill(e)
        for (o in obstacles) {
            if (!o.hit && abs(o.x + o.w / 2f - x) < r) {
                o.hit = true
                o.x = -10000f
                points += 30
            }
        }
    }

    // ---------------------------------------------------------------- game logic

    private fun reset() {
        obstacles.clear(); enemies.clear(); bullets.clear(); pickups.clear(); tracers.clear()
        stars.clear(); grenadesInAir.clear(); blasts.clear()
        time = 0f; py = groundY; vy = 0f; onGround = true
        maxHearts = when (difficulty) { 0 -> 5; 1 -> 3; else -> 2 }
        hearts = maxHearts
        invuln = 1.5f; points = 0; kills = 0
        distStart = startStage * STAGE_LEN
        dist = distStart
        vehicle = null; vehicleT = 0f
        for (wp in Weapon.values()) {
            mags[wp.ordinal] = wp.mag
            reserve[wp.ordinal] = wp.startReserve
        }
        weapon = if (isUnlocked(selectedWeapon)) selectedWeapon else Weapon.SNIPER
        reloadT = 0f; cooldownT = 0f
        grenades = when (difficulty) { 0 -> 4; 1 -> 2; else -> 1 }
        berm = null; inCover = false; exposedT = 0f
        nextObstacle = dist + 40f; nextEnemy = dist + 60f; nextPickup = dist + 140f
        nextSupply = dist + 110f; nextBerm = dist + 330f
        firePointer = -1; crouchPointer = -1
        state = State.PLAY
        stateT = 0f
        showMessage(tr("مرحله ", "Stage ") + stage() + " • " + biome().title())
    }

    private fun score(): Int = (dist - distStart).toInt() + points
    private fun stage(): Int = (dist / STAGE_LEN).toInt() + 1
    private fun biome(): Biome = Biome.values()[(dist / STAGE_LEN).toInt() % 4]

    private fun speed(): Float {
        val dm = when (difficulty) { 0 -> 0.9f; 1 -> 1f; else -> 1.15f }
        val base = u * (55f + min((dist - distStart) / 25f, 45f)) * dm
        return base * (vehicle?.speedMul ?: 1f)
    }

    private fun riderFeet(): Float = py - (vehicle?.seat ?: 0f) * u
    private fun crouching(): Boolean = crouchPointer != -1 || (inCover && exposedT <= 0f)

    private fun playerTop(): Float {
        val crouch = crouching()
        return if (vehicle != null) {
            if (crouch) py - 11f * u else riderFeet() - 16f * u
        } else {
            if (crouch) py - 9f * u else py - 17f * u
        }
    }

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
            if (state == State.MENU || state == State.SETTINGS || state == State.ARMORY) {
                farOff += 10f * u * dt
                midOff += 20f * u * dt
                nearOff += 40f * u * dt
            }
            return
        }

        for (b in blasts) b.t += dt
        blasts.removeAll { it.t > 0.6f }

        val prevStage = stage()
        val dx = if (inCover) 0f else speed() * dt
        dist += dx / (4f * u)
        farOff += dx * 0.15f
        midOff += dx * 0.45f
        nearOff += dx
        if (stage() != prevStage) showMessage(tr("مرحله ", "Stage ") + stage() + " • " + biome().title())

        // player physics
        vy += 260f * u * dt
        py += vy * dt
        if (py >= groundY) {
            py = groundY
            vy = 0f
            onGround = true
        }
        if (invuln > 0f) invuln -= dt
        if (exposedT > 0f) exposedT -= dt
        if (cooldownT > 0f) cooldownT -= dt
        if (reloadT > 0f) {
            reloadT -= dt
            if (reloadT <= 0f) {
                reloadT = 0f
                finishReload()
            }
        }
        val v = vehicle
        if (v != null) {
            vehicleT -= dt
            if (vehicleT <= 0f) {
                vehicle = null
                showMessage(tr("پیاده شدی", "Dismounted"))
            }
        }
        if (firePointer != -1 && weapon.auto) tryShoot(fireX, fireY)

        // unlocks
        for (wp in Weapon.values()) {
            if (!isUnlocked(wp) && score() >= wp.unlock) {
                unlockedMask = unlockedMask or (1 shl wp.ordinal)
                reserve[wp.ordinal] = max(reserve[wp.ordinal], wp.startReserve)
                saveSettings()
                showMessage(tr("سلاح جدید: ", "New weapon: ") + wp.title())
                buzz(60)
            }
        }

        // world movement
        for (o in obstacles) o.x -= dx
        for (e in enemies) {
            e.x -= dx
            if (e.dead) e.deadT += dt
            if (e.flash > 0f) e.flash -= dt
            if (e.boss && !e.dead) {
                e.cycleT += dt
                e.hidden = (e.cycleT % 2.8f) > 1.8f
            }
        }
        for (p in pickups) p.x -= dx
        for (s in stars) s.x -= dx
        for (b in blasts) b.x -= dx
        berm?.let { it.x -= dx }
        for (b in bullets) {
            b.x += b.vx * dt
            b.y += b.vy * dt
        }
        val git = grenadesInAir.iterator()
        while (git.hasNext()) {
            val g = git.next()
            g.t += dt
            g.x += g.vx * dt - dx
            g.vy += 200f * u * dt
            g.y += g.vy * dt
            if (g.t >= g.fuse || g.y >= groundY - 0.5f * u) {
                explode(g.x, min(g.y, groundY - 2f * u))
                git.remove()
            }
        }

        // spawning
        if (!inCover && berm == null) {
            if (dist >= nextBerm) {
                spawnBerm()
            } else {
                if (dist >= nextObstacle) {
                    spawnObstacle()
                    nextObstacle = dist + (if (vehicle != null) 18f else 25f) + rnd.nextFloat() * 30f
                }
                if (dist >= nextEnemy) {
                    spawnEnemy()
                    val dm = when (difficulty) { 0 -> 1.3f; 1 -> 1f; else -> 0.75f }
                    nextEnemy = dist + (26f + rnd.nextFloat() * 38f) * dm
                }
                if (dist >= nextPickup) {
                    spawnVehicle()
                    nextPickup = dist + 150f + rnd.nextFloat() * 110f
                }
                if (dist >= nextSupply) {
                    spawnSupply(w + 8f * u)
                    nextSupply = dist + max(60f, 220f - score() / 40f) + rnd.nextFloat() * 40f
                }
            }
        }

        // berm
        val bm = berm
        if (bm != null && !bm.cleared && !inCover && bm.x <= playerX + 5f * u) {
            bm.x = playerX + 5f * u
            inCover = true
            vehicle = null
            showMessage(tr("پشت خاکریز! لمس کن، بلند شو و بزن", "Take cover! Tap to pop up and shoot"))
        }
        if (inCover && bm != null && enemies.none { it.bermGuard && !it.dead }) {
            inCover = false
            bm.cleared = true
            points += 250
            showMessage(tr("خاکریز پاک شد! +250", "Position cleared! +250"))
            nextBerm = dist + 360f + rnd.nextFloat() * 150f
            nextObstacle = dist + 30f
            nextEnemy = dist + 40f
            if (onGround) {
                vy = -95f * u
                onGround = false
            }
        }
        if (bm != null && bm.x + 20f * u < 0f) berm = null

        // enemy fire
        val fireMul = when (difficulty) { 0 -> 1.5f; 1 -> 1f; else -> 0.7f }
        val bulletSpeed = 115f * u * when (difficulty) { 0 -> 0.8f; 1 -> 1f; else -> 1.2f }
        for (e in enemies) {
            if (e.dead || e.hidden) continue
            if (e.x > w - 2f * u || e.x < playerX + 10f * u) continue
            e.fireT -= dt
            if (e.fireT <= 0f) {
                e.fireT = (if (e.boss) 1.3f + rnd.nextFloat() * 0.5f else 2.2f + rnd.nextFloat() * 1.4f) * fireMul
                val s = if (e.boss) 1.25f else 1f
                val sx = e.x - 9f * u * s
                val sy = groundY - 11.5f * u * s
                val low = e.nextLow
                val ty = if (low) groundY - 3f * u else groundY - 12f * u
                val t = max(0.2f, (sx - playerX) / bulletSpeed)
                bullets.add(Bullet(sx, sy, -bulletSpeed, (ty - sy) / t, low))
                e.flash = 0.1f
                e.nextLow = stage() >= 2 && rnd.nextFloat() < (if (e.boss) 0.45f else 0.25f)
            }
        }

        // enemy contact
        for (e in enemies) {
            if (!e.dead && !e.bermGuard && e.x < playerX + 3f * u) {
                e.dead = true
                if (vehicle == VType.CAR) {
                    kills++
                    points += 100
                } else {
                    hitPlayer()
                }
            }
        }

        // bullets
        val hidden = inCover && exposedT <= 0f
        val top = playerTop()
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
            if (abs(b.x - playerX) < 3f * u && b.y > top && b.y < py) {
                bit.remove()
                if (!hidden) hitPlayer()
            }
        }

        // obstacles & ramps
        for (o in obstacles) {
            if (o.hit) continue
            if (playerX + 2.5f * u > o.x && playerX - 2.5f * u < o.x + o.w && py > groundY - o.h + 0.5f * u) {
                o.hit = true
                if (o.kind == 4) {
                    if (vehicle != null) {
                        vy = -158f * u
                        points += 50
                        spawnStars()
                        showMessage(tr("پرش! +50", "Jump! +50"))
                        buzz(30)
                    } else {
                        vy = -90f * u
                    }
                    onGround = false
                } else if (vehicle == VType.CAR) {
                    points += 20
                    shake = 6f
                    o.x = -10000f
                } else {
                    hitPlayer()
                }
            }
        }

        // pickups
        val pTop = riderFeet() - 16f * u
        for (p in pickups) {
            if (p.taken || abs(p.x - playerX) > 6f * u) continue
            val py0 = if (p.kind == P_VEHICLE) groundY - 6f * u else groundY - 5f * u
            if (py0 < pTop - 4f * u || py0 > py + 4f * u) continue
            p.taken = true
            buzz(20)
            when (p.kind) {
                P_VEHICLE -> {
                    val t = p.vtype ?: VType.BIKE
                    vehicle = t
                    vehicleT = t.duration
                    showMessage(tr("سوار ", "Riding ") + t.title() + tr(" شدی!", "!"))
                }
                P_AMMO -> {
                    for (wp in Weapon.values()) if (wp.startReserve > 0 && isUnlocked(wp)) reserve[wp.ordinal] += wp.mag * 2
                    showMessage(tr("+ فشنگ", "+ Ammo"))
                }
                P_GRENADE -> {
                    grenades = min(9, grenades + 2)
                    showMessage(tr("+2 نارنجک", "+2 Grenades"))
                }
                else -> {
                    hearts = min(maxHearts, hearts + 1)
                    showMessage(tr("+ جان", "+ Health"))
                }
            }
        }
        for (s in stars) {
            if (!s.taken && abs(s.x - playerX) < 5f * u && s.y > pTop - 3f * u && s.y < py + 2f * u) {
                s.taken = true
                points += 25
            }
        }

        // cleanup
        val off = -30f * u
        obstacles.removeAll { it.x + it.w < off }
        enemies.removeAll { it.x < off || (it.dead && it.deadT > 1.5f) }
        pickups.removeAll { it.taken || it.x < off }
        stars.removeAll { it.taken || it.x < off }
    }

    private fun hitPlayer() {
        if (invuln > 0f) return
        shake = 10f
        buzz(120)
        val v = vehicle
        if (v != null) {
            showMessage(v.title() + tr(" از دست رفت!", " destroyed!"))
            vehicle = null
            invuln = 1f
            return
        }
        hearts--
        invuln = 1.3f
        if (hearts <= 0) {
            state = State.OVER
            stateT = 0f
            firePointer = -1
            crouchPointer = -1
            if (score() > best) {
                best = score()
                prefs.edit().putInt("best", best).apply()
            }
        }
    }

    private fun spawnObstacle() {
        if (vehicle != null && rnd.nextFloat() < 0.5f) {
            obstacles.add(Obstacle(w + 5f * u, 13f * u, 5.5f * u, 4))
            return
        }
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
        val e = Enemy(w + 6f * u, false, 0.5f + rnd.nextFloat() * 1.2f, false)
        e.nextLow = stage() >= 2 && rnd.nextFloat() < 0.25f
        enemies.add(e)
    }

    private fun spawnVehicle() {
        val t = when (biome()) {
            Biome.ROAD, Biome.DESERT -> if (rnd.nextFloat() < 0.5f) VType.CAR else VType.values()[rnd.nextInt(3)]
            else -> VType.values()[rnd.nextInt(3)]
        }
        pickups.add(Pickup(w + 8f * u, P_VEHICLE, t))
    }

    private fun spawnSupply(x: Float) {
        val r = rnd.nextFloat()
        val kind = when {
            r < 0.2f && hearts < maxHearts -> P_HEALTH
            r < 0.55f -> P_GRENADE
            else -> P_AMMO
        }
        pickups.add(Pickup(x, kind, null))
    }

    private fun spawnStars() {
        for (i in 0 until 5) {
            val x = playerX + 22f * u + i * 9f * u
            val y = groundY - 26f * u - sin(i / 4f * PI.toFloat()) * 12f * u
            stars.add(Star(x, y))
        }
    }

    private fun spawnBerm() {
        val bx = w + 4f * u
        berm = Berm(bx)
        obstacles.removeAll { it.x > bx - 30f * u }
        pickups.removeAll { it.x > bx - 10f * u }
        enemies.add(Enemy(bx + w * 0.55f, true, 1.5f, true))
        enemies.add(Enemy(bx + w * 0.30f, false, 2f, true))
        if (stage() >= 3) enemies.add(Enemy(bx + w * 0.42f, false, 2.6f, true))
        if (stage() >= 5) enemies.add(Enemy(bx + w * 0.66f, true, 2.2f, true).also { it.cycleT = 1.2f })
    }

    // ---------------------------------------------------------------- rendering helpers

    private fun hash(i: Int): Float {
        val v = i * 1103515245 + 12345
        return ((v ushr 8) and 0xFFFF) / 65535f
    }

    private fun panel(c: Canvas, r: RectF, radius: Float, fill: Int, stroke: Int) {
        paint.color = fill
        c.drawRoundRect(r, radius, radius, paint)
        if (stroke != 0) {
            line.color = stroke
            line.strokeWidth = 0.3f * u
            c.drawRoundRect(r, radius, radius, line)
        }
    }

    private fun drawText(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        text.textSize = size
        text.color = color
        text.textAlign = align
        c.drawText(s, x, y, text)
    }

    private fun button(c: Canvas, id: Int, r: RectF, label: String, accent: Int = NEON, filled: Boolean = false) {
        buttons.add(UiBtn(id, RectF(r)))
        if (filled) {
            panel(c, r, r.height() / 2f, accent, 0)
            drawText(c, label, r.centerX(), r.centerY() + 1.6f * u, 4.4f * u, Color.rgb(8, 14, 22))
        } else {
            panel(c, r, r.height() / 2f, PANEL, accent)
            drawText(c, label, r.centerX(), r.centerY() + 1.5f * u, 4f * u, Color.WHITE)
        }
    }

    private fun heart(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        path.reset()
        path.moveTo(cx, cy + s * 0.9f)
        path.cubicTo(cx - s * 1.7f, cy - s * 0.1f, cx - s * 0.7f, cy - s * 1.4f, cx, cy - s * 0.45f)
        path.cubicTo(cx + s * 0.7f, cy - s * 1.4f, cx + s * 1.7f, cy - s * 0.1f, cx, cy + s * 0.9f)
        path.close()
        paint.color = color
        c.drawPath(path, paint)
    }

    private fun chevron(c: Canvas, cx: Float, cy: Float, s: Float, up: Boolean, color: Int) {
        line.color = color
        line.strokeWidth = 0.9f * u
        val d = if (up) -1f else 1f
        c.drawLine(cx - s, cy - d * s * 0.4f, cx, cy + d * s * 0.5f, line)
        c.drawLine(cx, cy + d * s * 0.5f, cx + s, cy - d * s * 0.4f, line)
    }

    // ---------------------------------------------------------------- render

    private fun render(c: Canvas) {
        buttons.clear()
        val bio = biome()
        c.save()
        if (shake > 0f) {
            c.translate((rnd.nextFloat() - 0.5f) * shake * u * 0.3f, (rnd.nextFloat() - 0.5f) * shake * u * 0.3f)
        }
        drawSky(c, bio)
        drawFar(c, bio)
        drawMid(c, bio)
        drawGround(c, bio)
        for (o in obstacles) drawObstacle(c, o)
        for (p in pickups) drawPickup(c, p)
        for (s in stars) drawStar(c, s)
        for (e in enemies) drawEnemy(c, e)
        drawPlayer(c)
        berm?.let { drawBerm(c, it.x, 16f * u, 3) }

        for (b in bullets) {
            line.color = if (b.low) Color.rgb(255, 70, 60) else Color.rgb(255, 220, 80)
            line.strokeWidth = 0.7f * u
            val len = max(1f, sqrt(b.vx * b.vx + b.vy * b.vy))
            c.drawLine(b.x, b.y, b.x - b.vx / len * 3f * u, b.y - b.vy / len * 3f * u, line)
        }
        for (g in grenadesInAir) {
            paint.color = Color.rgb(50, 70, 40)
            c.drawCircle(g.x, g.y, 1.3f * u, paint)
            paint.color = Color.rgb(255, 80, 60)
            c.drawCircle(g.x + 0.6f * u, g.y - 0.9f * u, 0.4f * u, paint)
        }
        for (b in blasts) {
            val p = b.t / 0.6f
            paint.color = Color.argb((220 * (1f - p)).toInt().coerceIn(0, 255), 255, 160, 40)
            c.drawCircle(b.x, b.y, (6f + p * 16f) * u, paint)
            paint.color = Color.argb((255 * (1f - p)).toInt().coerceIn(0, 255), 255, 240, 160)
            c.drawCircle(b.x, b.y, (3f + p * 8f) * u, paint)
        }
        line.strokeWidth = 0.35f * u
        for (t in tracers) {
            val a = (255 * (t.t / 0.15f)).toInt().coerceIn(0, 255)
            line.color = Color.argb(a, Color.red(t.color), Color.green(t.color), Color.blue(t.color))
            c.drawLine(t.x1, t.y1, t.x2, t.y2, line)
        }
        if (aimT > 0f && state == State.PLAY) {
            line.color = Color.argb(230, 255, 60, 60)
            line.strokeWidth = 0.35f * u
            c.drawCircle(aimX, aimY, 3f * u, line)
            c.drawLine(aimX - 5f * u, aimY, aimX - 1.5f * u, aimY, line)
            c.drawLine(aimX + 1.5f * u, aimY, aimX + 5f * u, aimY, line)
            c.drawLine(aimX, aimY - 5f * u, aimX, aimY - 1.5f * u, line)
            c.drawLine(aimX, aimY + 1.5f * u, aimX, aimY + 5f * u, line)
        }
        c.restore()

        when (state) {
            State.PLAY -> drawHud(c, bio)
            State.PAUSE -> { drawHud(c, bio); drawPause(c) }
            State.MENU -> drawMenu(c)
            State.SETTINGS -> drawSettings(c)
            State.ARMORY -> drawArmory(c)
            State.OVER -> { drawHud(c, bio); drawOver(c) }
        }
    }

    private fun drawSky(c: Canvas, bio: Biome) {
        if (shaderBiome != bio || shaderH != h) {
            skyPaint.shader = LinearGradient(0f, 0f, 0f, groundY, bio.skyTop, bio.skyBottom, Shader.TileMode.CLAMP)
            groundPaint.shader = LinearGradient(0f, groundY, 0f, h, bio.ground, bio.groundDark, Shader.TileMode.CLAMP)
            shaderBiome = bio
            shaderH = h
        }
        c.drawRect(-10f * u, -10f * u, w + 10f * u, groundY + 1f, skyPaint)
        val sx = w * 0.78f
        val sy = h * 0.2f
        paint.color = Color.argb(50, 255, 240, 200)
        c.drawCircle(sx, sy, 14f * u, paint)
        paint.color = if (bio == Biome.CITY) Color.rgb(230, 235, 245) else Color.rgb(255, 244, 210)
        c.drawCircle(sx, sy, 6.5f * u, paint)
    }

    private fun drawFar(c: Canvas, bio: Biome) {
        val spacing = 34f * u
        val start = floor(farOff / spacing).toInt()
        val count = (w / spacing).toInt() + 3
        paint.color = bio.far
        for (k in -1 until count) {
            val idx = start + k
            val x = idx * spacing - farOff
            val r = hash(idx * 3 + 1)
            if (bio == Biome.CITY) {
                var bx = x
                for (j in 0 until 3) {
                    val bh = (22f + hash(idx * 7 + j) * 30f) * u
                    c.drawRect(bx, groundY - bh, bx + 10f * u, groundY, paint)
                    bx += 11f * u
                }
            } else {
                path.reset()
                path.moveTo(x - spacing * 0.4f, groundY)
                path.lineTo(x + spacing * 0.5f, groundY - (18f + r * 22f) * u)
                path.lineTo(x + spacing * 1.4f, groundY)
                path.close()
                c.drawPath(path, paint)
            }
        }
    }

    private fun drawMid(c: Canvas, bio: Biome) {
        val spacing = when (bio) {
            Biome.CITY -> 20f * u
            Biome.VILLAGE -> 28f * u
            Biome.DESERT -> 40f * u
            Biome.ROAD -> 32f * u
        }
        val start = floor(midOff / spacing).toInt()
        val count = (w / spacing).toInt() + 3
        for (k in -1 until count) {
            val idx = start + k
            val x = idx * spacing - midOff
            val r = hash(idx)
            when (bio) {
                Biome.CITY -> {
                    val bw = spacing * 0.86f
                    val bh = (20f + r * 30f) * u
                    paint.color = bio.mid
                    c.drawRect(x, groundY - bh, x + bw, groundY, paint)
                    paint.color = Color.argb(60, 255, 255, 255)
                    c.drawRect(x, groundY - bh, x + bw, groundY - bh + 0.6f * u, paint)
                    var row = 0
                    var wy = groundY - bh + 2.5f * u
                    while (wy < groundY - 5f * u) {
                        var col = 0
                        var wx = x + 2f * u
                        while (wx < x + bw - 3f * u) {
                            val hv = hash(idx * 97 + row * 13 + col)
                            if (hv > 0.5f) {
                                paint.color = if (hv > 0.85f) Color.argb(220, 0, 229, 255) else Color.argb(200, 255, 222, 140)
                                c.drawRect(wx, wy, wx + 2f * u, wy + 2.4f * u, paint)
                            }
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
                        paint.color = Color.rgb(206, 172, 120)
                        c.drawRect(x, groundY - hh, x + hw, groundY, paint)
                        paint.color = Color.rgb(160, 74, 52)
                        path.reset()
                        path.moveTo(x - 1.5f * u, groundY - hh)
                        path.lineTo(x + hw / 2f, groundY - hh - 7f * u)
                        path.lineTo(x + hw + 1.5f * u, groundY - hh)
                        path.close()
                        c.drawPath(path, paint)
                        paint.color = Color.rgb(90, 60, 40)
                        c.drawRect(x + hw * 0.4f, groundY - 5.5f * u, x + hw * 0.6f, groundY, paint)
                        paint.color = Color.rgb(255, 214, 120)
                        c.drawRect(x + hw * 0.12f, groundY - 8f * u, x + hw * 0.3f, groundY - 6f * u, paint)
                    } else {
                        paint.color = Color.rgb(100, 70, 40)
                        c.drawRect(x + 4f * u, groundY - 9f * u, x + 5.5f * u, groundY, paint)
                        paint.color = Color.rgb(56, 124, 58)
                        c.drawCircle(x + 4.75f * u, groundY - 12f * u, 5.5f * u, paint)
                        paint.color = Color.rgb(76, 150, 70)
                        c.drawCircle(x + 3.5f * u, groundY - 13.5f * u, 3f * u, paint)
                    }
                }
                Biome.DESERT -> {
                    paint.color = bio.mid
                    rect.set(x - spacing * 0.2f, groundY - 10f * u - r * 8f * u, x + spacing * 1.2f, groundY + 10f * u)
                    c.drawOval(rect, paint)
                    if (r > 0.55f) {
                        paint.color = Color.rgb(64, 124, 70)
                        val cx = x + spacing * 0.5f
                        rect.set(cx - 1.2f * u, groundY - 11f * u, cx + 1.2f * u, groundY)
                        c.drawRoundRect(rect, u, u, paint)
                        rect.set(cx - 4f * u, groundY - 8f * u, cx - 2.6f * u, groundY - 4f * u)
                        c.drawRoundRect(rect, u, u, paint)
                        c.drawRect(cx - 4f * u, groundY - 5f * u, cx, groundY - 3.8f * u, paint)
                    }
                }
                Biome.ROAD -> {
                    paint.color = Color.rgb(80, 70, 60)
                    c.drawRect(x, groundY - 30f * u, x + 1f * u, groundY, paint)
                    c.drawRect(x - 3f * u, groundY - 28f * u, x + 4f * u, groundY - 27f * u, paint)
                    line.color = Color.rgb(30, 30, 30)
                    line.strokeWidth = 0.25f * u
                    c.drawLine(x + 4f * u, groundY - 27.5f * u, x + spacing - 3f * u, groundY - 25.5f * u, line)
                    paint.color = Color.rgb(150, 150, 155)
                    c.drawRect(x, groundY - 4f * u, x + spacing, groundY - 3f * u, paint)
                    c.drawRect(x + spacing * 0.5f, groundY - 4f * u, x + spacing * 0.5f + 0.8f * u, groundY, paint)
                    if (r > 0.7f) {
                        paint.color = Color.rgb(20, 120, 70)
                        rect.set(x + 8f * u, groundY - 22f * u, x + 20f * u, groundY - 15f * u)
                        c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
                        paint.color = Color.rgb(90, 90, 90)
                        c.drawRect(x + 13.5f * u, groundY - 15f * u, x + 14.5f * u, groundY, paint)
                    }
                }
            }
        }
    }

    private fun drawGround(c: Canvas, bio: Biome) {
        c.drawRect(-10f * u, groundY, w + 10f * u, h + 10f * u, groundPaint)
        paint.color = Color.argb(90, 255, 255, 255)
        c.drawRect(0f, groundY, w, groundY + 0.4f * u, paint)
        if (bio == Biome.CITY || bio == Biome.ROAD) {
            paint.color = Color.rgb(240, 220, 110)
            val sp = 14f * u
            var x = -(nearOff % sp)
            while (x < w) {
                c.drawRect(x, groundY + 8f * u, x + 7f * u, groundY + 9f * u, paint)
                x += sp
            }
        } else {
            paint.color = bio.groundDark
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
        val alpha = if (o.hit && o.kind != 4) 130 else 255
        val top = groundY - o.h
        rect.set(o.x, top, o.x + o.w, groundY)
        when (o.kind) {
            0 -> {
                paint.color = Color.argb(alpha, 210, 40, 30)
                c.drawRoundRect(rect, u, u, paint)
                paint.color = Color.argb(alpha, 120, 20, 15)
                c.drawRect(o.x, top + o.h * 0.25f, o.x + o.w, top + o.h * 0.33f, paint)
                c.drawRect(o.x, top + o.h * 0.67f, o.x + o.w, top + o.h * 0.75f, paint)
                paint.color = Color.argb(alpha, 255, 220, 0)
                c.drawCircle(o.x + o.w / 2f, top + o.h * 0.5f, 0.9f * u, paint)
            }
            1 -> {
                paint.color = Color.argb(alpha, 150, 104, 58)
                c.drawRect(rect, paint)
                line.color = Color.argb(alpha, 96, 62, 30)
                line.strokeWidth = 0.6f * u
                c.drawRect(rect, line)
                c.drawLine(o.x, top, o.x + o.w, groundY, line)
                c.drawLine(o.x + o.w, top, o.x, groundY, line)
            }
            2 -> {
                paint.color = Color.argb(alpha, 175, 175, 170)
                path.reset()
                path.moveTo(o.x, groundY)
                path.lineTo(o.x + o.w * 0.2f, top)
                path.lineTo(o.x + o.w * 0.8f, top)
                path.lineTo(o.x + o.w, groundY)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.argb(alpha, 240, 120, 30)
                c.drawRect(o.x + o.w * 0.2f, top + 1f * u, o.x + o.w * 0.8f, top + 2f * u, paint)
            }
            3 -> {
                paint.color = Color.argb(alpha, 28, 28, 30)
                val th = o.h / 3f
                for (i in 0 until 3) {
                    rect.set(o.x, groundY - (i + 1) * th, o.x + o.w, groundY - i * th + 0.3f * u)
                    c.drawOval(rect, paint)
                }
                paint.color = Color.argb(alpha, 80, 80, 80)
                rect.set(o.x + o.w * 0.3f, top + 0.6f * u, o.x + o.w * 0.7f, top + th - 0.6f * u)
                c.drawOval(rect, paint)
            }
            else -> {
                // ramp
                path.reset()
                path.moveTo(o.x, groundY)
                path.lineTo(o.x + o.w, top)
                path.lineTo(o.x + o.w, groundY)
                path.close()
                paint.color = Color.rgb(40, 44, 52)
                c.drawPath(path, paint)
                line.color = Color.rgb(255, 210, 0)
                line.strokeWidth = 0.6f * u
                c.drawLine(o.x, groundY, o.x + o.w, top, line)
                line.color = NEON
                line.strokeWidth = 0.4f * u
                c.drawLine(o.x + o.w, top, o.x + o.w, groundY, line)
                chevron(c, o.x + o.w * 0.62f, groundY - o.h * 0.35f, 1.2f * u, true, Color.rgb(255, 210, 0))
            }
        }
    }

    private fun drawPickup(c: Canvas, p: Pickup) {
        if (p.x > w + 25f * u) return
        val bob = sin(time * 5f + p.x) * 1f * u
        if (p.kind == P_VEHICLE) {
            val t = p.vtype ?: return
            paint.color = Color.argb(60, 0, 229, 255)
            c.drawCircle(p.x, groundY - 7f * u + bob, 12f * u, paint)
            drawVehicle(c, t, p.x, groundY + bob)
            drawText(c, t.title(), p.x, groundY - 17f * u + bob, 3.2f * u, Color.WHITE)
            return
        }
        val cy = groundY - 5f * u + bob
        val accent = when (p.kind) {
            P_AMMO -> Color.rgb(255, 200, 40)
            P_GRENADE -> Color.rgb(110, 255, 140)
            else -> Color.rgb(255, 70, 90)
        }
        paint.color = Color.argb(60, Color.red(accent), Color.green(accent), Color.blue(accent))
        c.drawCircle(p.x, cy, 6f * u, paint)
        rect.set(p.x - 3.5f * u, cy - 3.5f * u, p.x + 3.5f * u, cy + 3.5f * u)
        panel(c, rect, 1.2f * u, Color.rgb(20, 26, 34), accent)
        paint.color = accent
        when (p.kind) {
            P_AMMO -> for (i in -1..1) {
                rect.set(p.x + i * 1.6f * u - 0.5f * u, cy - 2f * u, p.x + i * 1.6f * u + 0.5f * u, cy + 2f * u)
                c.drawRoundRect(rect, 0.4f * u, 0.4f * u, paint)
            }
            P_GRENADE -> {
                c.drawCircle(p.x, cy + 0.4f * u, 1.7f * u, paint)
                c.drawRect(p.x - 0.6f * u, cy - 2.4f * u, p.x + 0.6f * u, cy - 1f * u, paint)
            }
            else -> {
                c.drawRect(p.x - 0.7f * u, cy - 2.2f * u, p.x + 0.7f * u, cy + 2.2f * u, paint)
                c.drawRect(p.x - 2.2f * u, cy - 0.7f * u, p.x + 2.2f * u, cy + 0.7f * u, paint)
            }
        }
    }

    private fun drawStar(c: Canvas, s: Star) {
        val r = 2f * u
        path.reset()
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5
            val rr = if (i % 2 == 0) r else r * 0.45f
            val px = s.x + (cos(a) * rr).toFloat()
            val py0 = s.y + (sin(a) * rr).toFloat()
            if (i == 0) path.moveTo(px, py0) else path.lineTo(px, py0)
        }
        path.close()
        paint.color = Color.argb(70, 255, 220, 0)
        c.drawCircle(s.x, s.y, 3.2f * u, paint)
        paint.color = Color.rgb(255, 214, 0)
        c.drawPath(path, paint)
    }

    private fun drawVehicle(c: Canvas, t: VType, x: Float, y: Float) {
        when (t) {
            VType.BIKE -> {
                line.color = Color.rgb(20, 20, 20)
                line.strokeWidth = 0.7f * u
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
                paint.color = Color.rgb(18, 18, 18)
                c.drawCircle(x - 5f * u, y - 3.2f * u, 3.2f * u, paint)
                c.drawCircle(x + 5f * u, y - 3.2f * u, 3.2f * u, paint)
                paint.color = Color.rgb(150, 150, 150)
                c.drawCircle(x - 5f * u, y - 3.2f * u, 1.2f * u, paint)
                c.drawCircle(x + 5f * u, y - 3.2f * u, 1.2f * u, paint)
                paint.color = t.color
                path.reset()
                path.moveTo(x - 6f * u, y - 5f * u)
                path.lineTo(x - 3f * u, y - 8.5f * u)
                path.lineTo(x + 3f * u, y - 8.5f * u)
                path.lineTo(x + 5.5f * u, y - 5f * u)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.rgb(30, 30, 34)
                rect.set(x - 4.5f * u, y - 9.2f * u, x + 0.5f * u, y - 7.8f * u)
                c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
                line.color = Color.rgb(60, 60, 60)
                line.strokeWidth = 0.7f * u
                c.drawLine(x + 3.5f * u, y - 7.5f * u, x + 5.5f * u, y - 10.5f * u, line)
                paint.color = NEON
                c.drawRect(x + 5f * u, y - 7f * u, x + 6f * u, y - 6f * u, paint)
            }
            VType.CAR -> {
                paint.color = t.color
                rect.set(x - 10f * u, y - 10f * u, x + 10f * u, y - 3f * u)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(44, 60, 36)
                c.drawRect(x - 7f * u, y - 14f * u, x + 3f * u, y - 10f * u, paint)
                paint.color = Color.rgb(150, 210, 235)
                c.drawRect(x + 3f * u, y - 14f * u, x + 4.5f * u, y - 10f * u, paint)
                paint.color = Color.rgb(18, 18, 18)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 3.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 3.2f * u, paint)
                paint.color = Color.rgb(140, 140, 140)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 1.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(255, 240, 150)
                c.drawRect(x + 9f * u, y - 9f * u, x + 10.2f * u, y - 7.5f * u, paint)
                paint.color = Color.rgb(30, 30, 30)
                c.drawRect(x - 10.5f * u, y - 6f * u, x + 10.5f * u, y - 5f * u, paint)
            }
        }
    }

    /**
     * Modern commando. mode: 0 stand, 1 run, 2 crouch, 3 sitting (riding)
     * returns nothing; stores muzzle position when player = true
     */
    private fun drawCommando(
        c: Canvas, x: Float, feet: Float, s: Float, dir: Float, enemy: Boolean, boss: Boolean,
        phase: Float, mode: Int, aimToX: Float?, aimToY: Float?, gunLen: Float, flashWhite: Boolean
    ) {
        val k = u * s
        val suit = when {
            flashWhite -> Color.WHITE
            boss -> Color.rgb(46, 46, 52)
            enemy -> Color.rgb(150, 126, 90)
            else -> Color.rgb(32, 36, 42)
        }
        val suitDark = when {
            boss -> Color.rgb(30, 30, 34)
            enemy -> Color.rgb(112, 92, 62)
            else -> Color.rgb(22, 25, 30)
        }
        val vest = when {
            boss -> Color.rgb(70, 70, 74)
            enemy -> Color.rgb(104, 84, 56)
            else -> Color.rgb(60, 68, 56)
        }
        val accent = if (enemy) Color.rgb(255, 60, 60) else NEON
        val helmetC = when {
            boss -> Color.rgb(24, 24, 26)
            enemy -> Color.rgb(120, 100, 70)
            else -> Color.rgb(40, 44, 48)
        }

        val running = mode == 1
        val bob = if (running) abs(sin(phase)) * 0.7f * k else 0f
        val lean = if (running) 0.22f else if (mode == 2) 0.1f else 0.04f
        val drop = if (mode == 2) 4.8f * k else 0f
        val hipX = x
        val hipY = if (mode == 3) feet - 0.5f * k else feet - 6.9f * k + drop - bob
        val L = 3.5f * k

        // legs
        line.strokeWidth = 1.7f * k
        fun leg(p: Float, back: Boolean) {
            line.color = if (back) suitDark else suit
            var kx: Float
            var ky: Float
            var fx: Float
            var fy: Float
            when (mode) {
                1 -> {
                    val a1 = sin(p) * 0.65f
                    val bend = 0.25f + max(0f, sin(p + 1.7f)) * 1.1f
                    val a2 = a1 - bend
                    kx = hipX + dir * sin(a1) * L
                    ky = hipY + cos(a1) * L
                    fx = kx + dir * sin(a2) * L
                    fy = ky + cos(a2) * L
                }
                2 -> {
                    if (back) {
                        kx = hipX - dir * 0.8f * k; ky = feet - 0.2f * k
                        fx = hipX - dir * 3.8f * k; fy = feet
                    } else {
                        kx = hipX + dir * 3.2f * k; ky = hipY - 0.4f * k
                        fx = hipX + dir * 3.4f * k; fy = feet
                    }
                }
                3 -> {
                    kx = hipX + dir * 3.2f * k; ky = hipY - 0.6f * k
                    fx = hipX + dir * (if (back) 2.6f else 3.6f) * k; fy = hipY + 3.2f * k
                }
                else -> {
                    val off = if (back) -0.9f else 0.9f
                    kx = hipX + dir * off * 0.5f * k; ky = hipY + L
                    fx = hipX + dir * off * k; fy = feet
                }
            }
            c.drawLine(hipX, hipY, kx, ky, line)
            c.drawLine(kx, ky, fx, fy, line)
            paint.color = vest
            c.drawCircle(kx, ky, 0.75f * k, paint)
            paint.color = Color.rgb(16, 16, 18)
            rect.set(fx - 0.9f * k + dir * 0.4f * k, fy - 0.8f * k, fx + 0.9f * k + dir * 0.6f * k, fy + 0.2f * k)
            c.drawRoundRect(rect, 0.4f * k, 0.4f * k, paint)
        }
        leg(phase + PI.toFloat(), true)

        // torso
        val shX = hipX + dir * sin(lean) * 6f * k
        val shY = hipY - cos(lean) * 6f * k
        // backpack
        line.color = suitDark
        line.strokeWidth = 2.6f * k
        c.drawLine(hipX - dir * 2.2f * k, hipY - 1.6f * k, shX - dir * 2.4f * k, shY + 0.8f * k, line)
        line.color = suit
        line.strokeWidth = 4.4f * k
        c.drawLine(hipX, hipY, shX, shY, line)
        line.color = vest
        line.strokeWidth = 4.8f * k
        val vx0 = hipX + (shX - hipX) * 0.25f
        val vy0 = hipY + (shY - hipY) * 0.25f
        val vx1 = hipX + (shX - hipX) * 0.85f
        val vy1 = hipY + (shY - hipY) * 0.85f
        c.drawLine(vx0, vy0, vx1, vy1, line)
        // pouches
        paint.color = suitDark
        for (i in 0 until 3) {
            val t = 0.3f + i * 0.17f
            val px = hipX + (shX - hipX) * t + dir * 1.9f * k
            val pY = hipY + (shY - hipY) * t
            rect.set(px - 0.7f * k, pY - 0.6f * k, px + 0.7f * k, pY + 0.6f * k)
            c.drawRoundRect(rect, 0.25f * k, 0.25f * k, paint)
        }
        // belt
        paint.color = Color.rgb(14, 14, 16)
        c.drawCircle(hipX, hipY, 1.3f * k, paint)
        // patch
        paint.color = accent
        c.drawCircle(shX - dir * 0.4f * k, shY + 1.4f * k, 0.45f * k, paint)

        leg(phase, false)

        // head
        val hx = shX + dir * 0.6f * k
        val hy = shY - 2.4f * k
        paint.color = if (enemy) Color.rgb(196, 170, 130) else Color.rgb(24, 24, 28)
        c.drawCircle(hx, hy, 1.85f * k, paint)
        // goggles
        paint.color = accent
        rect.set(hx + (if (dir > 0) 0.2f else -2.1f) * k, hy - 0.8f * k, hx + (if (dir > 0) 2.1f else -0.2f) * k, hy + 0.1f * k)
        c.drawRoundRect(rect, 0.4f * k, 0.4f * k, paint)
        // helmet
        paint.color = helmetC
        rect.set(hx - 2.35f * k, hy - 2.6f * k, hx + 2.35f * k, hy + 1.4f * k)
        c.drawArc(rect, 180f, 180f, true, paint)
        c.drawRect(hx - 2.4f * k, hy - 0.8f * k, hx + 2.4f * k, hy - 0.4f * k, paint)
        if (!enemy || boss) {
            // NVG mount + antenna
            paint.color = Color.rgb(18, 18, 20)
            rect.set(hx + dir * 1.2f * k - 0.7f * k, hy - 2.9f * k, hx + dir * 1.2f * k + 0.7f * k, hy - 1.6f * k)
            c.drawRoundRect(rect, 0.3f * k, 0.3f * k, paint)
            line.color = Color.rgb(18, 18, 20)
            line.strokeWidth = 0.25f * k
            c.drawLine(hx - dir * 1.8f * k, hy - 1.4f * k, hx - dir * 3f * k, hy - 5f * k, line)
        }

        // weapon
        val gx = shX + dir * 0.9f * k
        val gy = shY + 2.4f * k
        var ddx = dir
        var ddy = if (running) 0.22f else 0f
        if (aimToX != null && aimToY != null) {
            val ax = aimToX - gx
            val ay = aimToY - gy
            val len = max(1f, sqrt(ax * ax + ay * ay))
            ddx = ax / len
            ddy = ay / len
        } else {
            val len = sqrt(ddx * ddx + ddy * ddy)
            ddx /= len; ddy /= len
        }
        val sx0 = gx - ddx * 2.6f * k
        val sy0 = gy - ddy * 2.6f * k
        val ex = gx + ddx * gunLen * k
        val ey = gy + ddy * gunLen * k
        line.color = Color.rgb(20, 20, 22)
        line.strokeWidth = 1.7f * k
        c.drawLine(sx0, sy0, gx + ddx * 3.2f * k, gy + ddy * 3.2f * k, line)
        line.strokeWidth = 0.75f * k
        c.drawLine(gx, gy, ex, ey, line)
        // magazine
        line.strokeWidth = 0.9f * k
        c.drawLine(gx + ddx * 1f * k, gy + ddy * 1f * k, gx + ddx * 1.4f * k - ddy * 0f + 0f, gy + ddy * 1.4f * k + 2f * k, line)
        // scope
        line.strokeWidth = 0.7f * k
        c.drawLine(gx + ddx * 0.6f * k + ddy * 1.2f * k, gy + ddy * 0.6f * k - ddx * dir * 1.2f * k * dir,
            gx + ddx * 3f * k + ddy * 1.2f * k, gy + ddy * 3f * k - 1.2f * k, line)
        // arms
        line.color = suit
        line.strokeWidth = 1.3f * k
        c.drawLine(shX, shY + 0.4f * k, gx + ddx * 0.6f * k, gy + ddy * 0.6f * k + 0.4f * k, line)
        c.drawLine(shX + dir * 0.4f * k, shY + 0.6f * k, gx + ddx * 3.6f * k, gy + ddy * 3.6f * k, line)
        paint.color = Color.rgb(14, 14, 16)
        c.drawCircle(gx + ddx * 3.6f * k, gy + ddy * 3.6f * k, 0.65f * k, paint)
        if (!enemy) {
            muzzleX = ex
            muzzleY = ey
            if (aimToX != null && aimToY != null) {
                line.color = Color.argb(90, 255, 40, 40)
                line.strokeWidth = 0.18f * k
                c.drawLine(ex, ey, aimToX, aimToY, line)
            }
        }
    }

    private fun drawPlayer(c: Canvas) {
        if (invuln > 0f && state == State.PLAY && ((time * 12f).toInt() % 2 == 0)) {
            return
        }
        val v = vehicle
        if (v != null) drawVehicle(c, v, playerX, py)
        val crouch = crouching()
        val aiming = aimT > 0f || (inCover && exposedT > 0f)
        val active = state == State.PLAY || state == State.MENU || state == State.SETTINGS || state == State.ARMORY
        val mode = when {
            v != null -> 3
            crouch -> 2
            onGround && active && !inCover -> 1
            else -> 0
        }
        val feet = if (v != null && crouch) riderFeet() + 2f * u else riderFeet()
        drawCommando(
            c, playerX, feet, 1f, 1f, false, false, time * 13f, mode,
            if (aiming) aimX else null, if (aiming) aimY else null, weapon.length, false
        )
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        if (e.x > w + 20f * u) return
        val s = if (e.boss) 1.25f else 1f
        c.save()
        if (e.dead) c.rotate(min(e.deadT * 300f, 90f), e.x, groundY)
        val mode = if (e.hidden) 2 else 0
        drawCommando(c, e.x, groundY, s, -1f, true, e.boss, 0f, mode, null, null, 8.5f, e.flash > 0f && !e.dead)
        c.restore()
        if (e.boss) drawBerm(c, e.x - 9f * u, 7f * u, 2)
        if (e.dead) return
        if (e.flash > 0f) {
            paint.color = Color.rgb(255, 210, 60)
            c.drawCircle(e.x - 10f * u * s, groundY - 11.5f * u * s, 1.4f * u, paint)
        }
        if (!e.hidden && e.fireT < 0.4f && e.x < w - 2f * u && e.x > playerX + 10f * u) {
            val col = if (e.nextLow) Color.rgb(255, 70, 60) else Color.rgb(255, 220, 80)
            drawText(c, if (e.nextLow) "▼" else "!", e.x, groundY - 21f * u * s, 4.5f * u, col)
        }
        if (e.boss) {
            drawText(c, tr("فرمانده", "Commander"), e.x, groundY - 25f * u, 2.8f * u, Color.rgb(255, 120, 110))
        }
    }

    private fun drawBerm(c: Canvas, bx0: Float, width: Float, rows: Int) {
        if (bx0 > w + 20f * u) return
        val bagW = 5f * u
        val bagH = 3.2f * u
        line.color = Color.rgb(110, 92, 56)
        line.strokeWidth = 0.3f * u
        for (row in 0 until rows) {
            val y = groundY - (row + 1) * 3f * u
            var bx = bx0 + row * 1f * u + (if (row % 2 == 1) 2.5f * u else 0f)
            val end = bx0 + width - row * 1f * u
            while (bx + bagW <= end + 0.1f) {
                rect.set(bx, y, bx + bagW, y + bagH)
                paint.color = Color.rgb(184, 164, 112)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, line)
                bx += bagW
            }
        }
    }

    // ---------------------------------------------------------------- HUD & screens

    private fun drawHud(c: Canvas, bio: Biome) {
        // top-left: health + stage
        rect.set(2.5f * u, 2.5f * u, 2.5f * u + 6f * u * maxHearts + 4f * u, 11f * u)
        panel(c, rect, 2f * u, PANEL, Color.argb(90, 0, 229, 255))
        for (i in 0 until maxHearts) {
            heart(c, 6.5f * u + i * 6f * u, 6.6f * u, 1.7f * u, if (i < hearts) Color.rgb(255, 60, 80) else Color.argb(90, 255, 255, 255))
        }
        drawText(c, tr("مرحله ", "Stage ") + stage() + " • " + bio.title(), 3f * u, 15.5f * u, 3f * u, Color.WHITE, Paint.Align.LEFT)

        // top-center: score
        rect.set(w / 2f - 22f * u, 2.5f * u, w / 2f + 22f * u, 14f * u)
        panel(c, rect, 3f * u, PANEL, Color.argb(90, 0, 229, 255))
        drawText(c, score().toString(), w / 2f, 8.6f * u, 5.2f * u, Color.WHITE)
        drawText(c, (dist - distStart).toInt().toString() + tr(" متر  •  ", " m  •  ") + kills + tr(" هدف", " kills"), w / 2f, 12.4f * u, 2.6f * u, Color.argb(200, 200, 230, 255))

        // vehicle bar
        val v = vehicle
        if (v != null) {
            val bw = 30f * u
            val x0 = w / 2f - bw / 2f
            rect.set(x0, 16f * u, x0 + bw, 17.6f * u)
            panel(c, rect, 0.8f * u, Color.argb(140, 0, 0, 0), 0)
            rect.set(x0, 16f * u, x0 + bw * (vehicleT / v.duration).coerceIn(0f, 1f), 17.6f * u)
            panel(c, rect, 0.8f * u, v.color, 0)
            drawText(c, v.title(), w / 2f, 21f * u, 2.8f * u, Color.WHITE)
        }

        // pause
        paint.color = PANEL
        c.drawCircle(pauseCx(), pauseCy(), 4.5f * u, paint)
        paint.color = Color.WHITE
        c.drawRect(pauseCx() - 1.6f * u, pauseCy() - 1.8f * u, pauseCx() - 0.5f * u, pauseCy() + 1.8f * u, paint)
        c.drawRect(pauseCx() + 0.5f * u, pauseCy() - 1.8f * u, pauseCx() + 1.6f * u, pauseCy() + 1.8f * u, paint)
        drawText(c, tr("رکورد ", "Best ") + best, pauseCx() - 6f * u, pauseCy() + 1.2f * u, 2.8f * u, Color.argb(200, 255, 255, 255), Paint.Align.RIGHT)

        // weapon panel
        weaponPanel(rect)
        panel(c, rect, 2.5f * u, PANEL, weapon.color)
        val i = weapon.ordinal
        drawText(c, weapon.title(), rect.right - 2.5f * u, rect.top + 4.8f * u, 3f * u, weapon.color, Paint.Align.RIGHT)
        val res = if (reserve[i] < 0) "∞" else reserve[i].toString()
        val ammoText = if (reloadT > 0f) tr("خشاب‌گذاری...", "Reloading...") else mags[i].toString() + " / " + res
        drawText(c, ammoText, rect.right - 2.5f * u, rect.bottom - 2.2f * u, 3.6f * u, Color.WHITE, Paint.Align.RIGHT)
        drawText(c, "⇄", rect.left + 4f * u, rect.centerY() + 1.6f * u, 4.5f * u, Color.argb(200, 255, 255, 255))
        if (reloadT > 0f) {
            val p = 1f - reloadT / weapon.reload
            val pr = RectF(rect.left + 8f * u, rect.bottom - 1.2f * u, rect.left + 8f * u + (rect.width() - 10f * u) * p, rect.bottom - 0.6f * u)
            paint.color = weapon.color
            c.drawRect(pr, paint)
        }

        // grenade
        paint.color = PANEL
        c.drawCircle(grenadeCx(), grenadeCy(), btnR(), paint)
        line.color = Color.rgb(110, 255, 140)
        line.strokeWidth = 0.3f * u
        c.drawCircle(grenadeCx(), grenadeCy(), btnR(), line)
        paint.color = Color.rgb(110, 255, 140)
        c.drawCircle(grenadeCx(), grenadeCy() + 0.5f * u, 2.2f * u, paint)
        c.drawRect(grenadeCx() - 0.8f * u, grenadeCy() - 2.8f * u, grenadeCx() + 0.8f * u, grenadeCy() - 1.4f * u, paint)
        drawText(c, "×$grenades", grenadeCx(), grenadeCy() + 5.6f * u, 2.6f * u, Color.WHITE)

        // jump & crouch
        if (!inCover) {
            paint.color = PANEL
            c.drawCircle(jumpCx(), jumpCy(), btnR(), paint)
            line.color = Color.argb(160, 0, 229, 255)
            line.strokeWidth = 0.3f * u
            c.drawCircle(jumpCx(), jumpCy(), btnR(), line)
            chevron(c, jumpCx(), jumpCy() - 0.5f * u, 2.2f * u, true, Color.WHITE)
            drawText(c, tr("پرش", "Jump"), jumpCx(), jumpCy() + 4.2f * u, 2.3f * u, Color.argb(200, 255, 255, 255))
        }
        paint.color = if (crouchPointer != -1) Color.argb(200, 0, 229, 255) else PANEL
        c.drawCircle(crouchCx(), crouchCy(), btnR(), paint)
        line.color = Color.argb(160, 0, 229, 255)
        line.strokeWidth = 0.3f * u
        c.drawCircle(crouchCx(), crouchCy(), btnR(), line)
        chevron(c, crouchCx(), crouchCy() - 0.8f * u, 2.2f * u, false, Color.WHITE)
        drawText(c, tr("خیز", "Crouch"), crouchCx(), crouchCy() + 4.2f * u, 2.3f * u, Color.argb(200, 255, 255, 255))

        // toast
        if (messageT > 0f) {
            val a = min(1f, messageT)
            text.textSize = 4.2f * u
            val tw = text.measureText(message) + 8f * u
            rect.set(w / 2f - tw / 2f, h * 0.27f, w / 2f + tw / 2f, h * 0.27f + 8f * u)
            panel(c, rect, 4f * u, Color.argb((170 * a).toInt(), 10, 16, 26), Color.argb((200 * a).toInt(), 0, 229, 255))
            drawText(c, message, w / 2f, rect.centerY() + 1.5f * u, 4.2f * u, Color.argb((255 * a).toInt(), 255, 255, 255))
        }
    }

    private fun dim(c: Canvas, a: Int) {
        paint.color = Color.argb(a, 4, 8, 14)
        c.drawRect(0f, 0f, w, h, paint)
    }

    private fun drawMenu(c: Canvas) {
        dim(c, 140)
        drawText(c, tr("عملیات ویژه", "SPECIAL OPS"), w / 2f, h * 0.15f, 3.6f * u, NEON)
        drawText(c, tr("تک‌تیرانداز دونده", "SNIPER RUN"), w / 2f, h * 0.29f, 11f * u, Color.WHITE)
        val bw = 46f * u
        val bh = 10f * u
        rect.set(w / 2f - bw / 2f, h * 0.38f, w / 2f + bw / 2f, h * 0.38f + bh)
        button(c, 1, rect, tr("شروع عملیات", "START MISSION"), NEON, true)
        rect.set(w / 2f - bw / 2f, h * 0.38f + bh + 3f * u, w / 2f + bw / 2f, h * 0.38f + 2 * bh + 3f * u)
        button(c, 2, rect, tr("اسلحه‌ها", "Armory"))
        rect.set(w / 2f - bw / 2f, h * 0.38f + 2 * bh + 6f * u, w / 2f + bw / 2f, h * 0.38f + 3 * bh + 6f * u)
        button(c, 3, rect, tr("تنظیمات", "Settings"))
        drawText(c, tr("رکورد: ", "Best: ") + best + "   •   " + tr("اسلحه: ", "Weapon: ") + selectedWeapon.title(), w / 2f, h * 0.95f, 3f * u, Color.argb(210, 255, 255, 255))
    }

    private fun drawSettings(c: Canvas) {
        dim(c, 190)
        drawText(c, tr("تنظیمات", "Settings"), w / 2f, h * 0.13f, 7f * u, Color.WHITE)
        val diffName = when (difficulty) {
            0 -> tr("آسان", "Easy")
            1 -> tr("معمولی", "Normal")
            else -> tr("سخت", "Hard")
        }
        val stageName = (startStage + 1).toString() + " • " + Biome.values()[startStage].title()
        val rows = listOf(
            20 to (tr("سختی", "Difficulty") + ":  " + diffName),
            21 to (tr("مرحله شروع", "Start stage") + ":  " + stageName),
            22 to (tr("زبان", "Language") + ":  " + if (lang == 0) "فارسی" else "English"),
            23 to (tr("لرزش", "Vibration") + ":  " + if (vibrateOn) tr("روشن", "On") else tr("خاموش", "Off")),
            24 to (tr("کمک نشانه‌گیری", "Aim assist") + ":  " + if (aimAssist) tr("روشن", "On") else tr("خاموش", "Off"))
        )
        val bw = 70f * u
        var y = h * 0.2f
        for ((id, label) in rows) {
            rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + 9f * u)
            button(c, id, rect, label)
            y += 11.5f * u
        }
        rect.set(w / 2f - 18f * u, y + 1f * u, w / 2f + 18f * u, y + 10f * u)
        button(c, 4, rect, tr("ذخیره و بازگشت", "Save & back"), NEON, true)
        drawText(c, tr("روی هر گزینه بزن تا عوض بشه", "Tap an option to change it"), w / 2f, h * 0.97f, 2.6f * u, Color.argb(170, 255, 255, 255))
    }

    private fun drawArmory(c: Canvas) {
        dim(c, 190)
        drawText(c, tr("اسلحه‌ها", "Armory"), w / 2f, h * 0.13f, 7f * u, Color.WHITE)
        val all = Weapon.values()
        val gap = 3f * u
        val cw = min(38f * u, (w * 0.9f - gap * 3) / 4f)
        val total = cw * 4 + gap * 3
        var x = w / 2f - total / 2f
        val top = h * 0.2f
        val ch = 52f * u
        for (wp in all) {
            val r = RectF(x, top, x + cw, top + ch)
            val unlocked = isUnlocked(wp)
            val sel = wp == selectedWeapon
            buttons.add(UiBtn(10 + wp.ordinal, RectF(r)))
            panel(c, r, 3f * u, if (sel) Color.argb(200, 10, 40, 50) else PANEL, if (sel) wp.color else Color.argb(80, 255, 255, 255))
            drawGunIcon(c, r.centerX(), top + 13f * u, cw * 0.75f, wp, if (unlocked) wp.color else Color.GRAY)
            drawText(c, wp.title(), r.centerX(), top + 26f * u, 3.4f * u, if (unlocked) Color.WHITE else Color.GRAY)
            drawText(c, tr("یک‌ضرب", "One-shot kill"), r.centerX(), top + 31.5f * u, 2.4f * u, Color.rgb(255, 120, 110))
            drawText(c, tr("خشاب ", "Mag ") + wp.mag + (if (wp.auto) tr(" • رگبار", " • Auto") else ""), r.centerX(), top + 36f * u, 2.4f * u, Color.argb(220, 220, 230, 255))
            val rate = (1f / wp.cooldown).coerceAtMost(20f) / 20f
            rect.set(r.left + 3f * u, top + 39.5f * u, r.right - 3f * u, top + 40.7f * u)
            panel(c, rect, 0.6f * u, Color.argb(120, 255, 255, 255), 0)
            rect.set(r.left + 3f * u, top + 39.5f * u, r.left + 3f * u + (r.width() - 6f * u) * max(0.08f, rate), top + 40.7f * u)
            panel(c, rect, 0.6f * u, wp.color, 0)
            val status = when {
                !unlocked -> tr("قفل • امتیاز ", "Locked • score ") + wp.unlock
                sel -> tr("انتخاب شده", "Selected")
                else -> tr("انتخاب", "Select")
            }
            drawText(c, status, r.centerX(), top + 47f * u, 2.7f * u, if (sel) wp.color else Color.argb(220, 255, 255, 255))
            x += cw + gap
        }
        rect.set(w / 2f - 18f * u, top + ch + 4f * u, w / 2f + 18f * u, top + ch + 13f * u)
        button(c, 4, rect, tr("بازگشت", "Back"), NEON, true)
    }

    private fun drawGunIcon(c: Canvas, cx: Float, cy: Float, len: Float, wp: Weapon, color: Int) {
        paint.color = color
        val l = cx - len / 2f
        when (wp) {
            Weapon.SNIPER -> {
                c.drawRect(l, cy - 0.6f * u, l + len, cy + 0.6f * u, paint)
                c.drawRect(l, cy - 1.2f * u, l + len * 0.35f, cy + 2.5f * u, paint)
                c.drawRect(l + len * 0.35f, cy - 2.6f * u, l + len * 0.6f, cy - 1.4f * u, paint)
                c.drawRect(l + len * 0.4f, cy + 0.6f * u, l + len * 0.46f, cy + 3f * u, paint)
            }
            Weapon.ASSAULT -> {
                c.drawRect(l, cy - 1f * u, l + len * 0.8f, cy + 1f * u, paint)
                c.drawRect(l + len * 0.8f, cy - 0.4f * u, l + len, cy + 0.4f * u, paint)
                c.drawRect(l, cy - 1f * u, l + len * 0.18f, cy + 2.4f * u, paint)
                path.reset()
                path.moveTo(l + len * 0.45f, cy + 1f * u)
                path.lineTo(l + len * 0.56f, cy + 1f * u)
                path.lineTo(l + len * 0.6f, cy + 4f * u)
                path.lineTo(l + len * 0.5f, cy + 4f * u)
                path.close()
                c.drawPath(path, paint)
            }
            Weapon.SHOTGUN -> {
                c.drawRect(l, cy - 0.9f * u, l + len, cy + 0.3f * u, paint)
                c.drawRect(l + len * 0.3f, cy + 0.3f * u, l + len * 0.85f, cy + 1.1f * u, paint)
                c.drawRect(l, cy - 0.9f * u, l + len * 0.25f, cy + 2.6f * u, paint)
                c.drawRect(l + len * 0.5f, cy + 1.1f * u, l + len * 0.65f, cy + 2f * u, paint)
            }
            Weapon.MACHINE -> {
                c.drawRect(l, cy - 1.4f * u, l + len * 0.7f, cy + 1.2f * u, paint)
                c.drawRect(l + len * 0.7f, cy - 0.5f * u, l + len, cy + 0.5f * u, paint)
                c.drawCircle(l + len * 0.4f, cy + 2.8f * u, 1.8f * u, paint)
                c.drawRect(l, cy - 1.4f * u, l + len * 0.15f, cy + 2.8f * u, paint)
                line.color = color
                line.strokeWidth = 0.4f * u
                c.drawLine(l + len * 0.85f, cy + 0.5f * u, l + len * 0.8f, cy + 3f * u, line)
                c.drawLine(l + len * 0.85f, cy + 0.5f * u, l + len * 0.92f, cy + 3f * u, line)
            }
        }
    }

    private fun drawPause(c: Canvas) {
        dim(c, 170)
        drawText(c, tr("توقف", "Paused"), w / 2f, h * 0.25f, 8f * u, Color.WHITE)
        val bw = 44f * u
        val bh = 10f * u
        var y = h * 0.34f
        rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + bh)
        button(c, 30, rect, tr("ادامه", "Resume"), NEON, true)
        y += bh + 3f * u
        rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + bh)
        button(c, 31, rect, tr("تنظیمات", "Settings"))
        y += bh + 3f * u
        rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + bh)
        button(c, 32, rect, tr("منوی اصلی", "Main menu"))
    }

    private fun drawOver(c: Canvas) {
        dim(c, 180)
        drawText(c, tr("ماموریت ناموفق", "MISSION FAILED"), w / 2f, h * 0.24f, 9f * u, Color.rgb(255, 80, 80))
        drawText(c, tr("امتیاز: ", "Score: ") + score(), w / 2f, h * 0.38f, 6f * u, Color.WHITE)
        drawText(
            c, (dist - distStart).toInt().toString() + tr(" متر  •  ", " m  •  ") + kills + tr(" هدف  •  مرحله ", " kills  •  stage ") + stage(),
            w / 2f, h * 0.46f, 3.4f * u, Color.argb(220, 200, 230, 255)
        )
        drawText(c, tr("رکورد: ", "Best: ") + best, w / 2f, h * 0.53f, 3.4f * u, NEON)
        if (stateT > 0.8f) {
            val bw = 40f * u
            val bh = 10f * u
            rect.set(w / 2f - bw - 2f * u, h * 0.62f, w / 2f - 2f * u, h * 0.62f + bh)
            button(c, 40, rect, tr("دوباره", "Retry"), NEON, true)
            rect.set(w / 2f + 2f * u, h * 0.62f, w / 2f + bw + 2f * u, h * 0.62f + bh)
            button(c, 41, rect, tr("منو", "Menu"))
        }
    }
}
