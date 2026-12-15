package com.cahangir.launcher.feature.flight.intro

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.util.Log
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Flight Mode entry scene, drawn with OpenGL ES 2.0. A line-for-line port of Copilot's copilot/web/intro/intro.js
 * (same shaders, timing and camera), so the phone and the PC play one scene:
 * a spark on the horizon -> three towers rise -> the jet takes off along the trail, circles the red tower and climbs
 * out -> the ring sweeps -> glint and wordmark -> afterburner, the jet leaves, the logo blows apart into green
 * particles -> the particles draw the Flight panels' edges -> [onBoot] shows the panels -> [onDone].
 *
 * Units: like the web version everything is in "CSS pixels" (dp); [dpr] is the surface's pixels per dp.
 * Runs on the GL thread. [onBoot]/[onDone]/[onError] are called on the GL thread; the owner posts them to main.
 */
internal class IntroRenderer(
    private val assets: AssetManager,
    private val onBoot: () -> Unit,
    private val onDone: () -> Unit,
    private val onError: (Throwable) -> Unit,
) : GLSurfaceView.Renderer {

    /** Panel rectangles in dp, relative to the surface's top-left. Set from the main thread. */
    @Volatile var panels: List<RectF> = emptyList()
    @Volatile private var skipRequested = false
    fun skip() { skipRequested = true }

    private class Prog(val id: Int, val u: Map<String, Int>)
    private class Path(val pts: FloatArray, val arc: FloatArray)

    // timing (seconds from the start), same as FULL in intro.js
    private object P {
        val bg = floatArrayOf(.1f, .5f); const val spark = .56f
        val L1 = floatArrayOf(.55f, .6f); val L2 = floatArrayOf(.84f, .85f); val L4 = floatArrayOf(.98f, .85f); val L3 = floatArrayOf(1.08f, 1.05f)
        val fly = floatArrayOf(1.72f, 1.5f); val L6 = floatArrayOf(2.78f, .62f); val glint = floatArrayOf(3.28f, .7f); val word = floatArrayOf(3.3f, .5f)
        val wordOut = floatArrayOf(4.02f, .22f); val burn = floatArrayOf(3.9f, .2f); val exit = floatArrayOf(4.08f, .5f); val diss = floatArrayOf(4.1f, .5f)
        val asm = floatArrayOf(4.5f, .85f); const val boot = 5.05f; val end = floatArrayOf(5.2f, .4f); const val done = 5.65f
    }

    // geometry from geo.json
    private var LW = 1f; private var LH = 1f
    private var jx0 = 0f; private var jy0 = 0f; private var jw = 1f; private var jh = 1f; private var jcx = 0f; private var jcy = 0f
    private var head = 0f; private var hdx = 1f; private var hdy = 0f; private var tail = 0f
    private var horX = 0f; private var horY = 0f; private var ringX = 0f; private var ringY = 0f
    private var PL = 1f; private var FL = 1f; private var LAG = 0f
    private lateinit var path: Path
    private lateinit var behind: FloatArray

    private var bg: Prog? = null; private var logo: Prog? = null; private var spr: Prog? = null; private var pt: Prog? = null
    private var tCol = 0; private var tMeta = 0; private var tJet = 0; private var tBurn = 0; private var tWord = 0; private var tSkip = 0
    private var wordW = 1f; private var wordH = 1f; private var skipW = 1f; private var skipH = 1f
    private lateinit var tri: FloatBuffer; private lateinit var quad: FloatBuffer
    private var bPos = 0; private var bCol = 0; private var bMeta = 0; private var bTgt = 0
    private var nPt = 0; private lateinit var ptsXY: FloatArray
    private var tgtReady = 0f; private var tgtFor: List<RectF>? = null

    private var surfW = 1; private var surfH = 1
    private var vw = 1f; private var vh = 1f; private var dpr = 1f
    private var t0 = -1L; private var tShift = 0f
    private var ready = false; private var failed = false; private var booted = false; private var finished = false

    // ---------- helpers ----------
    private fun sat(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v
    private fun ss(a: Float, b: Float, v: Float): Float { val t = sat((v - a) / (b - a)); return t * t * (3 - 2 * t) }
    private fun eio(x: Float): Float { val t = sat(x); return if (t < .5f) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2 }
    private fun eout(t: Float) = 1 - (1 - sat(t)).pow(3)
    private fun ph(t: Float, a: FloatArray) = sat((t - a[0]) / a[1])

    private fun at(d0: Float): FloatArray {
        val d = d0.coerceIn(0f, FL); val arc = path.arc; val p = path.pts
        var lo = 0; var hi = arc.size - 1
        while (hi - lo > 1) { val m = (lo + hi) ushr 1; if (arc[m] < d) lo = m else hi = m }
        val k = (d - arc[lo]) / max(1e-6f, arc[hi] - arc[lo])
        return floatArrayOf(p[2 * lo] + (p[2 * hi] - p[2 * lo]) * k, p[2 * lo + 1] + (p[2 * hi + 1] - p[2 * lo + 1]) * k)
    }
    private fun dirAt(d: Float): Float { val a = at(d - 14); val b = at(d + 14); return atan2(b[1] - a[1], b[0] - a[0]) }
    private fun lerpA(a: Float, b: Float, k: Float): Float {
        var d = b - a; while (d > PI) d -= (2 * PI).toFloat(); while (d < -PI) d += (2 * PI).toFloat(); return a + d * k
    }

    // ---------- GL setup ----------
    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
        if (failed || finished) return
        // a second surface means the app went away mid-scene and the GL context is gone: hand over to the panels
        if (ready) { finished = true; if (!booted) { booted = true; onBoot() }; onDone(); return }
        try { init() } catch (e: Throwable) { fail(e) }
    }

    override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) {
        surfW = width; surfH = height
        glViewport(0, 0, width, height)
    }

    /** Called by the owner with the view's size in dp and the surface's pixels per dp. */
    @Volatile var viewDp = floatArrayOf(1f, 1f)

    private fun init() {
        val geo = JSONObject(assets.open("intro/geo.json").bufferedReader().use { it.readText() })
        LW = geo.getDouble("w").toFloat(); LH = geo.getDouble("h").toFloat()
        val j = geo.getJSONObject("jet")
        jx0 = j.getDouble("x0").toFloat(); jy0 = j.getDouble("y0").toFloat(); jw = j.getDouble("w").toFloat(); jh = j.getDouble("h").toFloat()
        jcx = j.getDouble("cx").toFloat(); jcy = j.getDouble("cy").toFloat(); head = j.getDouble("heading").toFloat(); tail = j.getDouble("tail").toFloat()
        hdx = cos(head); hdy = sin(head)
        geo.getJSONObject("horizon").let { horX = it.getDouble("cx").toFloat(); horY = it.getDouble("cy").toFloat() }
        geo.getJSONObject("ring").let { ringX = it.getDouble("cx").toFloat(); ringY = it.getDouble("cy").toFloat() }
        PL = geo.getDouble("pathLen").toFloat()
        val pa = geo.getJSONArray("path")
        val n = pa.length() + 1
        val pts = FloatArray(2 * n)
        for (i in 0 until pa.length()) { val q = pa.getJSONArray(i); pts[2 * i] = q.getDouble(0).toFloat(); pts[2 * i + 1] = q.getDouble(1).toFloat() }
        pts[2 * (n - 1)] = jcx; pts[2 * (n - 1) + 1] = jcy                      // last leg to the jet's centre
        val arc = FloatArray(n)
        for (i in 1 until n) arc[i] = arc[i - 1] + hypot(pts[2 * i] - pts[2 * i - 2], pts[2 * i + 1] - pts[2 * i - 1])
        path = Path(pts, arc); FL = arc[n - 1]; LAG = FL - PL

        bg = prog(IntroShaders.BG_VS, IntroShaders.BG_FS); logo = prog(IntroShaders.LOGO_VS, IntroShaders.LOGO_FS)
        spr = prog(IntroShaders.SPR_VS, IntroShaders.SPR_FS); pt = prog(IntroShaders.PT_VS, IntroShaders.PT_FS)

        val logoBmp = decode("intro/logo.webp"); val metaBmp = decode("intro/meta.png")
        val cp = IntArray(logoBmp.width * logoBmp.height).also { logoBmp.getPixels(it, 0, logoBmp.width, 0, 0, logoBmp.width, logoBmp.height) }
        val mp = IntArray(metaBmp.width * metaBmp.height).also { metaBmp.getPixels(it, 0, metaBmp.width, 0, 0, metaBmp.width, metaBmp.height) }
        tCol = tex(cp, logoBmp.width, logoBmp.height, false); tMeta = tex(mp, metaBmp.width, metaBmp.height, true)
        decode("intro/jet.webp").let { tJet = tex(it, false); it.recycle() }
        decode("intro/burner.webp").let { tBurn = tex(it, false); it.recycle() }
        decode("intro/wordmark.png").let { wordW = it.width.toFloat(); wordH = it.height.toFloat(); tWord = tex(it, false); it.recycle() }
        skipLabel().let { skipW = it.width / 3f; skipH = it.height / 3f; tSkip = tex(it, false); it.recycle() }
        val iw = logoBmp.width; val ih = logoBmp.height
        logoBmp.recycle(); metaBmp.recycle()

        tri = floats(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
        quad = floats(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 1f))

        // particles sampled from the logo itself (colour + layer + reveal order)
        val small = min(viewDp[0], viewDp[1]) < 700
        val want = if (small) 17000 else 30000
        var opaque = 0; for (c in cp) if ((c ushr 24) > 150) opaque++
        val keep = min(1f, want.toFloat() / max(1, opaque))
        var seed = 7L; val rnd = { seed = (seed * 16807) % 2147483647; seed / 2147483647f }
        val p2 = ArrayList<Float>(want * 2 + 64); val c3 = ArrayList<Float>(want * 3 + 96); val m4 = ArrayList<Float>(want * 4 + 128)
        for (y in 0 until min(LH.toInt(), ih)) for (x in 0 until min(LW.toInt(), iw)) {
            val o = y * iw + x; val c = cp[o]
            if ((c ushr 24) < 150 || rnd() > keep) continue
            val m = mp[o]; val id = m and 0xff; if (id == 0) continue
            p2.add(x + rnd() - .5f); p2.add(y + rnd() - .5f)
            c3.add(((c shr 16) and 0xff) / 255f); c3.add(((c shr 8) and 0xff) / 255f); c3.add((c and 0xff) / 255f)
            m4.add(id.toFloat()); m4.add((((m shr 16) and 0xff) * 256 + ((m shr 8) and 0xff)) / 65535f); m4.add(rnd()); m4.add(rnd())
        }
        nPt = p2.size / 2; ptsXY = p2.toFloatArray()
        bPos = vbo(ptsXY); bCol = vbo(c3.toFloatArray()); bMeta = vbo(m4.toFloatArray())
        bTgt = vbo(FloatArray(nPt * 2), dynamic = true)

        // jet occlusion: where the path runs behind the red tower (layer 3 or the grey trail-back, id 8)
        val raw = FloatArray(n) { i ->
            val x = pts[2 * i].roundToInt().coerceIn(0, iw - 1); val y = pts[2 * i + 1].roundToInt().coerceIn(0, ih - 1)
            val id = mp[y * iw + x] and 0xff; if (id == 3 || id == 8) 1f else 0f
        }
        behind = FloatArray(n) { i -> var a = 0f; var c = 0; for (k in -6..6) { val q = i + k; if (q in 0 until n) { a += raw[q]; c++ } }; a / c }
        ready = true
    }

    private fun decode(name: String): Bitmap {
        val o = BitmapFactory.Options().apply { inScaled = false; inPremultiplied = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return assets.open(name).use { BitmapFactory.decodeStream(it, null, o) } ?: error("cannot decode $name")
    }

    /** "SKIP" label, drawn at 3x and shown at 1/3 size in dp. */
    private fun skipLabel(): Bitmap {
        val s = 3f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textSize = 12f * s; letterSpacing = .24f
            color = 0xFF52FF9E.toInt()
        }
        val tw = paint.measureText("SKIP"); val w = (tw + 32 * s).roundToInt(); val h = (30 * s).roundToInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = 0x59000000 })
        cv.drawRect(s * .5f, s * .5f, w - s * .5f, h - s * .5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = s; color = 0x6652FF9E })
        cv.drawText("SKIP", (w - tw) / 2f, h / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
        return b
    }

    private fun prog(vs: String, fs: String): Prog {
        fun mk(type: Int, src: String): Int {
            val o = glCreateShader(type); glShaderSource(o, src); glCompileShader(o)
            val ok = IntArray(1); glGetShaderiv(o, GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) error("shader: " + glGetShaderInfoLog(o))
            return o
        }
        val p = glCreateProgram(); glAttachShader(p, mk(GL_VERTEX_SHADER, vs)); glAttachShader(p, mk(GL_FRAGMENT_SHADER, fs)); glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) error("link: " + glGetProgramInfoLog(p))
        val cnt = IntArray(1); glGetProgramiv(p, GL_ACTIVE_UNIFORMS, cnt, 0)
        val u = HashMap<String, Int>()
        val size = IntArray(1); val type = IntArray(1)
        for (i in 0 until cnt[0]) {
            val name = glGetActiveUniform(p, i, size, 0, type, 0)
            u[name.replace("[0]", "")] = glGetUniformLocation(p, name)
        }
        return Prog(p, u)
    }

    /** Uploads straight (not premultiplied) RGBA, exactly as WebGL does with UNPACK_PREMULTIPLY_ALPHA off. */
    private fun tex(argb: IntArray, w: Int, h: Int, nearest: Boolean): Int {
        val bb = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        for (c in argb) { bb.put(((c shr 16) and 0xff).toByte()); bb.put(((c shr 8) and 0xff).toByte()); bb.put((c and 0xff).toByte()); bb.put(((c ushr 24) and 0xff).toByte()) }
        bb.position(0)
        val ids = IntArray(1); glGenTextures(1, ids, 0); glBindTexture(GL_TEXTURE_2D, ids[0])
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, bb)
        val f = if (nearest) GL_NEAREST else GL_LINEAR
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, f)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        return ids[0]
    }
    private fun tex(b: Bitmap, nearest: Boolean): Int {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return tex(px, b.width, b.height, nearest)
    }
    private fun floats(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
    private fun vbo(a: FloatArray, dynamic: Boolean = false): Int {
        val ids = IntArray(1); glGenBuffers(1, ids, 0); glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, a.size * 4, floats(a), if (dynamic) GL_DYNAMIC_DRAW else GL_STATIC_DRAW)
        return ids[0]
    }

    // ---------- particle targets: points along the panels' edges, the logo's left going left ----------
    private fun targets(rects0: List<RectF>) {
        val rects = rects0.filter { it.width() > 20 && it.height() > 12 && it.bottom > 0 && it.top < vh }
        tgtFor = rects0
        if (rects.isEmpty() || nPt == 0) { tgtReady = 0f; return }
        val per = FloatArray(rects.size) { 2 * (rects[it].width() + rects[it].height()) }; val tot = per.sum()
        var seed = 11L; val rnd = { seed = (seed * 16807) % 2147483647; seed / 2147483647f }
        val tx = FloatArray(nPt); val ty = FloatArray(nPt)
        for (i in 0 until nPt) {
            var u = rnd() * tot; var k = 0
            while (u > per[k] && k < per.size - 1) { u -= per[k]; k++ }
            val r = rects[k]; var x: Float; var y: Float
            if (rnd() < .3f) {
                val cx = if (rnd() < .5f) r.left else r.right; val cy = if (rnd() < .5f) r.top else r.bottom
                val l = min(16f, r.width() / 4)
                if (rnd() < .5f) { x = cx + (if (cx == r.left) 1 else -1) * rnd() * l; y = cy } else { x = cx; y = cy + (if (cy == r.top) 1 else -1) * rnd() * l }
            } else if (u < r.width()) { x = r.left + u; y = r.top }
            else if (u < r.width() + r.height()) { x = r.right; y = r.top + u - r.width() }
            else if (u < 2 * r.width() + r.height()) { x = r.right - (u - r.width() - r.height()); y = r.bottom }
            else { x = r.left; y = r.bottom - (u - 2 * r.width() - r.height()) }
            tx[i] = x; ty[i] = y
        }
        val ip = (0 until nPt).sortedBy { ptsXY[2 * it] + .35f * ptsXY[2 * it + 1] }
        val it2 = (0 until nPt).sortedBy { tx[it] / vw + .35f * ty[it] / vh }
        val tg = FloatArray(nPt * 2)
        for (q in 0 until nPt) { val i = ip[q]; val s = it2[q]; tg[2 * i] = tx[s]; tg[2 * i + 1] = ty[s] }
        glBindBuffer(GL_ARRAY_BUFFER, bTgt); glBufferData(GL_ARRAY_BUFFER, tg.size * 4, floats(tg), GL_DYNAMIC_DRAW)
        tgtReady = 1f
    }

    // ---------- uniforms ----------
    private fun Prog.f(n: String, v: Float) { u[n]?.let { glUniform1f(it, v) } }
    private fun Prog.f2(n: String, a: Float, b: Float) { u[n]?.let { glUniform2f(it, a, b) } }
    private fun Prog.f3(n: String, a: Float, b: Float, c: Float) { u[n]?.let { glUniform3f(it, a, b, c) } }
    private fun Prog.i(n: String, v: Int) { u[n]?.let { glUniform1i(it, v) } }
    private fun attr(p: Prog, name: String, buf: FloatBuffer, size: Int): Int {
        val l = glGetAttribLocation(p.id, name); if (l < 0) return l
        glBindBuffer(GL_ARRAY_BUFFER, 0); glEnableVertexAttribArray(l); glVertexAttribPointer(l, size, GL_FLOAT, false, 0, buf); return l
    }
    private fun attr(p: Prog, name: String, vbo: Int, size: Int): Int {
        val l = glGetAttribLocation(p.id, name); if (l < 0) return l
        glBindBuffer(GL_ARRAY_BUFFER, vbo); glEnableVertexAttribArray(l); glVertexAttribPointer(l, size, GL_FLOAT, false, 0, 0); return l
    }
    private fun off(vararg l: Int) { for (x in l) if (x >= 0) glDisableVertexAttribArray(x); glBindBuffer(GL_ARRAY_BUFFER, 0) }

    // ---------- one frame ----------
    override fun onDrawFrame(unused: GL10?) {
        if (finished) { glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT); return }
        if (failed || !ready) { glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT); return }
        try { draw() } catch (e: Throwable) { fail(e) }
    }

    private fun fail(e: Throwable) {
        Log.w("FlightIntro", "entry scene off", e)
        failed = true; finished = true
        onError(e)
    }

    private fun draw() {
        val now = System.nanoTime()
        if (t0 < 0) t0 = now
        var t = (now - t0) / 1e9f + tShift
        if (skipRequested) { skipRequested = false; if (t < P.exit[0]) { tShift += P.exit[0] - t; t = P.exit[0] } }

        val d = viewDp; vw = d[0]; vh = d[1]; dpr = surfW / max(1f, vw)
        val rects = panels
        if (rects !== tgtFor && t < P.asm[0]) targets(rects)

        // layout (same as layout() in intro.js)
        val portrait = vh > vw * 1.1f
        val s0 = min(vw * (if (portrait) .9f else .62f) / LW, vh * (if (portrait) .5f else .6f) / LH)
        val lcx = vw / 2; val lcy = vh * (if (portrait) .43f else .44f)

        // camera: slow push-in through the build, a hard push and shake when the jet leaves
        val zoom = 1 + .05f * ss(P.L1[0], P.fly[0] + P.fly[1], t) + .14f * eout(ph(t, P.exit))
        val shake = (1 - ph(t, floatArrayOf(P.exit[0], .45f))) * (if (t > P.exit[0]) 1f else 0f) * 3.2f
        val S = s0 * zoom
        val fx = LW * .5f; val fy = LH * .52f
        val ox = lcx - fx * S + sin(t * 61) * shake; val oy = lcy - fy * S + cos(t * 53) * shake
        fun toSx(x: Float) = x * S + ox
        fun toSy(y: Float) = y * S + oy

        val pr = { a: FloatArray -> ph(t, a) * 1.22f }
        val p1 = pr(P.L1); val p2 = pr(P.L2); val p3 = pr(P.L3); val p4 = pr(P.L4); val p6 = pr(P.L6)
        // the jet
        val fu = ph(t, P.fly); val u = eio(fu)
        val k = .24f + .76f * u.pow(2.3f)
        val dist = u * FL; val pos = at(dist)
        val tang = dirAt(dist)
        val rot = lerpA(tang, head, ss(.86f, 1f, u)) - head
        val turn = abs(lerpA(dirAt(dist - 30), dirAt(dist + 30), 1f) - dirAt(dist - 30))
        val roll = 1 - min(.42f, turn * .9f) * (1 - ss(.85f, 1f, u))
        var p5 = if (fu <= 0) -1f else (dist - LAG * k - 10) / PL
        if (fu >= 1) p5 = 1 + (t - P.fly[0] - P.fly[1]) * 1.5f
        var occ = 0f
        if (fu > 0 && fu < 1) { var idx = path.arc.indexOfFirst { it >= dist }; if (idx < 0) idx = path.arc.size - 1; occ = behind[idx.coerceIn(0, behind.size - 1)] }
        // exit
        val ex = ph(t, P.exit); val exd = (ex * ex * 1.25f) * max(vw, vh) / S
        val jx = pos[0] + hdx * exd; val jy = pos[1] + hdy * exd; val jk = k * (1 + .9f * ex * ex)

        val bgA = ss(P.bg[0], P.bg[0] + P.bg[1], t) * (1 - ph(t, P.end))
        val green = ss(P.diss[0], P.asm[0] + P.asm[1] * .6f, t)
        val horSx = toSx(horX); val horSy = toSy(horY)
        val sparkI = exp(-((t - P.spark) / .12f).pow(2)) * 1.4f
        val burnSx = toSx(jx + hdx * tail * jk); val burnSy = toSy(jy + hdy * tail * jk)
        val burnI = (if (fu > 0) .35f else 0f) * (1 - ex) + .9f * ph(t, P.burn) * (1 - ex) + (if (fu > 0 && fu < 1) .1f * sin(t * 40) else 0f)
        val flash = .16f * exp(-((t - P.exit[0] - .12f) / .1f).pow(2))

        glViewport(0, 0, surfW, surfH); glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT)
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)

        // background
        bg!!.let { p ->
            glUseProgram(p.id); val la = attr(p, "a", tri, 2)
            p.f2("u_res", vw, vh); p.f2("u_hor", horSx, horSy); p.f("u_w", LW * S)
            p.f("u_a", bgA); p.f("u_glow", ss(P.L1[0], P.L3[0] + P.L3[1], t) * (1 - green)); p.f("u_t", t); p.f("u_flash", flash); p.f("u_green", green * .9f)
            p.f3("u_l1", horSx, horSy, sparkI); p.f3("u_c1", .8f, .9f, 1f)
            p.f3("u_l2", burnSx, burnSy, burnI * (if (fu > 0) 1f else 0f)); p.f3("u_c2", 1f, .55f, .2f)
            glDrawArrays(GL_TRIANGLES, 0, 3); off(la)
        }

        // logo
        val logoA = 1 - ss(P.end[0] - .2f, P.end[0] + .1f, t)
        logo!!.let { p ->
            glUseProgram(p.id); val la = attr(p, "a", quad, 2)
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, tCol); p.i("u_col", 0)
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, tMeta); p.i("u_meta", 1)
            p.f2("u_size", LW, LH); p.f3("u_xf", S, ox, oy); p.f2("u_res", vw, vh)
            p.f("u_p1", p1); p.f("u_p2", p2); p.f("u_p3", p3); p.f("u_p4", p4); p.f("u_p5", p5); p.f("u_p6", p6)
            p.f("u_t", t); p.f("u_glint", -.3f + 1.6f * ph(t, P.glint)); p.f("u_span", LW + LH * .6f)
            val dissU = -.15f + 1.3f * ph(t, P.diss); p.f("u_diss", if (t < P.diss[0]) -9f else dissU)
            p.f2("u_jet", jcx, jcy); p.f2("u_dir", hdx, hdy); p.f("u_a", logoA)
            glDrawArrays(GL_TRIANGLES, 0, 6); off(la)
        }

        // jet + afterburner sprite (ghost copies while it leaves)
        val sp = spr!!
        if (fu > 0) {
            val p = sp
            glUseProgram(p.id); val la = attr(p, "a", quad, 2)
            p.f3("u_xf", S, ox, oy); p.f2("u_res", vw, vh); p.f2("u_sz", jw, jh); p.f2("u_piv", jcx - jx0, jcy - jy0)
            p.f2("u_sd", hdx, hdy); p.f2("u_lsize", LW, LH); p.f("u_p3", p3)
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, tCol); p.i("u_col", 1)
            glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, tMeta); p.i("u_meta", 2)
            glActiveTexture(GL_TEXTURE0); p.i("u_tex", 0)
            val drawJet = { gx: Float, gy: Float, a: Float, ghost: Boolean ->
                p.f2("u_pos", gx, gy); p.f("u_rot", rot); p.f("u_occ", if (ghost) 0f else occ)
                // afterburner first, stretched from the nozzle
                val fl = 1 + .06f * sin(t * 47) + .05f * sin(t * 29 + 1.3f)
                val str = (if (fu < 1) 1.15f else 1f) * fl + 1.1f * ph(t, P.burn) + 1.6f * ex
                p.f2("u_sc", jk, jk * roll)
                p.f2("u_piv", jcx - jx0 + hdx * tail, jcy - jy0 + hdy * tail)
                val nx = hdx * tail * jk; val ny = hdy * tail * jk * roll; val cs = cos(rot); val sn = sin(rot)
                p.f2("u_pos", gx + nx * cs - ny * sn, gy + nx * sn + ny * cs)
                p.f("u_str", str); p.f("u_glow", .25f + .9f * ph(t, P.burn)); p.f("u_a", a)
                glBindTexture(GL_TEXTURE_2D, tBurn); glBlendFunc(GL_ONE, GL_ONE); glDrawArrays(GL_TRIANGLES, 0, 6)
                glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
                p.f2("u_piv", jcx - jx0, jcy - jy0); p.f2("u_pos", gx, gy); p.f("u_str", 1f); p.f("u_glow", 0f); p.f("u_a", a)
                glBindTexture(GL_TEXTURE_2D, tJet); glDrawArrays(GL_TRIANGLES, 0, 6)
            }
            val jetA = 1 - ss(.55f, .95f, ex)
            if (ex > 0) for ((back, a) in listOf(.16f to .18f, .09f to .32f, .05f to .5f)) drawJet(jx - hdx * exd * back * 2.2f, jy - hdy * exd * back * 2.2f, a * jetA, true)
            drawJet(jx, jy, jetA, false)
            off(la)
        }

        // particles
        if (nPt > 0) {
            val p = pt!!
            glUseProgram(p.id); glBlendFunc(GL_ONE, GL_ONE)
            val l1 = attr(p, "a_p", bPos, 2); val l2 = attr(p, "a_c", bCol, 3); val l3 = attr(p, "a_m", bMeta, 4); val l4 = attr(p, "a_g", bTgt, 2)
            p.f3("u_xf", S, ox, oy); p.f2("u_res", vw, vh); p.f("u_dpr", dpr); p.f("u_sz", dpr * max(.8f, min(1.7f, S * 3.2f)))
            p.f("u_p1", p1); p.f("u_p2", p2); p.f("u_p3", p3); p.f("u_p4", p4); p.f("u_p5", p5); p.f("u_p6", p6)
            p.f("u_d1", P.L1[1]); p.f("u_d2", P.L2[1]); p.f("u_d3", P.L3[1]); p.f("u_d4", P.L4[1]); p.f("u_d5", P.fly[1] * .6f); p.f("u_d6", P.L6[1])
            p.f("u_t", t); p.f("u_sparks", 1f); p.f("u_hc", horX)
            p.f("u_dT0", P.diss[0]); p.f("u_dDur", P.diss[1]); p.f("u_aT0", P.asm[0]); p.f("u_aDur", P.asm[1]); p.f("u_eT0", P.end[0])
            p.f("u_span", LW + LH * .6f); p.f("u_tgt", tgtReady); p.f2("u_jet", jcx, jcy); p.f2("u_dir", hdx, hdy); p.f2("u_rc", ringX, ringY)
            glDrawArrays(GL_POINTS, 0, nPt)
            off(l1, l2, l3, l4); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        }

        // flat screen-space sprites: wordmark under the logo, SKIP label
        fun flat(texId: Int, x: Float, y: Float, w: Float, h: Float, sx: Float, a: Float, glow: Float) {
            val p = sp
            glUseProgram(p.id); val la = attr(p, "a", quad, 2)
            p.f3("u_xf", 1f, 0f, 0f); p.f2("u_res", vw, vh); p.f2("u_sz", w, h); p.f2("u_piv", w / 2, 0f); p.f2("u_pos", x, y)
            p.f2("u_sc", sx, 1f); p.f2("u_sd", 1f, 0f); p.f("u_str", 1f); p.f("u_rot", 0f); p.f2("u_lsize", 1f, 1f)
            p.f("u_occ", 0f); p.f("u_glow", glow); p.f("u_a", a); p.f("u_p3", 0f)
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, tCol); p.i("u_col", 1)
            glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, tMeta); p.i("u_meta", 2)
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texId); p.i("u_tex", 0)
            glDrawArrays(GL_TRIANGLES, 0, 6); off(la)
        }
        val wa = ss(P.word[0], P.word[0] + P.word[1], t) * (1 - ph(t, P.wordOut))
        if (wa > 0) {
            val w = LW * S * .66f; val h = w * wordH / wordW; val wk = eout(ph(t, P.word))
            // the web version blurs in; here a soft extra copy stands in for the blur and glow
            flat(tWord, toSx(LW / 2), toSy(LH) + 14, w, h, 1.12f - .12f * wk, wa * (1 - wk) * .45f, .35f)
            flat(tWord, toSx(LW / 2), toSy(LH) + 14, w, h, 1.12f - .12f * wk, wa * (.35f + .65f * wk), 0f)
        }
        if (t < P.exit[0] + .3f) flat(tSkip, vw - 22 - skipW / 2, vh - 22 - skipH - bottomInsetDp, skipW, skipH, 1f, 1f - ph(t, floatArrayOf(P.exit[0], .3f)), 0f)

        if (t >= P.boot && !booted) { booted = true; onBoot() }
        if (t >= P.done) { finished = true; onDone() }
    }

    /** Navigation bar height in dp, so the SKIP label sits above it. */
    @Volatile var bottomInsetDp = 0f
}
