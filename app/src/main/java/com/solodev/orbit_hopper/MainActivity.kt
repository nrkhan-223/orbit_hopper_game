package com.solodev.orbit_hopper

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import kotlin.math.*
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var game: GameView
    lateinit var profileRepository: ProfileRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        profileRepository = ProfileRepository(this)
        val initialProfile = profileRepository.getProfile()
        // Save initial profile & score to Firebase (without user login)
        FirebaseScoreManager.saveProfileAndScore(initialProfile)

        game = GameView(this)
        setContentView(game)
    }

    fun openProfileDialog() {
        val dialog = ProfileDialog(this, profileRepository) { updatedProfile ->
            game.updateProfile(updatedProfile)
        }
        dialog.show()
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    }

    override fun onPause() {
        super.onPause()
        game.pause()
    }
}

private class Star(val x: Float, val y: Float)

private class Planet(
    val index: Int, val baseX: Float, val y: Float, val ring: Float,
    val radius: Float, val hue: Float, val drift: Float, var star: Star?
) {
    var x = baseX
    val phase = Random.nextFloat() * 6f
}

private class Spark(var x: Float, var y: Float, val vx: Float, val vy: Float, val color: Int) {
    var life = 1f
}

private enum class Mode { TITLE, PLAY, PAUSE, OVER }

private class GameView(private val mainActivity: MainActivity) : View(mainActivity) {
    private val worldW = 400f
    private var worldH = 800f
    private var scale = 1f

    private var currentProfile: UserProfile = mainActivity.profileRepository.getProfile()
    private val prefs = mainActivity.getSharedPreferences("orbit", Context.MODE_PRIVATE)
    private var best = maxOf(prefs.getInt("best", 0), currentProfile.bestScore)
    private val tone: ToneGenerator? =
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 40) } catch (_: RuntimeException) { null }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val dashes = DashPathEffect(floatArrayOf(5f, 7f), 0f)
    private val background = List(90) {
        Triple(Random.nextFloat() * worldW, Random.nextFloat() * 2000f, 0.15f + Random.nextFloat() * 0.4f)
    }

    private var mode = Mode.TITLE
    private val planets = mutableListOf<Planet>()
    private val sparks = mutableListOf<Spark>()
    private val trail = ArrayDeque<Pair<Float, Float>>()
    private var made = 0

    private var on: Planet? = null
    private var last: Planet? = null
    private var x = 0f
    private var y = 0f
    private var vx = 0f
    private var vy = 0f
    private var angle = 0f
    private var orbit = 0f
    private var dir = 1f
    private var air = 0f

    private var cam = 0f
    private var tide = 0f
    private var score = 0
    private var stars = 0
    private var time = 0f
    private var overAt = 0f
    private var lastFrame = 0L
    private var acc = 0f
    private var ready = false

    fun updateProfile(profile: UserProfile) {
        currentProfile = profile
        best = maxOf(best, profile.bestScore)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        if (w == 0 || h == 0) return
        scale = min(w / worldW, h / 560f)
        worldH = h / scale
        if (!ready) { reset(); ready = true }
    }

    fun pause() {
        if (mode == Mode.PLAY) mode = Mode.PAUSE
    }

    private fun addPlanet() {
        val i = made++
        val prev = planets.lastOrNull()
        var px = worldW / 2
        var py = 0f
        if (prev != null) {
            py = prev.y - (150f + Random.nextFloat() * 60f)
            do { px = 70f + Random.nextFloat() * (worldW - 140f) } while (abs(px - prev.x) < 60f)
        }
        val drifts = i > 12 && Random.nextFloat() < min(0.6f, (i - 12) * 0.03f)
        val star = if (prev != null && Random.nextFloat() < 0.6f)
            Star((px + prev.x) / 2 + (Random.nextFloat() - 0.5f) * 50f, (py + prev.y) / 2) else null
        planets.add(
            Planet(i, px, py, max(36f, 58f - i * 0.6f), 14f + Random.nextFloat() * 9f,
                (190f + i * 23f) % 360f, if (drifts) 30f + Random.nextFloat() * 30f else 0f, star)
        )
    }

    private fun reset() {
        planets.clear(); sparks.clear(); trail.clear()
        made = 0; score = 0; stars = 0
        repeat(8) { addPlanet() }
        val p = planets[0]
        on = p; last = null
        angle = (PI / 2).toFloat(); orbit = p.ring; dir = 1f
        x = p.x; y = p.y + p.ring
        cam = -worldH * 0.68f
        tide = p.y + 270f
    }

    private fun beep(kind: Int) {
        tone?.startTone(kind, 60)
    }

    private fun burst(bx: Float, by: Float, color: Int, count: Int) {
        repeat(count) {
            val a = Random.nextFloat() * 6.28f
            val s = 40f + Random.nextFloat() * 180f
            sparks.add(Spark(bx, by, cos(a) * s, sin(a) * s, color))
        }
    }

    private fun press() {
        when (mode) {
            Mode.TITLE, Mode.PAUSE -> mode = Mode.PLAY
            Mode.OVER -> if (time - overAt > 0.5f) { reset(); mode = Mode.PLAY }
            Mode.PLAY -> {
                val p = on ?: return
                vx = -sin(angle) * dir * 620f
                vy = cos(angle) * dir * 620f
                last = p; on = null; air = 0f
                beep(ToneGenerator.TONE_PROP_BEEP)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val touchY = event.y / scale

            if (mode == Mode.TITLE && touchY in 15f..65f) {
                mainActivity.openProfileDialog()
                return true
            }

            if (mode == Mode.OVER && touchY in (worldH * 0.36f + 150f)..(worldH * 0.36f + 210f)) {
                mainActivity.openProfileDialog()
                return true
            }

            press()
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun die() {
        mode = Mode.OVER
        overAt = time
        burst(x, y, Color.RED, 40)
        beep(ToneGenerator.TONE_PROP_NACK)

        // Save updated score & stars to local profile & Firebase (without user login)
        currentProfile = mainActivity.profileRepository.updateScores(score, stars)
        best = currentProfile.bestScore
        FirebaseScoreManager.saveProfileAndScore(currentProfile)
    }

    private fun step(dt: Float) {
        time += dt
        for (s in sparks) { s.x += s.vx * dt; s.y += s.vy * dt; s.life -= dt * 1.6f }
        sparks.removeAll { it.life <= 0f }
        if (mode == Mode.PAUSE || mode == Mode.OVER) return

        for (p in planets) if (p.drift > 0f)
            p.x = (p.baseX + sin(time * 1.1f + p.phase) * p.drift).coerceIn(50f, worldW - 50f)

        val current = on
        if (current != null) {
            angle += dir * min(4f, 2.6f + score * 0.035f) * dt
            orbit += (current.ring - orbit) * min(1f, dt * 8f)
            x = current.x + cos(angle) * orbit
            y = current.y + sin(angle) * orbit
        } else {
            air += dt
            x += vx * dt
            y += vy * dt
            if (x < 8f) { x = 8f; vx = abs(vx) }
            if (x > worldW - 8f) { x = worldW - 8f; vx = -abs(vx) }
            for (p in planets) {
                if (p === last) continue
                val dx = x - p.x
                val dy = y - p.y
                val d = hypot(dx, dy)
                if (d < p.ring) {
                    on = p
                    angle = atan2(dy, dx)
                    orbit = d
                    dir = if (dx * vy - dy * vx >= 0f) 1f else -1f
                    score = max(score, p.index)
                    burst(x, y, hsv(p.hue, 0.6f, 1f), 14)
                    beep(ToneGenerator.TONE_PROP_ACK)
                    break
                }
            }
            if (air > 2.2f || y > cam + worldH + 30f) { die(); return }
        }

        for (p in planets) {
            val s = p.star ?: continue
            if (hypot(x - s.x, y - s.y) < 24f) {
                p.star = null
                stars++
                tide += 45f
                burst(s.x, s.y, GOLD, 16)
            }
        }

        trail.addLast(x to y)
        if (trail.size > 26) trail.removeFirst()

        val target = y - worldH * (if (on != null) 0.66f else 0.5f)
        if (target < cam) cam += (target - cam) * min(1f, dt * 5f)

        if (mode == Mode.PLAY) {
            if (score > 0) tide -= min(75f, 16f + score * 1.6f) * dt
            tide = min(tide, cam + worldH + 90f)
            if (y > tide) die()
        }

        while (planets.last().y > cam - 300f) addPlanet()
        planets.removeAll { it !== on && it !== last && it.y >= tide + 80f }
    }

    private fun hsv(h: Float, s: Float, v: Float, a: Int = 255) =
        Color.HSVToColor(a, floatArrayOf(h, s, v))

    private fun Canvas.dot(cx: Float, cy: Float, r: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        drawCircle(cx, cy, r, paint)
    }

    private fun Canvas.label(
        text: String, ty: Float, size: Float, color: Int = Color.WHITE,
        tx: Float = worldW / 2, align: Paint.Align = Paint.Align.CENTER
    ) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = Typeface.DEFAULT_BOLD
        drawText(text, tx, ty, paint)
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        if (lastFrame != 0L) acc += min(0.1f, (now - lastFrame) / 1e9f)
        lastFrame = now
        while (acc >= STEP) { step(STEP); acc -= STEP }

        canvas.drawColor(Color.rgb(5, 6, 15))
        canvas.save()
        canvas.scale(scale, scale)

        for ((bx, by, z) in background) {
            val sy = ((by - cam * z) % 2000f + 2000f) % 2000f
            if (sy < worldH) canvas.dot(bx, sy, 1f, Color.argb((z * 400).toInt(), 200, 215, 255))
        }

        canvas.save()
        canvas.translate(0f, -cam)
        drawWorld(canvas)
        canvas.restore()
        drawHud(canvas)

        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun drawWorld(canvas: Canvas) {
        for (p in planets) {
            val here = p === on
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (here) 2.5f else 1.5f
            paint.pathEffect = if (here) null else dashes
            paint.color = hsv(p.hue, 0.55f, 1f, if (here) 210 else 120)
            canvas.drawCircle(p.x, p.y, p.ring, paint)
            paint.pathEffect = null

            canvas.dot(p.x, p.y, p.radius + 7f, hsv(p.hue, 0.8f, 1f, 45))
            canvas.dot(p.x, p.y, p.radius, hsv(p.hue, 0.7f, if (p.index <= score) 0.6f else 0.9f))
            canvas.dot(p.x - p.radius * 0.3f, p.y - p.radius * 0.3f, p.radius * 0.35f, Color.argb(70, 255, 255, 255))

            p.star?.let { drawStar(canvas, it) }
        }

        if (on != null && score < 8 && mode != Mode.OVER) {
            val dx = -sin(angle) * dir
            val dy = cos(angle) * dir
            for (i in 1..8) canvas.dot(x + dx * i * 20f, y + dy * i * 20f, 2.5f, Color.argb(150 - i * 15, 255, 255, 255))
        }

        trail.forEachIndexed { i, (tx, ty) -> canvas.dot(tx, ty, i / 4f, Color.argb(i * 4, 130, 230, 255)) }
        if (mode != Mode.OVER) {
            canvas.dot(x, y, 12f, Color.argb(70, 140, 255, 255))
            canvas.dot(x, y, 7f, Color.WHITE)
        }
        for (s in sparks) {
            val alpha = (s.life * 255).toInt().coerceIn(0, 255)
            canvas.dot(s.x, s.y, 3f * s.life, (s.color and 0x00FFFFFF) or (alpha shl 24))
        }

        path.reset()
        path.moveTo(0f, cam + worldH + 200f)
        var wx = 0f
        while (wx <= worldW) {
            path.lineTo(wx, tide + sin(wx * 0.04f + time * 3f) * 7f)
            wx += 10f
        }
        path.lineTo(worldW, cam + worldH + 200f)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(150, 255, 50, 110)
        canvas.drawPath(path, paint)
    }

    private fun drawStar(canvas: Canvas, s: Star) {
        path.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 10f else 4f
            val a = i * PI.toFloat() / 5f + time * 2f
            val px = s.x + cos(a) * r
            val py = s.y + sin(a) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = GOLD
        canvas.drawPath(path, paint)
    }

    private fun drawHud(canvas: Canvas) {
        val soft = Color.rgb(170, 182, 232)
        if (mode == Mode.TITLE) {
            val top = worldH * 0.14f
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(210, 5, 6, 15)
            canvas.drawRect(0f, top - 50f, worldW, top + 98f, paint)
            canvas.label("ORBIT HOPPER", top, 38f)
            canvas.label("Tap to let go.", top + 34f, 16f, soft)
            canvas.label("Catch the next ring. Outrun the red void.", top + 56f, 16f, soft)
            canvas.label("Stars push the void back.", top + 78f, 16f, GOLD)

            // Draw Profile pill button at top of title screen
            val icon = currentProfile.icon
            val pillTop = 22f
            val pillBottom = 56f
            val pillLeft = 30f
            val pillRight = worldW - 30f
            paint.color = Color.argb(230, 20, 25, 45)
            canvas.drawRoundRect(pillLeft, pillTop, pillRight, pillBottom, 18f, 18f, paint)

            paint.color = Color.rgb(0, 229, 255)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f
            canvas.drawRoundRect(pillLeft, pillTop, pillRight, pillBottom, 18f, 18f, paint)

            paint.style = Paint.Style.FILL
            canvas.label("${icon.emoji} ${currentProfile.name}  |  PROFILE 👤", 43f, 14f, Color.WHITE, worldW / 2)

            canvas.label("TAP TO START", worldH - 60f, 20f)
            return
        }
        canvas.label("$score", 70f, 46f)
        canvas.label("★ $stars", 48f, 18f, GOLD, 20f, Paint.Align.LEFT)
        canvas.label("Best $best", 48f, 16f, soft, worldW - 20f, Paint.Align.RIGHT)
        if (mode == Mode.PAUSE) canvas.label("Paused. Tap to resume", worldH / 2, 22f)
        if (mode == Mode.OVER) {
            canvas.drawColor(Color.argb(180, 5, 6, 15))
            val top = worldH * 0.36f
            canvas.label("Lost in space", top, 34f)
            canvas.label("Planets: $score   Stars: $stars", top + 40f, 20f, soft)
            canvas.label("Best: $best", top + 70f, 18f, GOLD)

            // Profile & Leaderboard button on Over screen
            val icon = currentProfile.icon
            val pTop = top + 155f
            val pBottom = top + 195f
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(230, 20, 25, 45)
            canvas.drawRoundRect(40f, pTop, worldW - 40f, pBottom, 18f, 18f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f
            paint.color = Color.rgb(0, 229, 255)
            canvas.drawRoundRect(40f, pTop, worldW - 40f, pBottom, 18f, 18f, paint)

            paint.style = Paint.Style.FILL
            canvas.label("${icon.emoji} VIEW PROFILE & LEADERBOARD 👤", pTop + 25f, 14f, Color.WHITE)

            canvas.label("Tap anywhere else to retry", top + 115f, 16f, soft)
        }
    }

    private companion object {
        const val STEP = 1f / 120f
        val GOLD = Color.rgb(255, 212, 94)
    }
}
