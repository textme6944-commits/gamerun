package com.streetcommando.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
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
 * Street Commando - کماندوی خیابان
 */
class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private enum class State { MENU, SETTINGS, ARMORY, PLAY, PAUSE, OVER, LAYOUT, SCORES, ABOUT }

    private enum class Biome(
        val fa: String, val en: String, val skyTop: Int, val skyBottom: Int,
        val ground: Int, val groundDark: Int, val far: Int, val mid: Int
    ) {
        CITY("شهر", "City", Color.rgb(28, 58, 104), Color.rgb(150, 186, 220), Color.rgb(64, 66, 72), Color.rgb(26, 28, 32), Color.rgb(96, 120, 150), Color.rgb(62, 72, 90)),
        VILLAGE("روستا", "Village", Color.rgb(58, 128, 204), Color.rgb(200, 230, 248), Color.rgb(98, 146, 64), Color.rgb(54, 88, 36), Color.rgb(130, 160, 170), Color.rgb(160, 125, 90)),
        DESERT("بیابان", "Desert", Color.rgb(214, 120, 70), Color.rgb(252, 216, 152), Color.rgb(218, 176, 112), Color.rgb(166, 124, 72), Color.rgb(222, 164, 120), Color.rgb(204, 154, 96)),
        ROAD("جاده", "Highway", Color.rgb(44, 62, 108), Color.rgb(228, 176, 150), Color.rgb(58, 58, 62), Color.rgb(22, 22, 26), Color.rgb(110, 116, 140), Color.rgb(108, 118, 108))
    }

    private enum class VType(val fa: String, val en: String, val speedMul: Float, val duration: Float, val color: Int, val seat: Float) {
        BIKE("دوچرخه", "Bicycle", 1.3f, 9f, Color.rgb(0, 170, 255), 5f),
        MOTOR("موتور", "Motorbike", 1.6f, 11f, Color.rgb(235, 40, 60), 6f),
        CAR("جیپ", "Jeep", 1.9f, 11f, Color.rgb(64, 84, 52), 8f)
    }

    private enum class Weapon(
        val fa: String, val en: String, val mag: Int, val reload: Float, val cooldown: Float,
        val damage: Int, val pellets: Int, val unlock: Int, val startReserve: Int, val color: Int, val length: Float
    ) {
        SNIPER("تک‌تیرانداز", "Sniper", 5, 1.2f, 0.38f, 4, 1, 0, -1, Color.rgb(0, 220, 255), 10.5f),
        ASSAULT("تفنگ تهاجمی", "Assault rifle", 30, 1.4f, 0.11f, 1, 1, 1500, 120, Color.rgb(110, 255, 140), 8.5f),
        SHOTGUN("شاتگان", "Shotgun", 6, 1.3f, 0.55f, 3, 3, 3000, 30, Color.rgb(255, 170, 40), 7.5f),
        MACHINE("مسلسل", "Machine gun", 80, 2.2f, 0.06f, 2, 1, 6000, 200, Color.rgb(255, 80, 130), 9.5f)
    }

    private class Obstacle(var x: Float, val w: Float, val h: Float, val kind: Int) {
        var hit = false
    }

    private class Enemy(var x: Float, val boss: Boolean, var fireT: Float, val bermGuard: Boolean, var hp: Int) {
        val maxHp = hp
        var dead = false
        var deadT = 0f
        var flash = 0f
        var cycleT = 0f
        var hidden = false
        var nextLow = false
        var lowPose = 0f
        var captor = false
    }

    private class Shot(var x: Float, var y: Float, val vx: Float, val vy: Float, val enemy: Boolean, val low: Boolean, val damage: Int) {
        var alive = true
    }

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

    private class Platform(var x: Float, val w: Float, val top: Float) {
        var mined = false
    }

    private class Mine(var x: Float, var y: Float, var plat: Platform?) {
        var vy = 0f
        var alive = true
        var rot = 0f
    }

    private class Berm(var x: Float) {
        var cleared = false
    }

    private class UiBtn(val id: Int, val r: RectF)

    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val color: Int, val size: Float, val grav: Float) {
        var t = 0f
    }

    private class FloatText(var x: Float, var y: Float, val text: String, val color: Int) {
        var t = 0f
    }

    private class Coin(var x: Float, val y: Float) {
        var taken = false
    }

    private class ScoreEntry(val name: String, val score: Int, val stage: Int, val date: String)

    companion object {
        private const val P_VEHICLE = 0
        private const val P_AMMO = 1
        private const val P_GRENADE = 2
        private const val P_HEALTH = 3
        private const val STAGE_LEN = 450f
        private const val NO_GIRL = Int.MIN_VALUE
        private val NEON = Color.rgb(0, 229, 255)
        private val PANEL = Color.argb(175, 10, 16, 26)
        private val SPEEDS = floatArrayOf(0.6f, 0.85f, 1.05f, 1.3f)
        private const val C_GRENADE = 0
        private const val C_JUMP = 1
        private const val C_CROUCH = 2
        private const val C_PICK = 3
        private val DEFAULT_POS = floatArrayOf(10f, -42f, 10f, -24f, 25f, -10f, -10f, -28f)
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
    private val shadePaint = Paint()
    private val vignettePaint = Paint()
    private val hazePaint = Paint()
    private var shaderBiome: Biome? = null
    private var shaderH = 0f
    private val rect = RectF()
    private val rect2 = RectF()
    private val path = Path()
    private val buttons = ArrayList<UiBtn>()

    private var w = 1f
    private var h = 1f
    private var u = 1f
    private var groundY = 1f
    private var playerX = 1f

    // settings
    private var difficulty = 1
    private var speedLevel = 1
    private var startStage = 0
    private var lang = 0
    private var vibrateOn = true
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
    private var muzzleFlashT = 0f
    private var grenades = 2
    private var berm: Berm? = null
    private var inCover = false
    private var exposedT = 0f
    private var nextObstacle = 0f
    private var nextEnemy = 0f
    private var nextPickup = 0f
    private var nextSupply = 0f
    private var nextBerm = 0f
    private var shake = 0f
    private var message = ""
    private var messageT = 0f
    private var kills = 0
    private var firePointer = -1
    private var crouchPointer = -1
    private var muzzleX = 0f
    private var muzzleY = 0f
    private var pickerOpen = false
    private val sound = Sound(context)
    private var soundOn = true
    private var musicOn = true
    private var hudAlpha = 0.9f
    private var hudScale = 1f
    private val ctrlPos = DEFAULT_POS.copyOf()
    private var dragCtrl = -1
    private var dragPointer = -1
    private var dtSmooth = 1f / 60f
    private var platform: Platform? = null
    private var nextPlatform = 0f
    private val platforms = ArrayList<Platform>()
    private val mines = ArrayList<Mine>()

    // girl in window
    private var girlIdx = NO_GIRL
    private var girlBiome: Biome? = null
    private var girlHelp = false
    private var girlNextT = 6f
    private var girlSaved = false

    private val obstacles = ArrayList<Obstacle>()
    private val enemies = ArrayList<Enemy>()
    private val shots = ArrayList<Shot>()
    private val pickups = ArrayList<Pickup>()
    private val stars = ArrayList<Star>()
    private val grenadesInAir = ArrayList<Grenade>()
    private val blasts = ArrayList<Blast>()
    private val particles = ArrayList<Particle>()
    private val floats = ArrayList<FloatText>()
    private val coins = ArrayList<Coin>()
    private val scores = ArrayList<ScoreEntry>()
    private var coinCount = 0
    private var nextCoins = 0f
    private var combo = 0
    private var comboT = 0f
    private var hurtT = 0f
    private var countdownT = 0f
    private var lastName = ""
    private var scoreReturn = State.MENU
    private var newRank = -1

    init {
        holder.addCallback(this)
        isFocusable = true
        best = prefs.getInt("best", 0)
        difficulty = prefs.getInt("difficulty", 1).coerceIn(0, 2)
        speedLevel = prefs.getInt("speed", 1).coerceIn(0, 3)
        startStage = prefs.getInt("startStage", 0).coerceIn(0, 3)
        lang = prefs.getInt("lang", 0).coerceIn(0, 1)
        vibrateOn = prefs.getBoolean("vibrate", true)
        soundOn = prefs.getBoolean("sound", true)
        musicOn = prefs.getBoolean("music", true)
        hudAlpha = prefs.getFloat("hudAlpha", 0.9f).coerceIn(0.2f, 1f)
        hudScale = prefs.getFloat("hudScale", 1f).coerceIn(0.7f, 1.5f)
        for (i in ctrlPos.indices) ctrlPos[i] = prefs.getFloat("ctrl$i", DEFAULT_POS[i])
        lastName = prefs.getString("lastName", "") ?: ""
        loadScores()
        sound.sfxOn = soundOn
        sound.musicOn = musicOn
        unlockedMask = prefs.getInt("unlocked", 1) or 1
        selectedWeapon = Weapon.values()[prefs.getInt("weapon", 0).coerceIn(0, 3)]
        if (!isUnlocked(selectedWeapon)) selectedWeapon = Weapon.SNIPER
    }

    private fun tr(fa: String, en: String) = if (lang == 0) fa else en
    private fun Biome.title() = tr(fa, en)
    private fun VType.title() = tr(fa, en)
    private fun Weapon.title() = tr(fa, en)
    private fun isUnlocked(wp: Weapon) = (unlockedMask and (1 shl wp.ordinal)) != 0

    private fun diffName() = when (difficulty) {
        0 -> tr("آسان", "Easy")
        1 -> tr("معمولی", "Normal")
        else -> tr("سخت", "Hard")
    }

    private fun speedName() = when (speedLevel) {
        0 -> tr("آهسته", "Slow")
        1 -> tr("معمولی", "Normal")
        2 -> tr("سریع", "Fast")
        else -> tr("خیلی سریع", "Very fast")
    }

    private fun saveSettings() {
        prefs.edit()
            .putInt("difficulty", difficulty)
            .putInt("speed", speedLevel)
            .putInt("startStage", startStage)
            .putInt("lang", lang)
            .putBoolean("vibrate", vibrateOn)
            .putBoolean("sound", soundOn)
            .putBoolean("music", musicOn)
            .putFloat("hudAlpha", hudAlpha)
            .putFloat("hudScale", hudScale)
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

    private fun shade(c: Int, f: Float): Int = Color.rgb(
        (Color.red(c) * f).toInt().coerceIn(0, 255),
        (Color.green(c) * f).toInt().coerceIn(0, 255),
        (Color.blue(c) * f).toInt().coerceIn(0, 255)
    )

    private fun alpha(c: Int, a: Int): Int = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    // ---------------------------------------------------------------- lifecycle

    fun pauseGame() {
        synchronized(lock) {
            if (state == State.PLAY) {
                state = State.PAUSE
                sound.pauseMusic()
                firePointer = -1
                crouchPointer = -1
                pickerOpen = false
            }
        }
    }

    fun onBack(): Boolean {
        synchronized(lock) {
            return when (state) {
                State.PLAY -> {
                    if (pickerOpen) pickerOpen = false else pauseGame()
                    true
                }
                State.PAUSE -> { state = State.PLAY; true }
                State.SETTINGS -> { saveSettings(); state = settingsReturn; true }
                State.LAYOUT -> { saveLayout(); state = State.SETTINGS; true }
                State.SCORES -> { state = scoreReturn; true }
                State.ABOUT -> { state = State.SETTINGS; true }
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
            groundY = h * 0.8f
            playerX = w * 0.22f
            shaderBiome = null
            shadePaint.shader = LinearGradient(0f, 0f, 0f, groundY, Color.argb(0, 0, 0, 0), Color.argb(95, 0, 0, 0), Shader.TileMode.CLAMP)
            vignettePaint.shader = RadialGradient(
                w / 2f, h / 2f, max(w, h) * 0.72f,
                intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(120, 0, 0, 0)),
                floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP
            )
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

    private fun sleepMs(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (ignored: InterruptedException) {
        }
    }

    override fun run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY)
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            var dt = (now - last) / 1_000_000_000f
            last = now
            if (dt > 0.05f) dt = 0.05f
            dtSmooth += (dt - dtSmooth) * 0.25f
            synchronized(lock) { update(dtSmooth) }
            val surface = holder.surface
            if (surface == null || !surface.isValid) {
                sleepMs(8); continue
            }
            val hw = Build.VERSION.SDK_INT >= 26
            val c: Canvas? = try {
                if (hw) surface.lockHardwareCanvas() else holder.lockCanvas()
            } catch (e: Exception) {
                null
            }
            if (c == null) {
                sleepMs(8); continue
            }
            try {
                synchronized(lock) { render(c) }
            } finally {
                try {
                    if (hw) surface.unlockCanvasAndPost(c) else holder.unlockCanvasAndPost(c)
                } catch (e: Exception) {
                }
            }
            if (!hw) {
                val spent = (System.nanoTime() - now) / 1_000_000L
                if (spent < 15L) sleepMs(15L - spent)
            }
        }
    }

    // ---------------------------------------------------------------- HUD geometry

    private fun btnR() = 7f * u * hudScale
    private fun posX(i: Int): Float {
        val v = ctrlPos[i * 2]
        return (if (v < 0f) w + v * u else v * u).coerceIn(btnR(), w - btnR())
    }
    private fun posY(i: Int): Float {
        val v = ctrlPos[i * 2 + 1]
        return (if (v < 0f) h + v * u else v * u).coerceIn(btnR(), h - btnR())
    }
    private fun crouchCx() = posX(C_CROUCH)
    private fun crouchCy() = posY(C_CROUCH)
    private fun jumpCx() = posX(C_JUMP)
    private fun jumpCy() = posY(C_JUMP)
    private fun grenadeCx() = posX(C_GRENADE)
    private fun grenadeCy() = posY(C_GRENADE)
    private fun pickCx() = posX(C_PICK)
    private fun pickCy() = posY(C_PICK)

    private fun saveLayout() {
        val e = prefs.edit()
        for (i in ctrlPos.indices) e.putFloat("ctrl$i", ctrlPos[i])
        e.putFloat("hudAlpha", hudAlpha).putFloat("hudScale", hudScale).apply()
    }
    private fun pauseCx() = w - 7f * u
    private fun pauseCy() = 7f * u
    private fun weaponPanel(r: RectF) = r.set(w - 46f * u, h - 15f * u, w - 3f * u, h - 3f * u)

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
                    if (state == State.LAYOUT && dragCtrl >= 0) {
                        val i = ev.findPointerIndex(dragPointer)
                        if (i >= 0) {
                            val x = ev.getX(i).coerceIn(btnR(), w - btnR())
                            val y = ev.getY(i).coerceIn(btnR(), h - btnR())
                            ctrlPos[dragCtrl * 2] = if (x > w / 2f) (x - w) / u else x / u
                            ctrlPos[dragCtrl * 2 + 1] = if (y > h / 2f) (y - h) / u else y / u
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> pointerUp(ev.getPointerId(ev.actionIndex))
                MotionEvent.ACTION_CANCEL -> {
                    firePointer = -1
                    crouchPointer = -1
                    dragCtrl = -1
                }
            }
        }
        return true
    }

    private fun pointerUp(id: Int) {
        if (id == dragPointer) {
            dragCtrl = -1
            dragPointer = -1
        }
        if (id == firePointer) firePointer = -1
        if (id == crouchPointer) crouchPointer = -1
    }

    private fun pointerDown(id: Int, x: Float, y: Float) {
        if (state == State.LAYOUT) {
            for (b in buttons) {
                if (b.r.contains(x, y)) {
                    onButton(b.id)
                    return
                }
            }
            for (ci in 0 until 4) {
                if (inCircle(x, y, posX(ci), posY(ci), btnR() * 1.2f)) {
                    dragCtrl = ci
                    dragPointer = id
                    return
                }
            }
            return
        }
        if (state != State.PLAY || pickerOpen) {
            for (b in buttons) {
                if (b.r.contains(x, y)) {
                    onButton(b.id)
                    return
                }
            }
            if (pickerOpen) pickerOpen = false
            return
        }
        if (inCircle(x, y, pauseCx(), pauseCy(), 6f * u)) {
            pauseGame(); return
        }
        if (inCircle(x, y, grenadeCx(), grenadeCy(), btnR() * 1.1f)) {
            throwGrenade(); return
        }
        if (inCircle(x, y, pickCx(), pickCy(), btnR() * 1.1f)) {
            pickerOpen = true
            firePointer = -1
            buzz(8)
            return
        }
        weaponPanel(rect)
        if (rect.contains(x, y)) {
            pickerOpen = true
            firePointer = -1
            return
        }
        if (!inCover && inCircle(x, y, jumpCx(), jumpCy(), btnR() * 1.15f)) {
            jump(); return
        }
        if (inCircle(x, y, crouchCx(), crouchCy(), btnR() * 1.15f)) {
            crouchPointer = id; return
        }
        firePointer = id
        tryShoot()
    }

    private fun onButton(id: Int) {
        buzz(8)
        sound.play(Sound.CLICK, 0.5f)
        when (id) {
            1 -> reset()
            2 -> state = State.ARMORY
            3 -> { settingsReturn = State.MENU; state = State.SETTINGS }
            4 -> { saveSettings(); state = if (state == State.SETTINGS) settingsReturn else State.MENU }
            5 -> { speedLevel = (speedLevel + 1) % 4; saveSettings() }
            6 -> { difficulty = (difficulty + 1) % 3; saveSettings() }
            in 10..13 -> {
                val wp = Weapon.values()[id - 10]
                if (isUnlocked(wp)) {
                    selectedWeapon = wp
                    saveSettings()
                }
            }
            in 50..53 -> {
                val wp = Weapon.values()[id - 50]
                if (isUnlocked(wp)) {
                    if (wp != weapon) {
                        weapon = wp
                        reloadT = 0f
                        cooldownT = 0.2f
                        if (mags[wp.ordinal] <= 0) startReload()
                    }
                    pickerOpen = false
                } else {
                    showMessage(tr("قفل • امتیاز ", "Locked • score ") + wp.unlock)
                }
                return
            }
            20 -> difficulty = (difficulty + 1) % 3
            21 -> startStage = (startStage + 1) % 4
            22 -> lang = (lang + 1) % 2
            23 -> vibrateOn = !vibrateOn
            25 -> speedLevel = (speedLevel + 1) % 4
            26 -> state = State.LAYOUT
            27 -> { soundOn = !soundOn; sound.sfxOn = soundOn }
            28 -> {
                musicOn = !musicOn
                sound.musicOn = musicOn
                if (musicOn) sound.startMusic() else sound.pauseMusic()
            }
            60 -> hudAlpha = (hudAlpha - 0.1f).coerceAtLeast(0.2f)
            61 -> hudAlpha = (hudAlpha + 0.1f).coerceAtMost(1f)
            62 -> hudScale = (hudScale - 0.1f).coerceAtLeast(0.7f)
            63 -> hudScale = (hudScale + 0.1f).coerceAtMost(1.5f)
            64 -> { DEFAULT_POS.copyInto(ctrlPos); hudAlpha = 0.9f; hudScale = 1f }
            65 -> { saveLayout(); state = State.SETTINGS }
            30 -> { state = State.PLAY; sound.startMusic() }
            29 -> { scoreReturn = state; state = State.SCORES }
            33 -> state = State.ABOUT
            71 -> state = State.SETTINGS
            70 -> state = scoreReturn
            31 -> { settingsReturn = State.PAUSE; state = State.SETTINGS }
            32 -> { state = State.MENU; sound.stopAll() }
            40 -> reset()
            41 -> state = State.MENU
        }
        stateT = 0f
    }

    private fun jump() {
        if (onGround) {
            vy = -107f * u
            onGround = false
            platform = null
            sound.play(Sound.JUMP, 0.6f)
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

    /** fire straight ahead from the muzzle */
    private fun tryShoot() {
        if (countdownT > 0f) return
        if (cooldownT > 0f || reloadT > 0f) return
        val i = weapon.ordinal
        if (mags[i] <= 0) {
            startReload(); return
        }
        mags[i]--
        cooldownT = weapon.cooldown
        if (inCover) exposedT = 0.8f
        muzzleFlashT = 0.06f
        if (particles.size < 220) particles.add(Particle(playerX + 2f * u, muzzleY, -15f * u - rnd.nextFloat() * 10f * u, -40f * u - rnd.nextFloat() * 20f * u, 0.6f, Color.rgb(230, 180, 60), 0.5f * u, 200f * u))
        val sy = if (inCover) groundY - 10.4f * u else muzzleY
        val sx = playerX + weapon.length * u
        val sp = 260f * u
        if (weapon.pellets > 1) {
            for (p in 0 until weapon.pellets) {
                val vyp = (p - (weapon.pellets - 1) / 2f) * 9f * u
                shots.add(Shot(sx, sy, sp, vyp, false, false, weapon.damage))
            }
        } else {
            shots.add(Shot(sx, sy, sp, 0f, false, false, weapon.damage))
        }
        buzz(if (weapon == Weapon.SNIPER || weapon == Weapon.SHOTGUN) 18L else 5L)
        if (weapon == Weapon.SNIPER || weapon == Weapon.SHOTGUN) sound.play(Sound.SNIPER, 0.9f) else sound.play(Sound.SHOT, 0.55f)
        if (mags[i] <= 0) startReload()
    }

    private fun enemyBox(e: Enemy, r: RectF) {
        val s = if (e.boss) 1.25f else 1f
        val half = 3.3f * u * s
        val top = if (e.hidden || e.lowPose > 0f) groundY - 11f * u * s else groundY - 17.5f * u * s
        r.set(e.x - half, top, e.x + half, groundY)
    }

    private fun damage(e: Enemy, dmg: Int) {
        if (e.dead) return
        e.hp -= dmg
        e.flash = 0.12f
        burst(e.x - 2f * u, groundY - 11f * u, 4, Color.rgb(255, 200, 80), 60f)
        if (e.hp <= 0) kill(e)
    }

    private fun kill(e: Enemy) {
        if (e.dead) return
        e.dead = true
        e.flash = 0.15f
        kills++
        if (comboT > 0f) combo = min(5, combo + 1) else combo = 1
        comboT = 2.5f
        val gain = (if (e.boss) 300 else 100) * combo
        points += gain
        floats.add(FloatText(e.x, groundY - 24f * u, "+" + gain + if (combo > 1) "  x$combo" else "", if (combo > 1) Color.rgb(255, 210, 0) else Color.WHITE))
        burst(e.x, groundY - 10f * u, 12, if (e.boss) Color.rgb(170, 80, 220) else Color.rgb(70, 130, 255), 70f)
        burst(e.x, groundY - 10f * u, 6, Color.rgb(255, 170, 40), 90f)
        if (e.boss) showMessage(tr("فرمانده نابود شد! +300", "Commander down! +300"))
        if (e.captor) {
            if (girlIdx != NO_GIRL && girlHelp) {
                girlHelp = false
                girlSaved = true
                points += 150
                showMessage(tr("دختر نجات پیدا کرد! +150", "Girl rescued! +150"))
            }
        }
        val base = when (difficulty) { 0 -> 0.3f; 1 -> 0.14f; else -> 0.08f }
        val chance = min(0.5f, base + score() / 25000f)
        if (!e.bermGuard && rnd.nextFloat() < chance) spawnSupply(e.x)
    }

    private fun throwGrenade() {
        if (grenades <= 0) {
            showMessage(tr("نارنجک نداری", "No grenades"))
            return
        }
        grenades--
        buzz(15)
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
        sound.play(Sound.BOOM)
        burst(x, y, 16, Color.rgb(255, 140, 30), 120f)
        burst(x, y, 10, Color.rgb(80, 70, 60), 80f)
        shake = 12f
        buzz(40)
        val r = 18f * u
        for (e in enemies) if (!e.dead && abs(e.x - x) < r) kill(e)
        for (o in obstacles) {
            if (!o.hit && o.kind != 4 && abs(o.x + o.w / 2f - x) < r) {
                o.hit = true
                o.x = -10000f
                points += 30
            }
        }
    }

    // ---------------------------------------------------------------- game logic

    private fun reset() {
        obstacles.clear(); enemies.clear(); shots.clear(); pickups.clear()
        stars.clear(); grenadesInAir.clear(); blasts.clear()
        time = 0f; py = groundY; vy = 0f; onGround = true
        maxHearts = when (difficulty) { 0 -> 6; 1 -> 3; else -> 2 }
        hearts = maxHearts
        invuln = 2f; points = 0; kills = 0
        distStart = startStage * STAGE_LEN
        dist = distStart
        vehicle = null; vehicleT = 0f
        for (wp in Weapon.values()) {
            mags[wp.ordinal] = wp.mag
            reserve[wp.ordinal] = wp.startReserve * (if (difficulty == 0) 2 else 1)
        }
        weapon = if (isUnlocked(selectedWeapon)) selectedWeapon else Weapon.SNIPER
        reloadT = 0f; cooldownT = 0f
        grenades = when (difficulty) { 0 -> 5; 1 -> 2; else -> 1 }
        berm = null; inCover = false; exposedT = 0f
        nextObstacle = dist + 40f; nextEnemy = dist + 60f; nextPickup = dist + 140f
        nextSupply = dist + 110f; nextBerm = dist + 330f
        firePointer = -1; crouchPointer = -1; pickerOpen = false
        platforms.clear(); mines.clear(); platform = null
        particles.clear(); floats.clear(); coins.clear()
        coinCount = 0; combo = 0; comboT = 0f; hurtT = 0f; countdownT = 3f; newRank = -1
        nextCoins = dist + 25f
        nextPlatform = dist + 90f
        sound.startMusic()
        girlIdx = NO_GIRL; girlNextT = 5f
        state = State.PLAY
        stateT = 0f
        showMessage(tr("مرحله ", "Stage ") + stage() + " • " + biome().title())
    }

    private fun score(): Int = (dist - distStart).toInt() + points
    private fun stage(): Int = (dist / STAGE_LEN).toInt() + 1
    private fun biome(): Biome = Biome.values()[(dist / STAGE_LEN).toInt() % 4]

    private fun speed(): Float {
        val ramp = when (difficulty) { 0 -> 15f; 1 -> 35f; else -> 50f }
        val base = u * (55f + min((dist - distStart) / 25f, ramp)) * SPEEDS[speedLevel]
        return base * (vehicle?.speedMul ?: 1f)
    }

    private fun enemyHp(): Int {
        val s = stage()
        return when (difficulty) {
            0 -> if (s <= 4) 1 else 2
            1 -> if (s <= 2) 1 else if (s <= 4) 2 else 3
            else -> if (s <= 1) 1 else if (s <= 3) 2 else 3
        }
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

    private fun midSpacing(bio: Biome): Float = when (bio) {
        Biome.CITY -> 24f * u
        Biome.VILLAGE -> 30f * u
        Biome.DESERT -> 40f * u
        Biome.ROAD -> 34f * u
    }

    private fun update(dt: Float) {
        time += dt
        stateT += dt
        if (messageT > 0f) messageT -= dt
        if (shake > 0f) shake = max(0f, shake - dt * 30f)
        if (muzzleFlashT > 0f) muzzleFlashT -= dt

        if (state != State.PLAY || pickerOpen) {
            if (state == State.MENU || state == State.SETTINGS || state == State.ARMORY) {
                farOff += 10f * u * dt
                midOff += 20f * u * dt
                nearOff += 40f * u * dt
            }
            return
        }

        for (b in blasts) b.t += dt
        blasts.removeAll { it.t > 0.6f }
        updateFx(dt)
        if (countdownT > 0f) {
            countdownT -= dt
            if (countdownT > 0f) return
            showMessage(tr("برو! برو! برو!", "GO! GO! GO!"))
        }
        if (comboT > 0f) {
            comboT -= dt
            if (comboT <= 0f) combo = 0
        }
        if (hurtT > 0f) hurtT -= dt

        val prevStage = stage()
        val dx = if (inCover) 0f else speed() * dt
        dist += dx / (4f * u)
        farOff += dx * 0.15f
        midOff += dx * 0.45f
        nearOff += dx
        if (stage() != prevStage) {
            showMessage(tr("مرحله ", "Stage ") + stage() + " • " + biome().title())
            girlIdx = NO_GIRL
        }

        // player physics (ground + floating platforms)
        val prevFeet = py
        vy += 260f * u * dt
        py += vy * dt
        val pl = platform
        if (pl != null) {
            if (vy < 0f || playerX < pl.x - 1f * u || playerX > pl.x + pl.w + 1f * u) {
                platform = null
                if (vy >= 0f) onGround = false
            } else {
                py = pl.top
                vy = 0f
                onGround = true
            }
        }
        if (platform == null && vy > 0f) {
            for (p in platforms) {
                if (playerX >= p.x && playerX <= p.x + p.w && prevFeet <= p.top + 1f * u && py >= p.top) {
                    py = p.top
                    vy = 0f
                    onGround = true
                    platform = p
                    landOn(p)
                    break
                }
            }
        }
        if (py >= groundY) {
            if (!onGround && vy > 60f * u) burst(playerX, groundY, 6, Color.rgb(200, 190, 170), 40f)
            py = groundY
            vy = 0f
            onGround = true
            platform = null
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
        // hold to keep firing, release to stop
        if (firePointer != -1) tryShoot()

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

        // girl at the window
        updateGirl(dt)

        // world movement
        for (o in obstacles) o.x -= dx
        for (e in enemies) {
            e.x -= dx
            if (e.dead) e.deadT += dt
            if (e.flash > 0f) e.flash -= dt
            if (e.lowPose > 0f) e.lowPose -= dt
            if (e.boss && !e.dead) {
                e.cycleT += dt
                val cycle = if (difficulty == 0) 3.4f else 2.8f
                val up = if (difficulty == 0) 2.4f else 1.8f
                e.hidden = (e.cycleT % cycle) > up
            }
        }
        for (p in pickups) p.x -= dx
        for (p in platforms) p.x -= dx
        updateMines(dt, dx)
        for (s in stars) s.x -= dx
        for (cn in coins) cn.x -= dx
        for (f in floats) f.x -= dx
        for (b in blasts) b.x -= dx
        berm?.let { it.x -= dx }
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
            } else if (dist >= nextPlatform) {
                spawnPlatform()
                nextPlatform = dist + 130f + rnd.nextFloat() * 90f
                nextObstacle = max(nextObstacle, dist + 20f)
            } else {
                if (dist >= nextObstacle) {
                    spawnObstacle()
                    nextObstacle = dist + (if (vehicle != null) 18f else 25f) + rnd.nextFloat() * 30f
                }
                if (dist >= nextEnemy) {
                    spawnEnemy(false)
                    val dm = when (difficulty) { 0 -> 1.7f; 1 -> 1f; else -> 0.7f }
                    nextEnemy = dist + (26f + rnd.nextFloat() * 38f) * dm
                }
                if (dist >= nextPickup) {
                    spawnVehicle()
                    nextPickup = dist + 150f + rnd.nextFloat() * 110f
                }
                if (dist >= nextCoins) {
                    spawnCoins()
                    nextCoins = dist + 45f + rnd.nextFloat() * 40f
                }
                if (dist >= nextSupply) {
                    spawnSupply(w + 8f * u)
                    val sm = when (difficulty) { 0 -> 0.6f; 1 -> 1f; else -> 1.3f }
                    nextSupply = dist + (max(60f, 220f - score() / 40f) + rnd.nextFloat() * 40f) * sm
                }
            }
        }

        // berm
        val bm = berm
        if (bm != null && !bm.cleared && !inCover && bm.x <= playerX + 5f * u) {
            bm.x = playerX + 5f * u
            inCover = true
            vehicle = null
            showMessage(tr("پشت خاکریز! نگه دار و شلیک کن", "Take cover! Hold to pop up and fire"))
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
        val fireMul = when (difficulty) { 0 -> 2.4f; 1 -> 1f; else -> 0.65f }
        val bulletSpeed = 115f * u * when (difficulty) { 0 -> 0.55f; 1 -> 1f; else -> 1.3f }
        for (e in enemies) {
            if (e.dead || e.hidden) continue
            if (e.x > w - 2f * u || e.x < playerX + 12f * u) continue
            e.fireT -= dt
            if (e.fireT <= 0f) {
                e.fireT = (if (e.boss) 1.3f + rnd.nextFloat() * 0.5f else 2.2f + rnd.nextFloat() * 1.4f) * fireMul
                val s = if (e.boss) 1.25f else 1f
                val low = e.nextLow
                val sx = e.x - 9f * u * s
                val sy = if (low) groundY - 3.5f * u else groundY - 11.5f * u
                if (low) e.lowPose = 0.5f
                shots.add(Shot(sx, sy, -bulletSpeed, 0f, true, low, 1))
                sound.play(Sound.ENEMY_SHOT, 0.35f)
                e.flash = 0.08f
                val lowChance = when (difficulty) {
                    0 -> if (stage() >= 4) 0.1f else 0f
                    1 -> if (stage() >= 2) 0.25f else 0f
                    else -> 0.35f
                }
                e.nextLow = rnd.nextFloat() < (if (e.boss) lowChance * 1.6f else lowChance)
            }
        }

        // enemy contact
        for (e in enemies) {
            if (!e.dead && !e.bermGuard && e.x < playerX + 3f * u) {
                if (vehicle == VType.CAR) {
                    kill(e)
                } else {
                    e.dead = true
                    hitPlayer()
                }
            }
        }

        // shots
        val hidden = inCover && exposedT <= 0f
        val top = playerTop()
        for (s in shots) {
            if (!s.alive) continue
            val x0 = s.x
            s.x += s.vx * dt
            s.y += s.vy * dt
            if (s.x < -10f * u || s.x > w + 10f * u || s.y > h || s.y < 0f) {
                s.alive = false; continue
            }
            val lo = min(x0, s.x)
            val hi = max(x0, s.x)
            if (s.enemy) {
                val bb = berm
                if (bb != null && inCover && lo <= bb.x + 16f * u && s.y > groundY - 9f * u) {
                    s.alive = false; continue
                }
                if (hi > playerX - 3f * u && lo < playerX + 3f * u && s.y > top && s.y < py) {
                    s.alive = false
                    if (!hidden) hitPlayer()
                }
            } else {
                val pad = if (difficulty == 0) 2.5f * u else 0.8f * u
                for (e in enemies) {
                    if (e.dead || e.hidden) continue
                    enemyBox(e, rect2)
                    if (hi > rect2.left - pad && lo < rect2.right + pad && s.y > rect2.top - pad && s.y < rect2.bottom + pad) {
                        damage(e, s.damage)
                        s.alive = false
                        break
                    }
                }
                if (!s.alive) continue
                for (m in mines) {
                    if (m.alive && hi > m.x - 3f * u && lo < m.x + 3f * u && s.y > m.y - 6.5f * u && s.y < m.y + 0.5f * u) {
                        m.alive = false
                        points += 40
                        explode(m.x, m.y - 3f * u)
                        s.alive = false
                        break
                    }
                }
                if (!s.alive) continue
                for (o in obstacles) {
                    if (o.kind == 0 && !o.hit && hi > o.x && lo < o.x + o.w && s.y > groundY - o.h) {
                        explode(o.x + o.w / 2f, groundY - o.h / 2f)
                        s.alive = false
                        break
                    }
                }
            }
        }
        shots.removeAll { !it.alive }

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
                    burst(o.x + o.w / 2f, groundY - o.h / 2f, 8, Color.rgb(255, 170, 40), 70f)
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
            sound.play(Sound.PICK, 0.8f)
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
        platforms.removeAll { it.x + it.w < off }
        mines.removeAll { !it.alive || it.x < off }
        enemies.removeAll { it.x < off || (it.dead && it.deadT > 1.5f) }
        pickups.removeAll { it.taken || it.x < off }
        stars.removeAll { it.taken || it.x < off }
        val cTop = riderFeet() - 17f * u
        for (cn in coins) {
            if (!cn.taken && abs(cn.x - playerX) < 4f * u && cn.y > cTop - 2f * u && cn.y < py + 2f * u) {
                cn.taken = true
                coinCount++
                points += 10
                sound.play(Sound.PICK, 0.35f)
                burst(cn.x, cn.y, 4, Color.rgb(255, 220, 60), 40f)
            }
        }
        coins.removeAll { it.taken || it.x < off }
    }

    private fun updateGirl(dt: Float) {
        val bio = biome()
        val sp = midSpacing(bio)
        if (girlIdx != NO_GIRL) {
            val gx = girlIdx * sp - midOff
            if (girlBiome != bio || gx < -sp * 1.2f) girlIdx = NO_GIRL
            return
        }
        if (bio != Biome.CITY && bio != Biome.VILLAGE) return
        if (inCover) return
        girlNextT -= dt
        if (girlNextT > 0f) return
        girlNextT = 10f + rnd.nextFloat() * 10f
        val start = floor(midOff / sp).toInt()
        var idx = start + (w / sp).toInt() + 2
        if (bio == Biome.VILLAGE) {
            var n = 0
            while (hash(idx) <= 0.35f && n < 6) {
                idx++; n++
            }
            if (hash(idx) <= 0.35f) return
        }
        girlIdx = idx
        girlBiome = bio
        girlSaved = false
        girlHelp = rnd.nextFloat() < 0.55f
        if (girlHelp) {
            val e = spawnEnemy(true)
            e.captor = true
        }
    }

    private fun hitPlayer() {
        if (invuln > 0f) return
        if (vehicle == null) shake = 10f
        buzz(if (vehicle == null) 120L else 40L)
        sound.play(Sound.HIT)
        hurtT = 0.45f
        val v = vehicle
        if (v != null) {
            showMessage(v.title() + tr(" از دست رفت!", " destroyed!"))
            vehicle = null
            invuln = 1f
            return
        }
        hearts--
        invuln = when (difficulty) { 0 -> 2.5f; 1 -> 1.3f; else -> 1f }
        if (hearts <= 0) {
            state = State.OVER
            sound.stopAll()
            stateT = 0f
            firePointer = -1
            crouchPointer = -1
            if (score() > best) {
                best = score()
                prefs.edit().putInt("best", best).apply()
            }
            val sc = score()
            if (sc > 0 && (scores.size < 10 || sc > scores.last().score)) askName(sc, stage())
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

    private fun spawnEnemy(captor: Boolean): Enemy {
        val e = Enemy(w + (if (captor) 14f else 6f) * u, false, 0.6f + rnd.nextFloat() * 1.2f, false, enemyHp())
        if (difficulty == 0) e.fireT += 1f
        e.captor = captor
        enemies.add(e)
        return e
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
        val hp = if (difficulty == 0) 0.35f else 0.2f
        val kind = when {
            r < hp && hearts < maxHearts -> P_HEALTH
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

    private fun burst(x: Float, y: Float, n: Int, color: Int, spd: Float) {
        for (i in 0 until n) {
            if (particles.size >= 240) return
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val v = (0.4f + rnd.nextFloat()) * spd * u
            particles.add(Particle(x, y, cos(a) * v, sin(a) * v - 20f * u, 0.35f + rnd.nextFloat() * 0.35f, color, (0.4f + rnd.nextFloat() * 0.6f) * u, 160f * u))
        }
    }

    private fun updateFx(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.t += dt
            p.vy += p.grav * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.y > groundY + 1f * u) {
                p.y = groundY + 1f * u
                p.vy *= -0.3f
                p.vx *= 0.6f
            }
            if (p.t >= p.life) it.remove()
        }
        val ft = floats.iterator()
        while (ft.hasNext()) {
            val f = ft.next()
            f.t += dt
            f.y -= 14f * u * dt
            if (f.t > 1.1f) ft.remove()
        }
    }

    private fun spawnCoins() {
        val n = 5 + rnd.nextInt(4)
        val arc = rnd.nextBoolean()
        val x0 = w + 6f * u
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val y = if (arc) groundY - 6f * u - sin(t * PI.toFloat()) * 14f * u else groundY - 6f * u
            coins.add(Coin(x0 + i * 6f * u, y))
        }
    }

    private fun loadScores() {
        scores.clear()
        val raw = prefs.getString("scores", "") ?: ""
        for (line in raw.split("\n")) {
            val p = line.split("\t")
            if (p.size >= 4) {
                val sc = p[1].toIntOrNull() ?: continue
                scores.add(ScoreEntry(p[0], sc, p[2].toIntOrNull() ?: 1, p[3]))
            }
        }
        scores.sortByDescending { it.score }
    }

    private fun saveScores() {
        val sb = StringBuilder()
        for (e in scores) {
            sb.append(e.name.replace("\t", " ").replace("\n", " ")).append('\t').append(e.score).append('\t').append(e.stage).append('\t').append(e.date).append('\n')
        }
        prefs.edit().putString("scores", sb.toString()).putString("lastName", lastName).apply()
    }

    private fun addScore(name: String, sc: Int, st: Int) {
        val df = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.US)
        val entry = ScoreEntry(name.ifBlank { tr("بی‌نام", "Player") }.take(16), sc, st, df.format(java.util.Date()))
        scores.add(entry)
        scores.sortByDescending { it.score }
        while (scores.size > 10) scores.removeAt(scores.size - 1)
        newRank = scores.indexOf(entry)
        saveScores()
    }

    private fun askName(sc: Int, st: Int) {
        post {
            try {
                val act = context as? android.app.Activity ?: return@post
                if (act.isFinishing) return@post
                val input = android.widget.EditText(act)
                input.setSingleLine()
                input.setText(lastName)
                input.hint = tr("اسمت رو بنویس", "Your name")
                input.filters = arrayOf(android.text.InputFilter.LengthFilter(16))
                val pad = (16 * resources.displayMetrics.density).toInt()
                val box = android.widget.FrameLayout(act)
                box.setPadding(pad, pad / 2, pad, 0)
                box.addView(input)
                android.app.AlertDialog.Builder(act)
                    .setTitle(tr("رکورد جدید! ", "New record! ") + sc)
                    .setMessage(tr("اسمت رو برای جدول رکوردها وارد کن", "Enter your name for the leaderboard"))
                    .setView(box)
                    .setCancelable(false)
                    .setPositiveButton(tr("ثبت", "Save")) { _, _ ->
                        synchronized(lock) {
                            lastName = input.text.toString().trim()
                            addScore(lastName, sc, st)
                        }
                    }
                    .setNegativeButton(tr("بی‌خیال", "Skip"), null)
                    .show()
            } catch (e: Exception) {
            }
        }
    }

    private fun spawnPlatform() {
        val pw = (34f + rnd.nextFloat() * 10f) * u
        val top = groundY - (14f + rnd.nextFloat() * 4f) * u
        val x = w + 6f * u
        obstacles.removeAll { it.x > x - 14f * u }
        val p = Platform(x, pw, top)
        platforms.add(p)
        obstacles.add(Obstacle(x + 2f * u, pw - 4f * u, 6f * u, 5))
        for (i in 0 until 3) stars.add(Star(x + pw * (0.25f + i * 0.25f), top - 5f * u))
    }

    private fun landOn(p: Platform) {
        if (p.mined) return
        p.mined = true
        val chance = when (difficulty) { 0 -> 0.3f; 1 -> 0.55f; else -> 0.75f }
        if (rnd.nextFloat() < chance) {
            val mx = min(p.x + p.w - 2f * u, w + 3f * u)
            if (mx > playerX + 12f * u) {
                mines.add(Mine(mx, p.top, p))
                showMessage(tr("مین! بپر یا خیز بزن و شلیک کن", "Mine! Jump it or crouch and shoot"))
            }
        }
    }

    private fun updateMines(dt: Float, dx: Float) {
        val roll = (if (difficulty == 0) 18f else if (difficulty == 1) 28f else 36f) * u
        val top = playerTop()
        for (m in mines) {
            if (!m.alive) continue
            m.x -= dx + roll * dt
            m.rot -= roll * dt / (3f * u)
            val pl = m.plat
            if (pl != null) {
                m.y = pl.top
                if (m.x < pl.x) m.plat = null
            } else {
                m.vy += 260f * u * dt
                m.y += m.vy * dt
                if (m.y >= groundY) {
                    m.y = groundY
                    m.vy = 0f
                }
            }
            if (abs(m.x - playerX) < 4f * u && py > m.y - 6f * u && top < m.y) {
                m.alive = false
                explode(m.x, m.y - 3f * u)
                hitPlayer()
            }
        }
    }

    private fun spawnBerm() {
        val bx = w + 4f * u
        berm = Berm(bx)
        obstacles.removeAll { it.x > bx - 30f * u }
        pickups.removeAll { it.x > bx - 10f * u }
        val hp = enemyHp()
        enemies.add(Enemy(bx + w * 0.55f, true, 1.5f, true, hp + 1))
        if (difficulty > 0 || stage() >= 4) enemies.add(Enemy(bx + w * 0.30f, false, 2f, true, hp))
        if (difficulty > 0 && stage() >= 3) enemies.add(Enemy(bx + w * 0.42f, false, 2.6f, true, hp))
        if (difficulty == 2 || stage() >= 6) enemies.add(Enemy(bx + w * 0.66f, true, 2.2f, true, hp + 1).also { it.cycleT = 1.2f })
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
        val rad = r.height() / 2f
        if (filled) {
            paint.color = alpha(accent, 60)
            rect2.set(r.left - 0.8f * u, r.top - 0.8f * u, r.right + 0.8f * u, r.bottom + 0.8f * u)
            c.drawRoundRect(rect2, rad + 0.8f * u, rad + 0.8f * u, paint)
            panel(c, r, rad, accent, 0)
            paint.color = Color.argb(60, 255, 255, 255)
            rect2.set(r.left + rad * 0.5f, r.top + 0.6f * u, r.right - rad * 0.5f, r.centerY() - 0.4f * u)
            c.drawRoundRect(rect2, rad, rad, paint)
            drawText(c, label, r.centerX(), r.centerY() + 1.6f * u, 4.4f * u, Color.rgb(6, 12, 20))
        } else {
            panel(c, r, rad, PANEL, alpha(accent, 200))
            paint.color = Color.argb(25, 255, 255, 255)
            rect2.set(r.left + rad * 0.5f, r.top + 0.6f * u, r.right - rad * 0.5f, r.centerY() - 0.4f * u)
            c.drawRoundRect(rect2, rad, rad, paint)
            drawText(c, label, r.centerX(), r.centerY() + 1.5f * u, 4f * u, Color.WHITE)
        }
    }

    /** modern round HUD button: glow ring, glass body, highlight */
    private fun roundButton(c: Canvas, cx: Float, cy: Float, r: Float, accent: Int, active: Boolean) {
        paint.color = alpha(accent, if (active) 110 else 40)
        c.drawCircle(cx, cy, r + 1.2f * u, paint)
        paint.color = if (active) alpha(accent, 210) else PANEL
        c.drawCircle(cx, cy, r, paint)
        line.color = alpha(accent, 220)
        line.strokeWidth = 0.35f * u
        c.drawCircle(cx, cy, r, line)
        paint.color = Color.argb(30, 255, 255, 255)
        rect2.set(cx - r * 0.7f, cy - r * 0.85f, cx + r * 0.7f, cy - r * 0.05f)
        c.drawOval(rect2, paint)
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

    private fun arrowIcon(c: Canvas, cx: Float, cy: Float, s: Float, up: Boolean, color: Int) {
        val d = if (up) -1f else 1f
        paint.color = color
        path.reset()
        path.moveTo(cx, cy + d * s)
        path.lineTo(cx - s * 0.9f, cy)
        path.lineTo(cx - s * 0.35f, cy)
        path.lineTo(cx - s * 0.35f, cy - d * s * 0.8f)
        path.lineTo(cx + s * 0.35f, cy - d * s * 0.8f)
        path.lineTo(cx + s * 0.35f, cy)
        path.lineTo(cx + s * 0.9f, cy)
        path.close()
        c.drawPath(path, paint)
    }

    private fun grenadeIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        paint.color = color
        rect2.set(cx - s * 0.75f, cy - s * 0.55f, cx + s * 0.75f, cy + s * 1.05f)
        c.drawOval(rect2, paint)
        paint.color = shade(color, 0.6f)
        c.drawRect(cx - s * 0.75f, cy + s * 0.2f, cx + s * 0.75f, cy + s * 0.32f, paint)
        c.drawRect(cx - 0.06f * s, cy - s * 0.5f, cx + 0.06f * s, cy + s, paint)
        paint.color = color
        rect2.set(cx - s * 0.35f, cy - s * 0.85f, cx + s * 0.35f, cy - s * 0.45f)
        c.drawRoundRect(rect2, 0.1f * s, 0.1f * s, paint)
        line.color = color
        line.strokeWidth = 0.18f * s
        c.drawLine(cx + s * 0.25f, cy - s * 0.75f, cx + s * 0.85f, cy - s * 0.2f, line)
        c.drawCircle(cx - s * 0.55f, cy - s * 0.75f, s * 0.22f, line)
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
        drawNearProps(c, bio)
        for (o in obstacles) drawObstacle(c, o)
        for (p in platforms) drawPlatform(c, p)
        for (m in mines) drawMine(c, m)
        for (p in pickups) drawPickup(c, p)
        for (s in stars) drawStar(c, s)
        for (cn in coins) drawCoin(c, cn)
        for (e in enemies) drawEnemy(c, e)
        drawPlayer(c)
        berm?.let { drawBerm(c, it.x, 16f * u, 3) }

        for (s in shots) drawShot(c, s)
        for (g in grenadesInAir) {
            paint.color = Color.argb(60, 0, 0, 0)
            rect2.set(g.x - 1.5f * u, groundY - 0.5f * u, g.x + 1.5f * u, groundY + 0.5f * u)
            c.drawOval(rect2, paint)
            grenadeIcon(c, g.x, g.y, 1.6f * u, Color.rgb(70, 96, 50))
        }
        for (b in blasts) {
            val p = b.t / 0.6f
            paint.color = Color.argb((120 * (1f - p)).toInt().coerceIn(0, 255), 60, 50, 40)
            c.drawCircle(b.x, b.y - p * 6f * u, (8f + p * 18f) * u, paint)
            paint.color = Color.argb((220 * (1f - p)).toInt().coerceIn(0, 255), 255, 140, 30)
            c.drawCircle(b.x, b.y, (6f + p * 14f) * u, paint)
            paint.color = Color.argb((255 * (1f - p)).toInt().coerceIn(0, 255), 255, 240, 170)
            c.drawCircle(b.x, b.y, (3f + p * 7f) * u, paint)
        }
        c.restore()
        for (p in particles) {
            val a = (255 * (1f - p.t / p.life)).toInt().coerceIn(0, 255)
            paint.color = alpha(p.color, a)
            c.drawCircle(p.x, p.y, p.size, paint)
        }
        for (f in floats) {
            val a = (255 * (1f - f.t / 1.1f)).toInt().coerceIn(0, 255)
            drawText(c, f.text, f.x, f.y, 3.6f * u, alpha(f.color, a))
        }
        c.drawRect(0f, 0f, w, h, vignettePaint)
        if (hurtT > 0f) {
            paint.color = Color.argb((110 * hurtT / 0.45f).toInt().coerceIn(0, 255), 255, 0, 0)
            c.drawRect(0f, 0f, w, 3f * u, paint)
            c.drawRect(0f, h - 3f * u, w, h, paint)
            c.drawRect(0f, 0f, 3f * u, h, paint)
            c.drawRect(w - 3f * u, 0f, w, h, paint)
        }

        when (state) {
            State.PLAY -> {
                drawHud(c, bio)
                if (pickerOpen) drawPicker(c)
            }
            State.PAUSE -> { drawHud(c, bio); drawPause(c) }
            State.MENU -> drawMenu(c)
            State.SETTINGS -> drawSettings(c)
            State.ARMORY -> drawArmory(c)
            State.OVER -> { drawHud(c, bio); drawOver(c) }
            State.LAYOUT -> drawLayout(c)
            State.SCORES -> drawScores(c)
            State.ABOUT -> drawAbout(c)
        }
    }

    private fun drawCoin(c: Canvas, cn: Coin) {
        if (cn.x > w + 5f * u) return
        val sx = abs(cos(time * 4f + cn.x * 0.02f))
        val r = 1.8f * u
        paint.color = Color.argb(70, 255, 210, 0)
        c.drawCircle(cn.x, cn.y, r * 1.8f, paint)
        paint.color = Color.rgb(200, 140, 0)
        rect2.set(cn.x - r * max(0.2f, sx), cn.y - r, cn.x + r * max(0.2f, sx), cn.y + r)
        c.drawOval(rect2, paint)
        paint.color = Color.rgb(255, 214, 40)
        rect2.set(cn.x - r * max(0.15f, sx) * 0.8f, cn.y - r * 0.8f, cn.x + r * max(0.15f, sx) * 0.8f, cn.y + r * 0.8f)
        c.drawOval(rect2, paint)
    }

    private fun drawAbout(c: Canvas) {
        dim(c, 215)
        drawText(c, "Street Commando", w / 2f, h * 0.11f, 6f * u, Color.WHITE)
        drawText(c, tr("نسخه ", "Version ") + BuildConfigInfo.VERSION, w / 2f, h * 0.16f, 2.8f * u, NEON)
        val lines = if (lang == 0) listOf(
            "حریم خصوصی",
            "این بازی هیچ اطلاعات شخصی از شما جمع‌آوری یا ارسال نمی‌کند.",
            "به اینترنت، مخاطبین، موقعیت، دوربین یا میکروفون دسترسی ندارد.",
            "رکوردها و نام‌هایی که وارد می‌کنید فقط روی همین گوشی ذخیره می‌شوند",
            "و با حذف بازی پاک می‌شوند. تنها مجوز بازی «لرزش» است.",
            "",
            "منابع",
            "همه‌ی گرافیک‌ها، صداها و موسیقی داخل خود بازی ساخته شده‌اند",
            "و از هیچ اثر یا کتابخانه‌ی دیگری استفاده نشده است."
        ) else listOf(
            "Privacy",
            "This game does not collect or send any personal information.",
            "It has no access to the internet, contacts, location, camera or microphone.",
            "Records and names you enter are stored only on this phone",
            "and are deleted with the game. Its only permission is vibration.",
            "",
            "Credits",
            "All graphics, sounds and music are generated by the game itself;",
            "no third-party assets or libraries are used."
        )
        var y = h * 0.25f
        for ((i, l) in lines.withIndex()) {
            val head = i == 0 || i == 6
            drawText(c, l, w / 2f, y, if (head) 3.8f * u else 3f * u, if (head) Color.rgb(255, 210, 0) else Color.WHITE)
            y += if (head) 6f * u else 5f * u
        }
        rect.set(w / 2f - 18f * u, h - 14f * u, w / 2f + 18f * u, h - 5f * u)
        button(c, 71, rect, tr("بازگشت", "Back"), NEON, true)
    }

    private fun drawScores(c: Canvas) {
        dim(c, 200)
        drawText(c, tr("جدول رکوردها", "Leaderboard"), w / 2f, h * 0.12f, 6.5f * u, Color.WHITE)
        val tw = min(110f * u, w * 0.8f)
        val left = w / 2f - tw / 2f
        rect.set(left, h * 0.16f, left + tw, h * 0.16f + 62f * u)
        panel(c, rect, 3f * u, PANEL, Color.argb(120, 0, 229, 255))
        val rowH = 5.6f * u
        var y = h * 0.16f + 6f * u
        val rtl = lang == 0
        fun col(f: Float) = if (rtl) left + tw * (1f - f) else left + tw * f
        val al = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        drawText(c, "#", col(0.05f), y, 2.8f * u, NEON, al)
        drawText(c, tr("نام", "Name"), col(0.12f), y, 2.8f * u, NEON, al)
        drawText(c, tr("امتیاز", "Score"), col(0.45f), y, 2.8f * u, NEON, al)
        drawText(c, tr("مرحله", "Stage"), col(0.62f), y, 2.8f * u, NEON, al)
        drawText(c, tr("تاریخ", "Date"), col(0.74f), y, 2.8f * u, NEON, al)
        y += rowH
        if (scores.isEmpty()) {
            drawText(c, tr("هنوز رکوردی ثبت نشده", "No records yet"), w / 2f, y + 10f * u, 3.4f * u, Color.argb(200, 255, 255, 255))
        }
        for ((i, e) in scores.withIndex()) {
            val color = when {
                i == newRank -> Color.rgb(255, 210, 0)
                i == 0 -> Color.rgb(255, 230, 120)
                else -> Color.WHITE
            }
            drawText(c, (i + 1).toString(), col(0.05f), y, 3f * u, color, al)
            drawText(c, e.name, col(0.12f), y, 3f * u, color, al)
            drawText(c, e.score.toString(), col(0.45f), y, 3f * u, color, al)
            drawText(c, e.stage.toString(), col(0.62f), y, 3f * u, color, al)
            drawText(c, e.date, col(0.74f), y, 2.6f * u, Color.argb(200, 220, 230, 255), al)
            y += rowH
        }
        rect.set(w / 2f - 18f * u, h * 0.16f + 64f * u, w / 2f + 18f * u, h * 0.16f + 73f * u)
        button(c, 70, rect, tr("بازگشت", "Back"), NEON, true)
    }

    private fun drawPlatform(c: Canvas, p: Platform) {
        if (p.x > w + 10f * u || p.x + p.w < -10f * u) return
        paint.color = Color.argb(45, 0, 0, 0)
        rect2.set(p.x, groundY - 0.6f * u, p.x + p.w, groundY + 1f * u)
        c.drawOval(rect2, paint)
        // thruster glow
        val fl = 0.7f + 0.3f * sin(time * 30f + p.x)
        for (tx in floatArrayOf(p.x + 4f * u, p.x + p.w - 4f * u)) {
            paint.color = Color.argb((90 * fl).toInt(), 0, 229, 255)
            c.drawCircle(tx, p.top + 4f * u, 3f * u, paint)
            paint.color = Color.argb(200, 180, 250, 255)
            c.drawCircle(tx, p.top + 3.4f * u, 1f * u, paint)
        }
        box3d(c, p.x, p.top, p.w, p.top + 2.6f * u, Color.rgb(70, 82, 100), 2f * u)
        line.color = NEON
        line.strokeWidth = 0.4f * u
        c.drawLine(p.x, p.top + 0.2f * u, p.x + p.w, p.top + 0.2f * u, line)
        paint.color = Color.rgb(255, 200, 0)
        var sx = p.x + 1f * u
        while (sx < p.x + p.w - 2f * u) {
            c.drawRect(sx, p.top + 1.4f * u, sx + 1.5f * u, p.top + 2.2f * u, paint)
            sx += 3.5f * u
        }
    }

    private fun drawMine(c: Canvas, m: Mine) {
        val r = 3f * u
        val cx = m.x
        val cy = m.y - r
        if (m.plat == null) {
            paint.color = Color.argb(60, 0, 0, 0)
            rect2.set(cx - r, groundY - 0.5f * u, cx + r, groundY + 0.8f * u)
            c.drawOval(rect2, paint)
        }
        paint.color = Color.argb(80, 255, 40, 30)
        c.drawCircle(cx, cy, r * 1.7f, paint)
        line.color = Color.rgb(150, 20, 20)
        line.strokeWidth = 0.7f * u
        for (i in 0 until 8) {
            val a = m.rot + i * PI.toFloat() / 4f
            c.drawLine(cx + cos(a) * r * 0.8f, cy + sin(a) * r * 0.8f, cx + cos(a) * r * 1.35f, cy + sin(a) * r * 1.35f, line)
        }
        paint.color = Color.rgb(220, 30, 30)
        c.drawCircle(cx, cy, r, paint)
        paint.color = Color.rgb(255, 110, 100)
        c.drawCircle(cx - r * 0.35f, cy - r * 0.35f, r * 0.3f, paint)
        val blink = (time * 6f).toInt() % 2 == 0
        paint.color = if (blink) Color.rgb(255, 255, 120) else Color.rgb(90, 10, 10)
        c.drawCircle(cx + cos(m.rot) * r * 0.4f, cy + sin(m.rot) * r * 0.4f, 0.6f * u, paint)
    }

    private fun drawLayout(c: Canvas) {
        dim(c, 110)
        drawText(c, tr("آیکون‌ها رو بکش و جابه‌جا کن", "Drag the buttons to move them"), w / 2f, h * 0.12f, 4.6f * u, Color.WHITE)
        val layer = c.saveLayerAlpha(0f, 0f, w, h, (hudAlpha * 255).toInt())
        drawControls(c)
        c.restoreToCount(layer)
        for (ci in 0 until 4) {
            line.color = if (ci == dragCtrl) Color.rgb(255, 210, 0) else Color.argb(160, 255, 255, 255)
            line.strokeWidth = 0.3f * u
            c.drawCircle(posX(ci), posY(ci), btnR() + 2f * u, line)
        }
        val bw = 13f * u
        val bh = 8f * u
        val cy = h * 0.2f
        val labelW = 26f * u
        var x = w / 2f - (bw * 4 + labelW * 2 + 6f * u) / 2f
        rect.set(x, cy, x + bw, cy + bh); button(c, 60, rect, "−")
        x += bw
        drawText(c, tr("وضوح ", "Opacity ") + (hudAlpha * 100).toInt() + "%", x + labelW / 2f, cy + 5.4f * u, 3f * u, Color.WHITE)
        x += labelW
        rect.set(x, cy, x + bw, cy + bh); button(c, 61, rect, "+")
        x += bw + 6f * u
        rect.set(x, cy, x + bw, cy + bh); button(c, 62, rect, "−")
        x += bw
        drawText(c, tr("اندازه ", "Size ") + (hudScale * 100).toInt() + "%", x + labelW / 2f, cy + 5.4f * u, 3f * u, Color.WHITE)
        x += labelW
        rect.set(x, cy, x + bw, cy + bh); button(c, 63, rect, "+")
        val y2 = h * 0.33f
        rect.set(w / 2f - 37f * u, y2, w / 2f - 1f * u, y2 + 9f * u)
        button(c, 64, rect, tr("پیش‌فرض", "Reset"))
        rect.set(w / 2f + 1f * u, y2, w / 2f + 37f * u, y2 + 9f * u)
        button(c, 65, rect, tr("ذخیره", "Save"), NEON, true)
    }

    private fun drawShot(c: Canvas, s: Shot) {
        // small fiery red round
        val dir = if (s.vx > 0f) 1f else -1f
        paint.color = Color.argb(70, 255, 70, 20)
        c.drawCircle(s.x, s.y, 1.7f * u, paint)
        line.color = Color.rgb(230, 40, 20)
        line.strokeWidth = 1.0f * u
        c.drawLine(s.x - dir * 2.4f * u, s.y, s.x, s.y, line)
        line.color = Color.rgb(255, 150, 40)
        line.strokeWidth = 0.6f * u
        c.drawLine(s.x - dir * 1.4f * u, s.y, s.x, s.y, line)
        paint.color = Color.rgb(255, 240, 180)
        c.drawCircle(s.x, s.y, 0.3f * u, paint)
    }

    private fun drawSky(c: Canvas, bio: Biome) {
        if (shaderBiome != bio || shaderH != h) {
            skyPaint.shader = LinearGradient(0f, 0f, 0f, groundY, bio.skyTop, bio.skyBottom, Shader.TileMode.CLAMP)
            groundPaint.shader = LinearGradient(0f, groundY, 0f, h, bio.ground, bio.groundDark, Shader.TileMode.CLAMP)
            hazePaint.shader = LinearGradient(0f, groundY - 40f * u, 0f, groundY, alpha(bio.skyBottom, 0), alpha(bio.skyBottom, 150), Shader.TileMode.CLAMP)
            shaderBiome = bio
            shaderH = h
        }
        c.drawRect(-10f * u, -10f * u, w + 10f * u, groundY + 1f, skyPaint)
        val sx = w * 0.78f
        val sy = h * 0.18f
        paint.color = Color.argb(40, 255, 240, 200)
        c.drawCircle(sx, sy, 18f * u, paint)
        paint.color = Color.argb(70, 255, 240, 200)
        c.drawCircle(sx, sy, 10f * u, paint)
        paint.color = Color.rgb(255, 246, 220)
        c.drawCircle(sx, sy, 6f * u, paint)
        // clouds
        val cw = w * 0.45f
        for (k in 0 until 4) {
            var cx = (k * cw - farOff * 0.6f) % (cw * 4f)
            if (cx < -cw) cx += cw * 4f
            val cy = h * (0.1f + hash(k * 11) * 0.18f)
            paint.color = Color.argb(150, 255, 255, 255)
            rect2.set(cx, cy, cx + 22f * u, cy + 6f * u)
            c.drawOval(rect2, paint)
            rect2.set(cx + 5f * u, cy - 3.5f * u, cx + 16f * u, cy + 4f * u)
            c.drawOval(rect2, paint)
            paint.color = Color.argb(60, 160, 180, 210)
            rect2.set(cx + 2f * u, cy + 3f * u, cx + 20f * u, cy + 6.5f * u)
            c.drawOval(rect2, paint)
        }
    }

    private fun drawFar(c: Canvas, bio: Biome) {
        val spacing = 34f * u
        val start = floor(farOff / spacing).toInt()
        val count = (w / spacing).toInt() + 3
        for (k in -1 until count) {
            val idx = start + k
            val x = idx * spacing - farOff
            val r = hash(idx * 3 + 1)
            if (bio == Biome.CITY) {
                var bx = x
                for (j in 0 until 3) {
                    val bh = (26f + hash(idx * 7 + j) * 34f) * u
                    paint.color = bio.far
                    c.drawRect(bx, groundY - bh, bx + 10f * u, groundY, paint)
                    paint.color = shade(bio.far, 0.85f)
                    c.drawRect(bx + 7.5f * u, groundY - bh, bx + 10f * u, groundY, paint)
                    if (hash(idx * 7 + j + 50) > 0.7f) {
                        paint.color = bio.far
                        c.drawRect(bx + 4.6f * u, groundY - bh - 5f * u, bx + 5.2f * u, groundY - bh, paint)
                        paint.color = Color.rgb(255, 60, 60)
                        c.drawCircle(bx + 4.9f * u, groundY - bh - 5f * u, 0.5f * u, paint)
                    }
                    bx += 11f * u
                }
            } else {
                val peak = (20f + r * 24f) * u
                paint.color = bio.far
                path.reset()
                path.moveTo(x - spacing * 0.4f, groundY)
                path.lineTo(x + spacing * 0.5f, groundY - peak)
                path.lineTo(x + spacing * 1.4f, groundY)
                path.close()
                c.drawPath(path, paint)
                paint.color = shade(bio.far, 0.85f)
                path.reset()
                path.moveTo(x + spacing * 0.5f, groundY - peak)
                path.lineTo(x + spacing * 1.4f, groundY)
                path.lineTo(x + spacing * 0.7f, groundY)
                path.close()
                c.drawPath(path, paint)
                if (bio != Biome.DESERT && r > 0.5f) {
                    paint.color = Color.argb(220, 250, 250, 255)
                    path.reset()
                    path.moveTo(x + spacing * 0.5f, groundY - peak)
                    path.lineTo(x + spacing * 0.5f - peak * 0.18f, groundY - peak * 0.8f)
                    path.lineTo(x + spacing * 0.5f + peak * 0.2f, groundY - peak * 0.8f)
                    path.close()
                    c.drawPath(path, paint)
                }
            }
        }
        c.drawRect(-10f * u, groundY - 40f * u, w + 10f * u, groundY, hazePaint)
    }

    private val cityPalette = intArrayOf(
        Color.rgb(198, 182, 158), Color.rgb(156, 84, 66), Color.rgb(88, 112, 136),
        Color.rgb(222, 222, 214), Color.rgb(122, 126, 132), Color.rgb(176, 150, 120)
    )

    private fun drawMid(c: Canvas, bio: Biome) {
        val spacing = midSpacing(bio)
        val start = floor(midOff / spacing).toInt()
        val count = (w / spacing).toInt() + 3
        for (k in -1 until count) {
            val idx = start + k
            val x = idx * spacing - midOff
            when (bio) {
                Biome.CITY -> drawCityBuilding(c, idx, x, spacing)
                Biome.VILLAGE -> drawVillageItem(c, idx, x, spacing)
                Biome.DESERT -> drawDesertItem(c, idx, x, spacing)
                Biome.ROAD -> drawRoadItem(c, idx, x, spacing)
            }
        }
    }

    /** a 3D-looking box: front face, right side face and roof */
    private fun box3d(c: Canvas, x: Float, top: Float, bw: Float, bottom: Float, color: Int, depth: Float) {
        val dy = depth * 0.55f
        paint.color = shade(color, 0.62f)
        path.reset()
        path.moveTo(x + bw, bottom)
        path.lineTo(x + bw, top)
        path.lineTo(x + bw + depth, top - dy)
        path.lineTo(x + bw + depth, bottom - dy)
        path.close()
        c.drawPath(path, paint)
        paint.color = shade(color, 1.12f)
        path.reset()
        path.moveTo(x, top)
        path.lineTo(x + depth, top - dy)
        path.lineTo(x + bw + depth, top - dy)
        path.lineTo(x + bw, top)
        path.close()
        c.drawPath(path, paint)
        paint.color = color
        c.drawRect(x, top, x + bw, bottom, paint)
        c.drawRect(x, top, x + bw, bottom, shadePaint)
    }

    private fun drawWindow(c: Canvas, x: Float, y: Float, ww: Float, wh: Float, lit: Boolean, frame: Int, seed: Int) {
        paint.color = frame
        rect2.set(x - 0.35f * u, y - 0.35f * u, x + ww + 0.35f * u, y + wh + 0.35f * u)
        c.drawRect(rect2, paint)
        paint.color = if (lit) Color.rgb(255, 214, 130) else Color.rgb(54, 72, 96)
        c.drawRect(x, y, x + ww, y + wh, paint)
        if (lit) {
            paint.color = Color.argb(90, 255, 160, 80)
            c.drawRect(x, y, x + ww * 0.35f, y + wh, paint)
        } else {
            line.color = Color.argb(80, 255, 255, 255)
            line.strokeWidth = 0.3f * u
            c.drawLine(x + ww * 0.2f, y + wh * 0.8f, x + ww * 0.7f, y + wh * 0.15f, line)
        }
        paint.color = frame
        c.drawRect(x + ww / 2f - 0.15f * u, y, x + ww / 2f + 0.15f * u, y + wh, paint)
        paint.color = shade(frame, 0.8f)
        c.drawRect(x - 0.6f * u, y + wh + 0.35f * u, x + ww + 0.6f * u, y + wh + 0.9f * u, paint)
        if (hash(seed) > 0.85f) {
            // AC unit
            paint.color = Color.rgb(200, 200, 196)
            c.drawRect(x + ww * 0.1f, y + wh + 0.9f * u, x + ww * 0.9f, y + wh + 2.4f * u, paint)
            paint.color = Color.rgb(130, 130, 128)
            c.drawCircle(x + ww * 0.5f, y + wh + 1.65f * u, 0.5f * u, paint)
        }
    }

    private fun drawGirl(c: Canvas, wx: Float, wy: Float, ww: Float, wh: Float) {
        // lit window with a girl
        paint.color = Color.rgb(255, 226, 160)
        c.drawRect(wx, wy, wx + ww, wy + wh, paint)
        val cx = wx + ww / 2f
        val hy = wy + wh * 0.42f
        paint.color = Color.rgb(70, 40, 24)
        rect2.set(cx - 1.3f * u, hy - 1.3f * u, cx + 1.3f * u, hy + 2.4f * u)
        c.drawRoundRect(rect2, 1.2f * u, 1.2f * u, paint)
        paint.color = Color.rgb(240, 198, 160)
        c.drawCircle(cx, hy, 0.95f * u, paint)
        paint.color = if (girlHelp) Color.rgb(230, 60, 110) else Color.rgb(250, 110, 170)
        rect2.set(cx - 1.4f * u, hy + 1.1f * u, cx + 1.4f * u, wy + wh)
        c.drawRoundRect(rect2, 0.8f * u, 0.8f * u, paint)
        line.color = Color.rgb(240, 198, 160)
        line.strokeWidth = 0.45f * u
        val wave = sin(time * (if (girlHelp) 14f else 8f)) * 0.6f
        c.drawLine(cx + 1.2f * u, hy + 1.5f * u, cx + 1.2f * u + sin(-0.6f + wave) * 2.4f * u, hy + 1.5f * u - cos(-0.6f + wave) * 2.4f * u, line)
        if (girlHelp) {
            c.drawLine(cx - 1.2f * u, hy + 1.5f * u, cx - 1.2f * u - sin(-0.6f - wave) * 2.4f * u, hy + 1.5f * u - cos(-0.6f - wave) * 2.4f * u, line)
        }
        paint.color = Color.argb(140, 120, 70, 40)
        c.drawRect(wx, wy, wx + ww * 0.15f, wy + wh, paint)
        c.drawRect(wx + ww * 0.85f, wy, wx + ww, wy + wh, paint)
        // speech bubble
        val label = if (girlHelp) tr("کمک!", "Help!") else if (girlSaved) tr("مرسی!", "Thanks!") else tr("سلام!", "Hi!")
        text.textSize = 2.8f * u
        val tw = text.measureText(label) + 3f * u
        val bx = cx + 2f * u
        val by = wy - 5.5f * u
        rect2.set(bx, by, bx + tw, by + 4.4f * u)
        val bubble = if (girlHelp) Color.rgb(255, 70, 80) else Color.WHITE
        paint.color = bubble
        c.drawRoundRect(rect2, 1.8f * u, 1.8f * u, paint)
        path.reset()
        path.moveTo(bx + 1f * u, by + 4.2f * u)
        path.lineTo(bx + 0.4f * u, by + 6f * u)
        path.lineTo(bx + 2.6f * u, by + 4.2f * u)
        path.close()
        c.drawPath(path, paint)
        drawText(c, label, rect2.centerX(), by + 3.2f * u, 2.8f * u, if (girlHelp) Color.WHITE else Color.rgb(30, 30, 40))
    }

    private fun drawCityBuilding(c: Canvas, idx: Int, x: Float, spacing: Float) {
        val r = hash(idx)
        val bw = spacing * 0.78f
        val bh = (24f + r * 32f) * u
        val top = groundY - bh
        val col = cityPalette[(hash(idx * 5 + 2) * cityPalette.size).toInt().coerceIn(0, cityPalette.size - 1)]
        box3d(c, x, top, bw, groundY, col, 3.2f * u)
        // cornice
        paint.color = shade(col, 0.8f)
        c.drawRect(x - 0.5f * u, top, x + bw + 0.5f * u, top + 1f * u, paint)
        // roof props
        val rp = hash(idx * 13 + 4)
        if (rp > 0.6f) {
            paint.color = Color.rgb(120, 110, 100)
            c.drawRect(x + bw * 0.6f, top - 4f * u, x + bw * 0.85f, top - 0.6f * u, paint)
            paint.color = Color.rgb(90, 80, 70)
            c.drawRect(x + bw * 0.6f, top - 4.6f * u, x + bw * 0.85f, top - 4f * u, paint)
        } else if (rp > 0.3f) {
            line.color = Color.rgb(50, 50, 55)
            line.strokeWidth = 0.25f * u
            c.drawLine(x + bw * 0.3f, top, x + bw * 0.3f, top - 6f * u, line)
            c.drawLine(x + bw * 0.22f, top - 4.5f * u, x + bw * 0.38f, top - 4.5f * u, line)
        }
        val glass = col == cityPalette[2]
        val frame = if (glass) Color.rgb(60, 80, 100) else shade(col, 1.2f)
        val ww = 2.8f * u
        val wh = 3.4f * u
        val cols = max(1, ((bw - 2f * u) / 5f / u).toInt())
        val gap = (bw - cols * ww) / (cols + 1)
        var row = 0
        var wy = top + 2.5f * u
        val girlHere = idx == girlIdx && girlBiome == Biome.CITY
        while (wy < groundY - 10f * u) {
            for (col2 in 0 until cols) {
                val wx = x + gap + col2 * (ww + gap)
                if (girlHere && row == 1 && col2 == 0) {
                    paint.color = frame
                    c.drawRect(wx - 0.35f * u, wy - 0.35f * u, wx + ww + 0.35f * u, wy + wh + 0.35f * u, paint)
                    drawGirl(c, wx, wy, ww, wh)
                } else {
                    drawWindow(c, wx, wy, ww, wh, hash(idx * 97 + row * 13 + col2) > 0.72f, frame, idx * 31 + row * 7 + col2)
                }
            }
            wy += 5.6f * u
            row++
        }
        // ground floor shop
        val shopTop = groundY - 8f * u
        val awning = when ((hash(idx * 17) * 4).toInt()) {
            0 -> Color.rgb(200, 50, 50)
            1 -> Color.rgb(30, 130, 90)
            2 -> Color.rgb(40, 90, 170)
            else -> Color.rgb(220, 150, 30)
        }
        paint.color = Color.rgb(40, 54, 66)
        c.drawRect(x + 1f * u, shopTop + 2.5f * u, x + bw - 1f * u, groundY, paint)
        paint.color = Color.argb(120, 255, 230, 170)
        c.drawRect(x + 1.5f * u, shopTop + 3f * u, x + bw * 0.6f, groundY - 0.5f * u, paint)
        paint.color = Color.rgb(80, 60, 44)
        c.drawRect(x + bw * 0.68f, shopTop + 3f * u, x + bw * 0.86f, groundY, paint)
        // awning stripes
        val stripes = 6
        val sw = (bw - 1f * u) / stripes
        for (i in 0 until stripes) {
            paint.color = if (i % 2 == 0) awning else Color.rgb(245, 245, 240)
            path.reset()
            val ax = x + 0.5f * u + i * sw
            path.moveTo(ax, shopTop)
            path.lineTo(ax + sw, shopTop)
            path.lineTo(ax + sw + 0.6f * u, shopTop + 2.6f * u)
            path.lineTo(ax + 0.6f * u, shopTop + 2.6f * u)
            path.close()
            c.drawPath(path, paint)
        }
        // neon sign
        if (hash(idx * 23) > 0.5f) {
            val nc = if (hash(idx * 29) > 0.5f) NEON else Color.rgb(255, 60, 160)
            paint.color = alpha(nc, 60)
            rect2.set(x + bw * 0.15f, shopTop - 3.4f * u, x + bw * 0.6f, shopTop - 0.4f * u)
            c.drawRoundRect(rect2, 0.6f * u, 0.6f * u, paint)
            line.color = nc
            line.strokeWidth = 0.3f * u
            c.drawRoundRect(rect2, 0.6f * u, 0.6f * u, line)
        }
    }

    private fun drawTree(c: Canvas, x: Float, base: Float, s: Float) {
        val k = u * s
        paint.color = Color.rgb(90, 62, 38)
        c.drawRect(x - 0.7f * k, base - 9f * k, x + 0.7f * k, base, paint)
        paint.color = Color.rgb(40, 96, 46)
        c.drawCircle(x, base - 11f * k, 5f * k, paint)
        c.drawCircle(x - 3.4f * k, base - 9f * k, 3.4f * k, paint)
        c.drawCircle(x + 3.2f * k, base - 9.5f * k, 3.6f * k, paint)
        paint.color = Color.rgb(66, 140, 64)
        c.drawCircle(x - 1.2f * k, base - 12.5f * k, 3.4f * k, paint)
        paint.color = Color.rgb(110, 180, 90)
        c.drawCircle(x - 2.2f * k, base - 13.6f * k, 1.6f * k, paint)
    }

    private fun drawVillageItem(c: Canvas, idx: Int, x: Float, spacing: Float) {
        val r = hash(idx)
        if (r > 0.35f) {
            val hw = 17f * u
            val hh = (10f + hash(idx * 3) * 4f) * u
            val wall = when ((hash(idx * 9) * 3).toInt()) {
                0 -> Color.rgb(212, 172, 120)
                1 -> Color.rgb(196, 150, 104)
                else -> Color.rgb(226, 196, 150)
            }
            val top = groundY - hh
            box3d(c, x, top, hw, groundY, wall, 3f * u)
            // mud texture
            line.color = alpha(shade(wall, 0.8f), 120)
            line.strokeWidth = 0.2f * u
            var ly = top + 2f * u
            while (ly < groundY - 1f * u) {
                c.drawLine(x + 0.5f * u, ly, x + hw - 0.5f * u, ly, line)
                ly += 2.2f * u
            }
            if (hash(idx * 41) > 0.5f) {
                // gable roof with tiles
                paint.color = Color.rgb(166, 72, 50)
                path.reset()
                path.moveTo(x - 1.5f * u, top)
                path.lineTo(x + hw / 2f, top - 7f * u)
                path.lineTo(x + hw / 2f + 3f * u, top - 8.6f * u)
                path.lineTo(x + hw + 4.5f * u, top - 1.6f * u)
                path.lineTo(x + hw + 1.5f * u, top)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.rgb(196, 92, 64)
                path.reset()
                path.moveTo(x - 1.5f * u, top)
                path.lineTo(x + hw / 2f, top - 7f * u)
                path.lineTo(x + hw + 1.5f * u, top)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.rgb(120, 110, 100)
                c.drawRect(x + hw * 0.7f, top - 7f * u, x + hw * 0.8f, top - 3f * u, paint)
            } else {
                paint.color = shade(wall, 0.85f)
                c.drawRect(x - 0.4f * u, top - 1.2f * u, x + hw + 0.4f * u, top, paint)
            }
            // wooden door
            paint.color = Color.rgb(110, 70, 36)
            c.drawRect(x + hw * 0.42f, groundY - 6.5f * u, x + hw * 0.62f, groundY, paint)
            paint.color = Color.rgb(80, 50, 26)
            c.drawRect(x + hw * 0.52f - 0.1f * u, groundY - 6.5f * u, x + hw * 0.52f + 0.1f * u, groundY, paint)
            paint.color = Color.rgb(220, 190, 80)
            c.drawCircle(x + hw * 0.57f, groundY - 3.2f * u, 0.3f * u, paint)
            // windows
            val ww = 3f * u
            val wh = 3.4f * u
            val frame = Color.rgb(40, 110, 160)
            val wy = groundY - hh + 2.5f * u
            val wx1 = x + hw * 0.12f
            val wx2 = x + hw * 0.72f
            if (idx == girlIdx && girlBiome == Biome.VILLAGE) {
                paint.color = frame
                c.drawRect(wx1 - 0.35f * u, wy - 0.35f * u, wx1 + ww + 0.35f * u, wy + wh + 0.35f * u, paint)
                drawGirl(c, wx1, wy, ww, wh)
            } else {
                drawWindow(c, wx1, wy, ww, wh, hash(idx * 61) > 0.6f, frame, idx * 5)
            }
            drawWindow(c, wx2, wy, ww, wh, hash(idx * 67) > 0.6f, frame, idx * 7)
            // flower pots
            paint.color = Color.rgb(170, 80, 50)
            c.drawRect(wx2, wy + wh + 0.9f * u, wx2 + ww, wy + wh + 2f * u, paint)
            paint.color = Color.rgb(255, 80, 120)
            c.drawCircle(wx2 + 0.8f * u, wy + wh + 0.8f * u, 0.5f * u, paint)
            paint.color = Color.rgb(255, 210, 60)
            c.drawCircle(wx2 + 2.2f * u, wy + wh + 0.8f * u, 0.5f * u, paint)
        } else {
            drawTree(c, x + spacing * 0.4f, groundY, 1f + r)
        }
    }

    private fun drawPalm(c: Canvas, x: Float, base: Float) {
        line.color = Color.rgb(120, 86, 50)
        line.strokeWidth = 1.2f * u
        path.reset()
        path.moveTo(x, base)
        path.quadTo(x + 1f * u, base - 8f * u, x + 3f * u, base - 15f * u)
        line.style = Paint.Style.STROKE
        c.drawPath(path, line)
        val tx = x + 3f * u
        val ty = base - 15f * u
        line.color = Color.rgb(50, 120, 60)
        line.strokeWidth = 0.9f * u
        for (i in 0 until 6) {
            val a = -PI.toFloat() * (0.1f + i * 0.16f)
            path.reset()
            path.moveTo(tx, ty)
            path.quadTo(tx + cos(a) * 4f * u, ty + sin(a) * 4f * u - 1f * u, tx + cos(a) * 7f * u, ty + sin(a) * 3f * u + 2f * u)
            c.drawPath(path, line)
        }
    }

    private fun drawDesertItem(c: Canvas, idx: Int, x: Float, spacing: Float) {
        val r = hash(idx)
        paint.color = Biome.DESERT.mid
        rect.set(x - spacing * 0.2f, groundY - 10f * u - r * 8f * u, x + spacing * 1.2f, groundY + 10f * u)
        c.drawOval(rect, paint)
        paint.color = Color.argb(60, 120, 60, 20)
        rect.set(x + spacing * 0.5f, groundY - 6f * u - r * 6f * u, x + spacing * 1.2f, groundY + 10f * u)
        c.drawOval(rect, paint)
        when {
            r > 0.7f -> drawPalm(c, x + spacing * 0.5f, groundY)
            r > 0.45f -> {
                paint.color = Color.rgb(64, 124, 70)
                val cx = x + spacing * 0.5f
                rect.set(cx - 1.2f * u, groundY - 11f * u, cx + 1.2f * u, groundY)
                c.drawRoundRect(rect, u, u, paint)
                rect.set(cx - 4f * u, groundY - 8f * u, cx - 2.6f * u, groundY - 4f * u)
                c.drawRoundRect(rect, u, u, paint)
                c.drawRect(cx - 4f * u, groundY - 5f * u, cx, groundY - 3.8f * u, paint)
            }
            r > 0.3f -> {
                // ruined arch
                paint.color = Color.rgb(190, 150, 100)
                c.drawRect(x, groundY - 12f * u, x + 3f * u, groundY, paint)
                c.drawRect(x + 9f * u, groundY - 9f * u, x + 12f * u, groundY, paint)
                rect.set(x, groundY - 16f * u, x + 12f * u, groundY - 8f * u)
                line.color = Color.rgb(190, 150, 100)
                line.strokeWidth = 2.2f * u
                c.drawArc(rect, 180f, 120f, false, line)
            }
        }
    }

    private fun drawRoadItem(c: Canvas, idx: Int, x: Float, spacing: Float) {
        val r = hash(idx)
        paint.color = Color.rgb(80, 70, 60)
        c.drawRect(x, groundY - 30f * u, x + 1f * u, groundY, paint)
        c.drawRect(x - 3f * u, groundY - 28f * u, x + 4f * u, groundY - 27f * u, paint)
        line.color = Color.rgb(30, 30, 30)
        line.strokeWidth = 0.25f * u
        c.drawLine(x + 4f * u, groundY - 27.5f * u, x + spacing - 3f * u, groundY - 25.5f * u, line)
        if (r > 0.6f) {
            // billboard
            val bx = x + 8f * u
            paint.color = Color.rgb(70, 70, 76)
            c.drawRect(bx + 6f * u, groundY - 16f * u, bx + 7.2f * u, groundY, paint)
            rect.set(bx - 2f * u, groundY - 27f * u, bx + 16f * u, groundY - 16f * u)
            panel(c, rect, 0.8f * u, Color.rgb(16, 22, 34), NEON)
            drawText(c, "STREET", rect.centerX(), rect.centerY() - 0.6f * u, 2.4f * u, Color.WHITE)
            drawText(c, "COMMANDO", rect.centerX(), rect.centerY() + 2.6f * u, 2.4f * u, NEON)
        } else if (r > 0.3f) {
            paint.color = Color.rgb(20, 120, 70)
            rect.set(x + 8f * u, groundY - 22f * u, x + 20f * u, groundY - 15f * u)
            c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
            line.color = Color.WHITE
            line.strokeWidth = 0.2f * u
            c.drawRoundRect(rect, 0.6f * u, 0.6f * u, line)
            drawText(c, "→", rect.centerX(), rect.centerY() + 1.2f * u, 3.4f * u, Color.WHITE)
            paint.color = Color.rgb(90, 90, 90)
            c.drawRect(x + 13.5f * u, groundY - 15f * u, x + 14.5f * u, groundY, paint)
        }
    }

    private fun drawGround(c: Canvas, bio: Biome) {
        c.drawRect(-10f * u, groundY, w + 10f * u, h + 10f * u, groundPaint)
        when (bio) {
            Biome.CITY -> {
                // sidewalk with perspective tiles
                paint.color = Color.rgb(160, 158, 152)
                c.drawRect(-10f * u, groundY, w + 10f * u, groundY + 5f * u, paint)
                line.color = Color.rgb(128, 126, 120)
                line.strokeWidth = 0.2f * u
                val sp = 6f * u
                var tx = -(nearOff % sp) - sp
                while (tx < w + sp) {
                    c.drawLine(tx, groundY, tx - 1.6f * u, groundY + 5f * u, line)
                    tx += sp
                }
                c.drawLine(0f, groundY + 2.5f * u, w, groundY + 2.5f * u, line)
                paint.color = Color.rgb(118, 118, 116)
                c.drawRect(-10f * u, groundY + 5f * u, w + 10f * u, groundY + 6.4f * u, paint)
                paint.color = Color.rgb(190, 190, 186)
                c.drawRect(-10f * u, groundY + 5f * u, w + 10f * u, groundY + 5.4f * u, paint)
                laneDashes(c, groundY + 12.5f * u, Color.rgb(240, 240, 235))
            }
            Biome.ROAD -> {
                paint.color = Color.rgb(120, 110, 96)
                c.drawRect(-10f * u, groundY, w + 10f * u, groundY + 3f * u, paint)
                paint.color = Color.rgb(235, 235, 230)
                c.drawRect(-10f * u, groundY + 3f * u, w + 10f * u, groundY + 3.6f * u, paint)
                laneDashes(c, groundY + 11f * u, Color.rgb(250, 200, 40))
            }
            Biome.VILLAGE -> {
                paint.color = Color.rgb(156, 122, 82)
                c.drawRect(-10f * u, groundY, w + 10f * u, groundY + 5f * u, paint)
                val sp = 7f * u
                val start = floor(nearOff / sp).toInt()
                for (k in 0..(w / sp).toInt() + 1) {
                    val idx = start + k
                    val x = idx * sp - nearOff
                    val r = hash(idx * 7)
                    paint.color = Color.rgb(126, 98, 66)
                    rect2.set(x, groundY + (1f + r * 3f) * u, x + (1f + r) * u, groundY + (1.6f + r * 3f) * u)
                    c.drawOval(rect2, paint)
                    paint.color = Color.rgb(70, 120, 50)
                    line.color = Color.rgb(70, 130, 50)
                    line.strokeWidth = 0.3f * u
                    val gy = groundY + (7f + r * 10f) * u
                    c.drawLine(x, gy, x - 0.5f * u, gy - 1.5f * u, line)
                    c.drawLine(x, gy, x + 0.6f * u, gy - 1.7f * u, line)
                }
            }
            Biome.DESERT -> {
                line.color = alpha(bio.groundDark, 140)
                line.strokeWidth = 0.25f * u
                val sp = 11f * u
                val start = floor(nearOff / sp).toInt()
                for (k in 0..(w / sp).toInt() + 1) {
                    val idx = start + k
                    val x = idx * sp - nearOff
                    val r = hash(idx * 5)
                    val yy = groundY + (3f + r * 12f) * u
                    rect2.set(x, yy - 1f * u, x + 8f * u, yy + 1f * u)
                    c.drawArc(rect2, 200f, 140f, false, line)
                }
            }
        }
        paint.color = Color.argb(60, 255, 255, 255)
        c.drawRect(-10f * u, groundY, w + 10f * u, groundY + 0.3f * u, paint)
    }

    private fun laneDashes(c: Canvas, y: Float, color: Int) {
        paint.color = color
        val sp = 16f * u
        var x = -(nearOff % sp)
        while (x < w) {
            path.reset()
            path.moveTo(x, y)
            path.lineTo(x + 8f * u, y)
            path.lineTo(x + 7.4f * u, y + 1f * u)
            path.lineTo(x - 0.6f * u, y + 1f * u)
            path.close()
            c.drawPath(path, paint)
            x += sp
        }
    }

    private fun drawNearProps(c: Canvas, bio: Biome) {
        val sp = 46f * u
        val start = floor(nearOff / sp).toInt()
        for (k in -1..(w / sp).toInt() + 1) {
            val idx = start + k
            val x = idx * sp - nearOff
            when (bio) {
                Biome.CITY -> {
                    // street lamp
                    paint.color = Color.argb(50, 0, 0, 0)
                    rect2.set(x - 2f * u, groundY - 0.4f * u, x + 2f * u, groundY + 0.6f * u)
                    c.drawOval(rect2, paint)
                    paint.color = Color.rgb(40, 44, 50)
                    c.drawRect(x - 0.45f * u, groundY - 26f * u, x + 0.45f * u, groundY, paint)
                    c.drawRect(x - 0.45f * u, groundY - 26f * u, x + 4.5f * u, groundY - 25.3f * u, paint)
                    rect2.set(x + 3f * u, groundY - 25.6f * u, x + 6.4f * u, groundY - 24f * u)
                    c.drawRoundRect(rect2, 0.5f * u, 0.5f * u, paint)
                    paint.color = Color.argb(70, 255, 230, 160)
                    c.drawCircle(x + 4.7f * u, groundY - 23.5f * u, 4f * u, paint)
                    paint.color = Color.rgb(255, 240, 190)
                    c.drawRect(x + 3.4f * u, groundY - 24.2f * u, x + 6f * u, groundY - 23.7f * u, paint)
                    if (hash(idx * 3) > 0.5f) {
                        // planter tree
                        val tx = x + sp * 0.5f
                        paint.color = Color.rgb(110, 110, 108)
                        c.drawRect(tx - 3f * u, groundY - 3f * u, tx + 3f * u, groundY, paint)
                        drawTree(c, tx, groundY - 3f * u, 0.8f)
                    }
                }
                Biome.VILLAGE -> {
                    paint.color = Color.rgb(130, 96, 60)
                    for (j in 0 until 4) {
                        c.drawRect(x + j * 3f * u, groundY - 5f * u, x + j * 3f * u + 0.7f * u, groundY, paint)
                    }
                    c.drawRect(x, groundY - 4.2f * u, x + 9.7f * u, groundY - 3.6f * u, paint)
                    c.drawRect(x, groundY - 2.2f * u, x + 9.7f * u, groundY - 1.6f * u, paint)
                    paint.color = Color.rgb(60, 120, 50)
                    c.drawCircle(x + sp * 0.6f, groundY - 1.5f * u, 2.5f * u, paint)
                    c.drawCircle(x + sp * 0.6f + 2.4f * u, groundY - 1.2f * u, 2f * u, paint)
                }
                Biome.DESERT -> {
                    paint.color = Color.rgb(150, 116, 76)
                    rect2.set(x, groundY - 2.6f * u, x + 5f * u, groundY + 0.4f * u)
                    c.drawOval(rect2, paint)
                    paint.color = Color.rgb(180, 146, 100)
                    rect2.set(x + 0.6f * u, groundY - 2.4f * u, x + 3f * u, groundY - 1f * u)
                    c.drawOval(rect2, paint)
                }
                Biome.ROAD -> {
                    paint.color = Color.rgb(230, 230, 226)
                    c.drawRect(x, groundY - 4f * u, x + 0.8f * u, groundY, paint)
                    paint.color = Color.rgb(230, 40, 40)
                    c.drawRect(x, groundY - 3.6f * u, x + 0.8f * u, groundY - 2.8f * u, paint)
                }
            }
        }
    }

    private fun shadow(c: Canvas, x: Float, halfW: Float, height: Float) {
        val a = (70 * (1f - min(1f, height / (40f * u)))).toInt()
        paint.color = Color.argb(max(15, a), 0, 0, 0)
        rect2.set(x - halfW, groundY - 0.6f * u, x + halfW, groundY + 0.9f * u)
        c.drawOval(rect2, paint)
    }

    private fun outline(c: Canvas, r: RectF, radius: Float, a: Int) {
        line.color = Color.argb(a * 220 / 255, 0, 0, 0)
        line.strokeWidth = 0.45f * u
        c.drawRoundRect(r, radius, radius, line)
    }

    private fun drawObstacle(c: Canvas, o: Obstacle) {
        if (o.x > w + 20f * u || o.x < -20f * u) return
        val alphaV = if (o.hit && o.kind != 4) 130 else 255
        val top = groundY - o.h
        shadow(c, o.x + o.w / 2f, o.w * 0.7f, 0f)
        rect.set(o.x, top, o.x + o.w, groundY)
        when (o.kind) {
            0 -> {
                // explosive barrel: bright red with yellow hazard bands
                paint.color = Color.argb(alphaV, 235, 20, 20)
                c.drawRoundRect(rect, u, u, paint)
                paint.color = Color.argb(alphaV, 255, 110, 90)
                c.drawRect(o.x + o.w * 0.15f, top + 0.5f * u, o.x + o.w * 0.3f, groundY - 0.5f * u, paint)
                paint.color = Color.argb(alphaV, 255, 220, 0)
                c.drawRect(o.x, top + o.h * 0.22f, o.x + o.w, top + o.h * 0.32f, paint)
                c.drawRect(o.x, top + o.h * 0.68f, o.x + o.w, top + o.h * 0.78f, paint)
                drawText(c, "☢", o.x + o.w / 2f, top + o.h * 0.6f, 2.6f * u, Color.argb(alphaV, 20, 20, 20))
                outline(c, rect, u, alphaV)
            }
            1 -> {
                // bright orange crate
                box3d(c, o.x, top, o.w, groundY, Color.rgb(255, 140, 0), 1.6f * u)
                line.color = Color.argb(alphaV, 140, 60, 0)
                line.strokeWidth = 0.6f * u
                c.drawLine(o.x, top, o.x + o.w, groundY, line)
                c.drawLine(o.x + o.w, top, o.x, groundY, line)
                outline(c, rect, 0f, alphaV)
            }
            2 -> {
                // yellow/black hazard barrier
                paint.color = Color.argb(alphaV, 255, 205, 0)
                path.reset()
                path.moveTo(o.x, groundY)
                path.lineTo(o.x + o.w * 0.15f, top)
                path.lineTo(o.x + o.w * 0.85f, top)
                path.lineTo(o.x + o.w, groundY)
                path.close()
                c.drawPath(path, paint)
                c.save()
                c.clipPath(path)
                paint.color = Color.argb(alphaV, 20, 20, 20)
                var sx = o.x - o.h
                while (sx < o.x + o.w) {
                    val p2 = Path()
                    p2.moveTo(sx, groundY); p2.lineTo(sx + 1.6f * u, groundY)
                    p2.lineTo(sx + 1.6f * u + o.h, top); p2.lineTo(sx + o.h, top); p2.close()
                    c.drawPath(p2, paint)
                    sx += 3.6f * u
                }
                c.restore()
                line.color = Color.argb(alphaV, 0, 0, 0)
                line.strokeWidth = 0.45f * u
                c.drawPath(path, line)
                paint.color = Color.argb(if ((time * 4f).toInt() % 2 == 0) 255 else 90, 255, 60, 40)
                c.drawCircle(o.x + o.w / 2f, top - 0.8f * u, 0.8f * u, paint)
            }
            3 -> {
                // tire stack painted white/red
                val th = o.h / 3f
                for (i in 0 until 3) {
                    rect.set(o.x, groundY - (i + 1) * th, o.x + o.w, groundY - i * th + 0.3f * u)
                    paint.color = Color.argb(alphaV, 22, 22, 24)
                    c.drawOval(rect, paint)
                    paint.color = if (i % 2 == 0) Color.argb(alphaV, 245, 245, 245) else Color.argb(alphaV, 230, 30, 40)
                    rect2.set(o.x + 0.8f * u, rect.top + th * 0.3f, o.x + o.w - 0.8f * u, rect.bottom - th * 0.3f)
                    c.drawRect(rect2, paint)
                    line.color = Color.argb(alphaV, 0, 0, 0)
                    line.strokeWidth = 0.35f * u
                    c.drawOval(rect, line)
                }
            }
            5 -> {
                // long barbed-wire fence: use the floating platform above it
                paint.color = Color.argb(alphaV, 230, 40, 40)
                var px = o.x
                while (px <= o.x + o.w) {
                    c.drawRect(px - 0.4f * u, top, px + 0.4f * u, groundY, paint)
                    px += 6f * u
                }
                line.color = Color.argb(alphaV, 240, 240, 245)
                line.strokeWidth = 0.35f * u
                for (row in 0 until 3) {
                    val yy = top + 0.8f * u + row * 2f * u
                    path.reset()
                    path.moveTo(o.x, yy)
                    var zx = o.x
                    var up = true
                    while (zx < o.x + o.w) {
                        zx += 1.5f * u
                        path.lineTo(min(zx, o.x + o.w), yy + if (up) -0.6f * u else 0.6f * u)
                        up = !up
                    }
                    c.drawPath(path, line)
                }
                paint.color = Color.argb(alphaV, 230, 40, 40)
                var sx = o.x + 3f * u
                while (sx < o.x + o.w) {
                    c.drawRect(sx, top + 2.4f * u, sx + 1.6f * u, top + 3.4f * u, paint)
                    sx += 12f * u
                }
            }
            else -> {
                path.reset()
                path.moveTo(o.x, groundY)
                path.lineTo(o.x + o.w, top)
                path.lineTo(o.x + o.w, groundY)
                path.close()
                paint.color = Color.rgb(40, 44, 52)
                c.drawPath(path, paint)
                line.color = Color.rgb(255, 210, 0)
                line.strokeWidth = 0.7f * u
                c.drawLine(o.x, groundY, o.x + o.w, top, line)
                line.color = NEON
                line.strokeWidth = 0.4f * u
                c.drawLine(o.x + o.w, top, o.x + o.w, groundY, line)
                arrowIcon(c, o.x + o.w * 0.68f, groundY - o.h * 0.38f, 1.3f * u, true, Color.rgb(255, 210, 0))
            }
        }
    }

    private fun drawPickup(c: Canvas, p: Pickup) {
        if (p.x > w + 25f * u) return
        val bob = if (p.kind == P_VEHICLE) 0f else sin(time * 5f + p.x) * 1f * u
        if (p.kind == P_VEHICLE) {
            val t = p.vtype ?: return
            shadow(c, p.x, 9f * u, 0f)
            paint.color = Color.argb(50, 0, 229, 255)
            c.drawCircle(p.x, groundY - 7f * u + bob, 12f * u, paint)
            drawVehicle(c, t, p.x, groundY + bob)
            text.textSize = 3f * u
            val tw = text.measureText(t.title()) + 3f * u
            rect.set(p.x - tw / 2f, groundY - 21f * u + bob, p.x + tw / 2f, groundY - 16.5f * u + bob)
            panel(c, rect, 2f * u, PANEL, NEON)
            drawText(c, t.title(), p.x, groundY - 17.7f * u + bob, 3f * u, Color.WHITE)
            return
        }
        val cy = groundY - 5f * u + bob
        val accent = when (p.kind) {
            P_AMMO -> Color.rgb(255, 200, 40)
            P_GRENADE -> Color.rgb(110, 255, 140)
            else -> Color.rgb(255, 70, 90)
        }
        shadow(c, p.x, 3f * u, 5f * u)
        paint.color = alpha(accent, 60)
        c.drawCircle(p.x, cy, 6f * u, paint)
        rect.set(p.x - 3.5f * u, cy - 3.5f * u, p.x + 3.5f * u, cy + 3.5f * u)
        panel(c, rect, 1.2f * u, Color.rgb(20, 26, 34), accent)
        paint.color = accent
        when (p.kind) {
            P_AMMO -> for (i in -1..1) {
                rect.set(p.x + i * 1.6f * u - 0.5f * u, cy - 2f * u, p.x + i * 1.6f * u + 0.5f * u, cy + 2f * u)
                c.drawRoundRect(rect, 0.4f * u, 0.4f * u, paint)
            }
            P_GRENADE -> grenadeIcon(c, p.x, cy, 2f * u, accent)
            else -> heart(c, p.x, cy, 1.8f * u, accent)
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
                line.strokeWidth = 0.8f * u
                c.drawCircle(x - 4.5f * u, y - 3f * u, 3f * u, line)
                c.drawCircle(x + 4.5f * u, y - 3f * u, 3f * u, line)
                line.color = Color.rgb(140, 140, 140)
                line.strokeWidth = 0.15f * u
                for (i in 0 until 4) {
                    val a = time * 10f + i * PI.toFloat() / 4f
                    c.drawLine(x - 4.5f * u - cos(a) * 2.6f * u, y - 3f * u - sin(a) * 2.6f * u, x - 4.5f * u + cos(a) * 2.6f * u, y - 3f * u + sin(a) * 2.6f * u, line)
                    c.drawLine(x + 4.5f * u - cos(a) * 2.6f * u, y - 3f * u - sin(a) * 2.6f * u, x + 4.5f * u + cos(a) * 2.6f * u, y - 3f * u + sin(a) * 2.6f * u, line)
                }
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
                paint.color = Color.rgb(170, 170, 176)
                c.drawCircle(x - 5f * u, y - 3.2f * u, 1.3f * u, paint)
                c.drawCircle(x + 5f * u, y - 3.2f * u, 1.3f * u, paint)
                paint.color = Color.rgb(60, 60, 64)
                c.drawRect(x - 3f * u, y - 5f * u, x + 2f * u, y - 2.5f * u, paint)
                paint.color = t.color
                path.reset()
                path.moveTo(x - 6.5f * u, y - 5f * u)
                path.lineTo(x - 3f * u, y - 8.5f * u)
                path.lineTo(x + 3f * u, y - 8.8f * u)
                path.lineTo(x + 6f * u, y - 5.5f * u)
                path.close()
                c.drawPath(path, paint)
                paint.color = Color.argb(90, 255, 255, 255)
                c.drawRect(x - 2.5f * u, y - 8.3f * u, x + 2.5f * u, y - 7.8f * u, paint)
                paint.color = Color.rgb(30, 30, 34)
                rect.set(x - 4.5f * u, y - 9.3f * u, x + 0.5f * u, y - 7.9f * u)
                c.drawRoundRect(rect, 0.6f * u, 0.6f * u, paint)
                line.color = Color.rgb(60, 60, 60)
                line.strokeWidth = 0.7f * u
                c.drawLine(x + 3.5f * u, y - 7.5f * u, x + 5.5f * u, y - 10.5f * u, line)
                paint.color = NEON
                c.drawRect(x + 5.4f * u, y - 7f * u, x + 6.4f * u, y - 6f * u, paint)
                paint.color = Color.argb(60, 0, 229, 255)
                c.drawCircle(x + 6f * u, y - 6.5f * u, 2f * u, paint)
            }
            VType.CAR -> {
                box3d(c, x - 10f * u, y - 10f * u, 20f * u, y - 3f * u, t.color, 1.8f * u)
                paint.color = shade(t.color, 0.8f)
                c.drawRect(x - 7f * u, y - 14f * u, x + 3f * u, y - 10f * u, paint)
                paint.color = Color.rgb(150, 210, 235)
                c.drawRect(x + 3f * u, y - 14f * u, x + 4.5f * u, y - 10f * u, paint)
                paint.color = Color.rgb(30, 34, 30)
                c.drawRect(x - 7.6f * u, y - 14.4f * u, x + 3.6f * u, y - 13.8f * u, paint)
                paint.color = Color.rgb(18, 18, 18)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 3.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 3.2f * u, paint)
                paint.color = Color.rgb(140, 140, 140)
                c.drawCircle(x - 6f * u, y - 3.2f * u, 1.2f * u, paint)
                c.drawCircle(x + 6f * u, y - 3.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(255, 240, 150)
                c.drawRect(x + 9f * u, y - 9f * u, x + 10.2f * u, y - 7.5f * u, paint)
                paint.color = Color.argb(60, 255, 240, 150)
                c.drawCircle(x + 11f * u, y - 8.2f * u, 3f * u, paint)
                paint.color = Color.rgb(30, 30, 30)
                c.drawRect(x - 10.5f * u, y - 6f * u, x + 10.5f * u, y - 5f * u, paint)
            }
        }
    }

    /**
     * Modern commando. mode: 0 stand, 1 run, 2 crouch, 3 sitting (riding)
     */
    private fun drawCommando(
        c: Canvas, x: Float, feet: Float, s: Float, dir: Float, enemy: Boolean, boss: Boolean,
        phase: Float, mode: Int, gunLen: Float, flashWhite: Boolean, gunLevel: Boolean
    ) {
        val k = u * s
        val suit = when {
            flashWhite -> Color.WHITE
            boss -> Color.rgb(132, 52, 186)
            enemy -> Color.rgb(40, 96, 210)
            else -> Color.rgb(214, 30, 38)
        }
        val suitDark = when {
            boss -> Color.rgb(90, 32, 130)
            enemy -> Color.rgb(26, 62, 146)
            else -> Color.rgb(146, 18, 24)
        }
        val vest = when {
            boss -> Color.rgb(52, 22, 74)
            enemy -> Color.rgb(20, 40, 98)
            else -> Color.rgb(96, 22, 28)
        }
        val accent = if (enemy) Color.rgb(255, 60, 60) else NEON
        val helmetC = when {
            boss -> Color.rgb(44, 16, 64)
            enemy -> Color.rgb(30, 68, 156)
            else -> Color.rgb(160, 22, 30)
        }

        val running = mode == 1
        val bob = if (running) abs(sin(phase)) * 0.7f * k else 0f
        val lean = if (running) 0.22f else if (mode == 2) 0.1f else 0.04f
        val drop = if (mode == 2) 4.8f * k else 0f
        val hipX = x
        val hipY = if (mode == 3) feet - 0.5f * k else feet - 6.9f * k + drop - bob
        val legL = 3.5f * k

        line.strokeWidth = 1.7f * k
        fun leg(p: Float, back: Boolean) {
            line.color = if (back) suitDark else suit
            line.strokeWidth = 1.7f * k
            val kx: Float
            val ky: Float
            val fx: Float
            val fy: Float
            when (mode) {
                1 -> {
                    val a1 = sin(p) * 0.65f
                    val bend = 0.25f + max(0f, sin(p + 1.7f)) * 1.1f
                    val a2 = a1 - bend
                    kx = hipX + dir * sin(a1) * legL
                    ky = hipY + cos(a1) * legL
                    fx = kx + dir * sin(a2) * legL
                    fy = ky + cos(a2) * legL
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
                    kx = hipX + dir * off * 0.5f * k; ky = hipY + legL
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

        val shX = hipX + dir * sin(lean) * 6f * k
        val shY = hipY - cos(lean) * 6f * k
        line.color = suitDark
        line.strokeWidth = 2.6f * k
        c.drawLine(hipX - dir * 2.2f * k, hipY - 1.6f * k, shX - dir * 2.4f * k, shY + 0.8f * k, line)
        line.color = suit
        line.strokeWidth = 4.4f * k
        c.drawLine(hipX, hipY, shX, shY, line)
        line.color = vest
        line.strokeWidth = 4.8f * k
        c.drawLine(hipX + (shX - hipX) * 0.25f, hipY + (shY - hipY) * 0.25f, hipX + (shX - hipX) * 0.85f, hipY + (shY - hipY) * 0.85f, line)
        line.color = Color.argb(50, 255, 255, 255)
        line.strokeWidth = 0.8f * k
        c.drawLine(hipX + dir * 1.6f * k + (shX - hipX) * 0.3f, hipY + (shY - hipY) * 0.3f, hipX + dir * 1.6f * k + (shX - hipX) * 0.8f, hipY + (shY - hipY) * 0.8f, line)
        paint.color = suitDark
        for (i in 0 until 3) {
            val t = 0.3f + i * 0.17f
            val px = hipX + (shX - hipX) * t + dir * 1.9f * k
            val pY = hipY + (shY - hipY) * t
            rect.set(px - 0.7f * k, pY - 0.6f * k, px + 0.7f * k, pY + 0.6f * k)
            c.drawRoundRect(rect, 0.25f * k, 0.25f * k, paint)
        }
        paint.color = Color.rgb(14, 14, 16)
        c.drawCircle(hipX, hipY, 1.3f * k, paint)
        paint.color = accent
        c.drawCircle(shX - dir * 0.4f * k, shY + 1.4f * k, 0.45f * k, paint)

        leg(phase, false)

        val hx = shX + dir * 0.6f * k
        val hy = shY - 2.4f * k
        paint.color = if (enemy) Color.rgb(196, 170, 130) else Color.rgb(24, 24, 28)
        c.drawCircle(hx, hy, 1.85f * k, paint)
        paint.color = accent
        rect.set(hx + (if (dir > 0) 0.2f else -2.1f) * k, hy - 0.8f * k, hx + (if (dir > 0) 2.1f else -0.2f) * k, hy + 0.1f * k)
        c.drawRoundRect(rect, 0.4f * k, 0.4f * k, paint)
        paint.color = helmetC
        rect.set(hx - 2.35f * k, hy - 2.6f * k, hx + 2.35f * k, hy + 1.4f * k)
        c.drawArc(rect, 180f, 180f, true, paint)
        c.drawRect(hx - 2.4f * k, hy - 0.8f * k, hx + 2.4f * k, hy - 0.4f * k, paint)
        paint.color = Color.argb(50, 255, 255, 255)
        rect.set(hx - 1.6f * k, hy - 2.3f * k, hx + 0.4f * k, hy - 1.4f * k)
        c.drawOval(rect, paint)
        if (!enemy || boss) {
            paint.color = Color.rgb(18, 18, 20)
            rect.set(hx + dir * 1.2f * k - 0.7f * k, hy - 2.9f * k, hx + dir * 1.2f * k + 0.7f * k, hy - 1.6f * k)
            c.drawRoundRect(rect, 0.3f * k, 0.3f * k, paint)
            line.color = Color.rgb(18, 18, 20)
            line.strokeWidth = 0.25f * k
            c.drawLine(hx - dir * 1.8f * k, hy - 1.4f * k, hx - dir * 3f * k, hy - 5f * k, line)
        }

        // weapon (level when firing, low-ready when running)
        val gx = shX + dir * 0.9f * k
        val gy = shY + 2.4f * k
        var ddx = dir
        var ddy = if (running && !gunLevel) 0.22f else 0f
        val len = sqrt(ddx * ddx + ddy * ddy)
        ddx /= len; ddy /= len
        val ex = gx + ddx * gunLen * k
        val ey = gy + ddy * gunLen * k
        line.color = Color.rgb(20, 20, 22)
        line.strokeWidth = 1.7f * k
        c.drawLine(gx - ddx * 2.6f * k, gy - ddy * 2.6f * k, gx + ddx * 3.2f * k, gy + ddy * 3.2f * k, line)
        line.strokeWidth = 0.75f * k
        c.drawLine(gx, gy, ex, ey, line)
        line.strokeWidth = 0.9f * k
        c.drawLine(gx + ddx * 1f * k, gy + ddy * 1f * k, gx + ddx * 1.4f * k, gy + ddy * 1.4f * k + 2f * k, line)
        line.strokeWidth = 0.7f * k
        c.drawLine(gx + ddx * 0.6f * k, gy + ddy * 0.6f * k - 1.1f * k, gx + ddx * 3f * k, gy + ddy * 3f * k - 1.1f * k, line)
        line.color = suit
        line.strokeWidth = 1.3f * k
        c.drawLine(shX, shY + 0.4f * k, gx + ddx * 0.6f * k, gy + ddy * 0.6f * k + 0.4f * k, line)
        c.drawLine(shX + dir * 0.4f * k, shY + 0.6f * k, gx + ddx * 3.6f * k, gy + ddy * 3.6f * k, line)
        paint.color = Color.rgb(14, 14, 16)
        c.drawCircle(gx + ddx * 3.6f * k, gy + ddy * 3.6f * k, 0.65f * k, paint)
        if (!enemy) {
            muzzleX = ex
            muzzleY = ey
            if (muzzleFlashT > 0f) {
                paint.color = Color.argb(150, 255, 150, 40)
                c.drawCircle(ex + dir * 1f * k, ey, 1.8f * k, paint)
                paint.color = Color.rgb(255, 240, 180)
                c.drawCircle(ex + dir * 0.6f * k, ey, 0.8f * k, paint)
            }
        }
    }

    private fun drawPlayer(c: Canvas) {
        val v = vehicle
        shadow(c, playerX, if (v != null) 9f * u else 4f * u, groundY - py)
        if (invuln > 0f && state == State.PLAY && ((time * 12f).toInt() % 2 == 0)) return
        if (v != null) drawVehicle(c, v, playerX, py)
        val crouch = crouching()
        val active = state == State.PLAY || state == State.MENU || state == State.SETTINGS || state == State.ARMORY
        val mode = when {
            v != null -> 3
            crouch -> 2
            onGround && active && !inCover -> 1
            else -> 0
        }
        val feet = if (v != null && crouch) riderFeet() + 2f * u else riderFeet()
        drawCommando(c, playerX, feet, 1f, 1f, false, false, time * 13f, mode, weapon.length, false, firePointer != -1 || muzzleFlashT > 0f)
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        if (e.x > w + 20f * u) return
        val s = if (e.boss) 1.25f else 1f
        if (!e.dead) shadow(c, e.x, 4f * u * s, 0f)
        c.save()
        if (e.dead) c.rotate(min(e.deadT * 300f, 90f), e.x, groundY)
        val mode = if (e.hidden || e.lowPose > 0f) 2 else 0
        drawCommando(c, e.x, groundY, s, -1f, true, e.boss, 0f, mode, 8.5f, e.flash > 0f && !e.dead, true)
        c.restore()
        if (e.boss) drawBerm(c, e.x - 9f * u, 7f * u, 2)
        if (e.dead) return
        if (e.flash > 0f) {
            paint.color = Color.argb(160, 255, 140, 40)
            val fy = if (e.lowPose > 0f) groundY - 4f * u else groundY - 11.5f * u * s
            c.drawCircle(e.x - 10f * u * s, fy, 1.6f * u, paint)
        }
        val headTop = groundY - 21f * u * s
        if (e.maxHp > 1) {
            for (i in 0 until e.maxHp) {
                paint.color = if (i < e.hp) Color.rgb(255, 70, 70) else Color.argb(90, 255, 255, 255)
                val px = e.x - (e.maxHp - 1) * 1.4f * u + i * 2.8f * u
                rect.set(px - 1.1f * u, headTop, px + 1.1f * u, headTop + 0.9f * u)
                c.drawRoundRect(rect, 0.4f * u, 0.4f * u, paint)
            }
        }
        if (!e.hidden && e.fireT < 0.45f && e.x < w - 2f * u && e.x > playerX + 12f * u) {
            // warning: down arrow = crouch, up arrow = jump
            val col = if (e.nextLow) Color.rgb(255, 210, 0) else Color.rgb(255, 80, 70)
            roundButton(c, e.x, headTop - 4.5f * u, 2.6f * u, col, true)
            arrowIcon(c, e.x, headTop - 4.5f * u, 1.5f * u, e.nextLow, Color.WHITE)
        }
        if (e.boss) drawText(c, tr("فرمانده", "Commander"), e.x, groundY - 27f * u, 2.8f * u, Color.rgb(255, 120, 110))
    }

    private fun drawBerm(c: Canvas, bx0: Float, width: Float, rows: Int) {
        if (bx0 > w + 20f * u) return
        val bagW = 5f * u
        val bagH = 3.2f * u
        line.color = Color.rgb(110, 92, 56)
        line.strokeWidth = 0.3f * u
        shadow(c, bx0 + width / 2f, width * 0.6f, 0f)
        for (row in 0 until rows) {
            val y = groundY - (row + 1) * 3f * u
            var bx = bx0 + row * 1f * u + (if (row % 2 == 1) 2.5f * u else 0f)
            val end = bx0 + width - row * 1f * u
            while (bx + bagW <= end + 0.1f) {
                rect.set(bx, y, bx + bagW, y + bagH)
                paint.color = Color.rgb(184, 164, 112)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint)
                paint.color = Color.rgb(206, 188, 136)
                rect2.set(bx + 0.6f * u, y + 0.4f * u, bx + bagW - 0.8f * u, y + 1.3f * u)
                c.drawRoundRect(rect2, 0.6f * u, 0.6f * u, paint)
                c.drawRoundRect(rect, 1.2f * u, 1.2f * u, line)
                bx += bagW
            }
        }
    }

    // ---------------------------------------------------------------- HUD & screens

    private fun drawHud(c: Canvas, bio: Biome) {
        rect.set(2.5f * u, 2.5f * u, 2.5f * u + 6f * u * maxHearts + 4f * u, 11f * u)
        panel(c, rect, 2f * u, PANEL, Color.argb(90, 0, 229, 255))
        for (i in 0 until maxHearts) {
            heart(c, 6.5f * u + i * 6f * u, 6.6f * u, 1.7f * u, if (i < hearts) Color.rgb(255, 60, 80) else Color.argb(90, 255, 255, 255))
        }
        drawText(c, tr("مرحله ", "Stage ") + stage() + " • " + bio.title() + " • " + diffName(), 3f * u, 15.5f * u, 2.8f * u, Color.WHITE, Paint.Align.LEFT)

        rect.set(w / 2f - 22f * u, 2.5f * u, w / 2f + 22f * u, 14f * u)
        panel(c, rect, 3f * u, PANEL, Color.argb(90, 0, 229, 255))
        drawText(c, score().toString(), w / 2f, 8.6f * u, 5.2f * u, Color.WHITE)
        drawText(c, (dist - distStart).toInt().toString() + tr(" متر  •  ", " m  •  ") + kills + tr(" هدف", " kills"), w / 2f, 12.4f * u, 2.6f * u, Color.argb(200, 200, 230, 255))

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
        roundButton(c, pauseCx(), pauseCy(), 4.5f * u, NEON, false)
        paint.color = Color.WHITE
        rect2.set(pauseCx() - 1.7f * u, pauseCy() - 1.8f * u, pauseCx() - 0.5f * u, pauseCy() + 1.8f * u)
        c.drawRoundRect(rect2, 0.3f * u, 0.3f * u, paint)
        rect2.set(pauseCx() + 0.5f * u, pauseCy() - 1.8f * u, pauseCx() + 1.7f * u, pauseCy() + 1.8f * u)
        c.drawRoundRect(rect2, 0.3f * u, 0.3f * u, paint)
        drawText(c, tr("رکورد ", "Best ") + best, pauseCx() - 6f * u, pauseCy() + 1.2f * u, 2.8f * u, Color.argb(200, 255, 255, 255), Paint.Align.RIGHT)

        val layer = c.saveLayerAlpha(0f, 0f, w, h, (hudAlpha * 255).toInt())
        drawControls(c)
        // weapon panel (ammo)
        weaponPanel(rect)
        panel(c, rect, 2.5f * u, PANEL, weapon.color)
        val i = weapon.ordinal
        drawGunIcon(c, rect.left + 9f * u, rect.centerY(), 13f * u, weapon, weapon.color)
        drawText(c, weapon.title(), rect.right - 2.5f * u, rect.top + 4.6f * u, 2.9f * u, weapon.color, Paint.Align.RIGHT)
        val res = if (reserve[i] < 0) "∞" else reserve[i].toString()
        val ammoText = if (reloadT > 0f) tr("خشاب‌گذاری...", "Reloading...") else mags[i].toString() + " / " + res
        drawText(c, ammoText, rect.right - 2.5f * u, rect.bottom - 2.2f * u, 3.6f * u, Color.WHITE, Paint.Align.RIGHT)
        if (reloadT > 0f) {
            val p = 1f - reloadT / weapon.reload
            paint.color = weapon.color
            c.drawRect(rect.left + 2f * u, rect.bottom - 1.2f * u, rect.left + 2f * u + (rect.width() - 4f * u) * p, rect.bottom - 0.6f * u, paint)
        }

        c.restoreToCount(layer)

        drawText(c, "● " + coinCount, w / 2f + 26f * u, 9f * u, 3.4f * u, Color.rgb(255, 214, 40), Paint.Align.LEFT)
        if (combo > 1 && comboT > 0f) {
            val pulse = 1f + 0.08f * sin(time * 12f)
            drawText(c, tr("ترکیب ", "COMBO ") + "x" + combo, w / 2f, (if (vehicle != null) 27f else 20f) * u, 4.4f * u * pulse, Color.rgb(255, 210, 0))
        }
        if (countdownT > 0f && state == State.PLAY) {
            val n = countdownT.toInt() + 1
            val f = countdownT - countdownT.toInt()
            drawText(c, n.toString(), w / 2f, h * 0.55f, (14f + f * 8f) * u, Color.argb((255 * f).toInt().coerceIn(60, 255), 255, 255, 255))
            drawText(c, tr("آماده‌ی عملیات...", "Get ready..."), w / 2f, h * 0.66f, 3.4f * u, NEON)
        }
        if (stateT < 6f && state == State.PLAY) {
            drawText(c, tr("انگشتت رو روی صفحه نگه دار تا شلیک کنی", "Hold anywhere to fire"), w / 2f, h * 0.62f, 3f * u, Color.argb(200, 255, 255, 255))
        }

        if (messageT > 0f) {
            val a = min(1f, messageT)
            text.textSize = 4.2f * u
            val tw = text.measureText(message) + 8f * u
            rect.set(w / 2f - tw / 2f, h * 0.27f, w / 2f + tw / 2f, h * 0.27f + 8f * u)
            panel(c, rect, 4f * u, Color.argb((170 * a).toInt(), 10, 16, 26), Color.argb((200 * a).toInt(), 0, 229, 255))
            drawText(c, message, w / 2f, rect.centerY() + 1.5f * u, 4.2f * u, Color.argb((255 * a).toInt(), 255, 255, 255))
        }
    }

    private fun drawControls(c: Canvas) {
        val sc = hudScale
        // weapon picker button (right side)
        roundButton(c, pickCx(), pickCy(), btnR(), weapon.color, false)
        drawGunIcon(c, pickCx(), pickCy() - 0.8f * u, 8.5f * u * sc, weapon, Color.WHITE)
        drawText(c, tr("اسلحه", "Weapon"), pickCx(), pickCy() + 4.6f * u * sc, 2.3f * u, Color.argb(220, 255, 255, 255))

        // left column: grenade, jump, crouch
        roundButton(c, grenadeCx(), grenadeCy(), btnR(), Color.rgb(110, 255, 140), false)
        grenadeIcon(c, grenadeCx(), grenadeCy() - 0.8f * u, 2.4f * u * sc, Color.rgb(110, 255, 140))
        drawText(c, tr("نارنجک ", "Grenade ") + "×" + grenades, grenadeCx(), grenadeCy() + 4.6f * u * sc, 2.2f * u, Color.WHITE)
        if (!inCover) {
            roundButton(c, jumpCx(), jumpCy(), btnR(), NEON, false)
            arrowIcon(c, jumpCx(), jumpCy() - 0.8f * u, 2.3f * u * sc, true, Color.WHITE)
            drawText(c, tr("پرش", "Jump"), jumpCx(), jumpCy() + 4.6f * u * sc, 2.3f * u, Color.argb(220, 255, 255, 255))
        }
        roundButton(c, crouchCx(), crouchCy(), btnR(), NEON, crouchPointer != -1)
        arrowIcon(c, crouchCx(), crouchCy() - 0.6f * u, 2.3f * u * sc, false, Color.WHITE)
        drawText(c, tr("خیز", "Crouch"), crouchCx(), crouchCy() + 4.6f * u * sc, 2.3f * u, Color.argb(220, 255, 255, 255))

    }

    private fun dim(c: Canvas, a: Int) {
        paint.color = Color.argb(a, 4, 8, 14)
        c.drawRect(0f, 0f, w, h, paint)
    }

    private fun drawPicker(c: Canvas) {
        dim(c, 150)
        drawText(c, tr("انتخاب اسلحه", "Choose weapon"), w / 2f, h * 0.24f, 5.5f * u, Color.WHITE)
        val all = Weapon.values()
        val gap = 3f * u
        val cw = min(34f * u, (w * 0.85f - gap * 3) / 4f)
        val total = cw * 4 + gap * 3
        var x = w / 2f - total / 2f
        val top = h * 0.3f
        val ch = 30f * u
        for (wp in all) {
            val r = RectF(x, top, x + cw, top + ch)
            val unlocked = isUnlocked(wp)
            val sel = wp == weapon
            buttons.add(UiBtn(50 + wp.ordinal, RectF(r)))
            panel(c, r, 3f * u, if (sel) Color.argb(220, 10, 40, 50) else PANEL, if (sel) wp.color else Color.argb(90, 255, 255, 255))
            drawGunIcon(c, r.centerX(), top + 9f * u, cw * 0.7f, wp, if (unlocked) wp.color else Color.GRAY)
            drawText(c, wp.title(), r.centerX(), top + 19f * u, 3.2f * u, if (unlocked) Color.WHITE else Color.GRAY)
            val res = if (reserve[wp.ordinal] < 0) "∞" else (reserve[wp.ordinal] + mags[wp.ordinal]).toString()
            val sub = if (unlocked) tr("فشنگ ", "Ammo ") + res else tr("امتیاز ", "Score ") + wp.unlock
            drawText(c, sub, r.centerX(), top + 25f * u, 2.6f * u, if (unlocked) Color.argb(220, 220, 230, 255) else Color.GRAY)
            x += cw + gap
        }
        drawText(c, tr("بیرون کادرها بزن تا برگردی", "Tap outside to close"), w / 2f, top + ch + 7f * u, 2.8f * u, Color.argb(190, 255, 255, 255))
    }

    private fun drawMenu(c: Canvas) {
        dim(c, 130)
        drawText(c, tr("عملیات ویژه", "SPECIAL OPS"), w / 2f, h * 0.12f, 3.6f * u, NEON)
        drawText(c, "STREET COMMANDO", w / 2f, h * 0.255f, 10f * u, Color.WHITE)
        val bw = 48f * u
        val bh = 9.5f * u
        val gap = 2.6f * u
        var y = h * 0.33f
        rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + bh)
        button(c, 1, rect, tr("شروع عملیات", "START MISSION"), NEON, true)
        y += bh + gap
        val half = (bw - gap) / 2f
        rect.set(w / 2f - bw / 2f, y, w / 2f - bw / 2f + half, y + bh)
        button(c, 5, rect, tr("سرعت: ", "Speed: ") + speedName(), Color.rgb(255, 200, 40))
        rect.set(w / 2f + bw / 2f - half, y, w / 2f + bw / 2f, y + bh)
        button(c, 6, rect, tr("سختی: ", "Level: ") + diffName(), Color.rgb(110, 255, 140))
        y += bh + gap
        rect.set(w / 2f - bw / 2f, y, w / 2f - bw / 2f + half, y + bh)
        button(c, 2, rect, tr("اسلحه‌ها", "Armory"))
        rect.set(w / 2f + bw / 2f - half, y, w / 2f + bw / 2f, y + bh)
        button(c, 29, rect, tr("رکوردها", "Records"), Color.rgb(255, 210, 0))
        y += bh + gap
        rect.set(w / 2f - bw / 2f, y, w / 2f + bw / 2f, y + bh)
        button(c, 3, rect, tr("تنظیمات", "Settings"))
        drawText(c, tr("رکورد: ", "Best: ") + best + "   •   " + tr("اسلحه: ", "Weapon: ") + selectedWeapon.title(), w / 2f, h * 0.97f, 2.8f * u, Color.argb(210, 255, 255, 255))
    }

    private fun drawSettings(c: Canvas) {
        dim(c, 190)
        drawText(c, tr("تنظیمات", "Settings"), w / 2f, h * 0.12f, 6.5f * u, Color.WHITE)
        val stageName = (startStage + 1).toString() + " • " + Biome.values()[startStage].title()
        val rows = listOf(
            20 to (tr("سختی", "Difficulty") + ":  " + diffName()),
            25 to (tr("سرعت", "Speed") + ":  " + speedName()),
            21 to (tr("مرحله شروع", "Start stage") + ":  " + stageName),
            22 to (tr("زبان", "Language") + ":  " + if (lang == 0) "فارسی" else "English"),
            23 to (tr("لرزش", "Vibration") + ":  " + if (vibrateOn) tr("روشن", "On") else tr("خاموش", "Off")),
            27 to (tr("صدا", "Sound") + ":  " + if (soundOn) tr("روشن", "On") else tr("خاموش", "Off")),
            28 to (tr("موسیقی", "Music") + ":  " + if (musicOn) tr("روشن", "On") else tr("خاموش", "Off")),
            26 to tr("چیدمان و وضوح دکمه‌ها", "Button layout & opacity"),
            29 to tr("جدول رکوردها", "Leaderboard"),
            33 to tr("درباره و حریم خصوصی", "About & privacy")
        )
        val bw = min(60f * u, w * 0.42f)
        val gapX = 3f * u
        val y0 = h * 0.18f
        for ((n, pair) in rows.withIndex()) {
            val col = n / 5
            val row = n % 5
            val x = w / 2f + (if (col == 0) -bw - gapX / 2f else gapX / 2f)
            val y = y0 + row * 10.2f * u
            rect.set(x, y, x + bw, y + 8.4f * u)
            button(c, pair.first, rect, pair.second)
        }
        val y = y0 + 5 * 10.2f * u
        rect.set(w / 2f - 18f * u, y + 0.5f * u, w / 2f + 18f * u, y + 9.5f * u)
        button(c, 4, rect, tr("ذخیره و بازگشت", "Save & back"), NEON, true)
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
            val power = when (wp.damage) {
                1 -> tr("قدرت: کم", "Power: low")
                2 -> tr("قدرت: متوسط", "Power: medium")
                3 -> tr("قدرت: زیاد", "Power: high")
                else -> tr("قدرت: یک‌ضرب", "Power: one-shot")
            }
            drawText(c, power, r.centerX(), top + 31.5f * u, 2.4f * u, Color.rgb(255, 120, 110))
            drawText(c, tr("خشاب ", "Mag ") + wp.mag + (if (wp.pellets > 1) tr(" • ۳ ساچمه", " • 3 pellets") else ""), r.centerX(), top + 36f * u, 2.4f * u, Color.argb(220, 220, 230, 255))
            val rate = (1f / wp.cooldown).coerceAtMost(17f) / 17f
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
        val s = len / 26f
        when (wp) {
            Weapon.SNIPER -> {
                c.drawRect(l, cy - 0.6f * s, l + len, cy + 0.6f * s, paint)
                c.drawRect(l, cy - 1.2f * s, l + len * 0.35f, cy + 2.5f * s, paint)
                c.drawRect(l + len * 0.35f, cy - 2.6f * s, l + len * 0.62f, cy - 1.4f * s, paint)
                c.drawRect(l + len * 0.4f, cy + 0.6f * s, l + len * 0.46f, cy + 3f * s, paint)
            }
            Weapon.ASSAULT -> {
                c.drawRect(l, cy - 1f * s, l + len * 0.8f, cy + 1f * s, paint)
                c.drawRect(l + len * 0.8f, cy - 0.4f * s, l + len, cy + 0.4f * s, paint)
                c.drawRect(l, cy - 1f * s, l + len * 0.18f, cy + 2.4f * s, paint)
                path.reset()
                path.moveTo(l + len * 0.45f, cy + 1f * s)
                path.lineTo(l + len * 0.56f, cy + 1f * s)
                path.lineTo(l + len * 0.6f, cy + 4f * s)
                path.lineTo(l + len * 0.5f, cy + 4f * s)
                path.close()
                c.drawPath(path, paint)
            }
            Weapon.SHOTGUN -> {
                c.drawRect(l, cy - 0.9f * s, l + len, cy + 0.3f * s, paint)
                c.drawRect(l + len * 0.3f, cy + 0.3f * s, l + len * 0.85f, cy + 1.1f * s, paint)
                c.drawRect(l, cy - 0.9f * s, l + len * 0.25f, cy + 2.6f * s, paint)
                c.drawRect(l + len * 0.5f, cy + 1.1f * s, l + len * 0.65f, cy + 2f * s, paint)
            }
            Weapon.MACHINE -> {
                c.drawRect(l, cy - 1.4f * s, l + len * 0.7f, cy + 1.2f * s, paint)
                c.drawRect(l + len * 0.7f, cy - 0.5f * s, l + len, cy + 0.5f * s, paint)
                c.drawCircle(l + len * 0.4f, cy + 2.8f * s, 1.8f * s, paint)
                c.drawRect(l, cy - 1.4f * s, l + len * 0.15f, cy + 2.8f * s, paint)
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
            rect.set(w / 2f - 20f * u, h * 0.62f + bh + 3f * u, w / 2f + 20f * u, h * 0.62f + 2f * bh + 3f * u)
            button(c, 29, rect, tr("جدول رکوردها", "Leaderboard"), Color.rgb(255, 210, 0))
        }
    }
}

private object BuildConfigInfo {
    const val VERSION = "1.0.0"
}
