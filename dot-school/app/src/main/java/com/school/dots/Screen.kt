package com.school.dots
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.*
import com.chaquo.python.Python
import org.json.*
import kotlin.math.*

class Dot(var x: Float, var y: Float, var tx: Float, var ty: Float, var wait: Float) {
    var vx = 0f; var vy = 0f; var a = 0f; var ta = 1f
}

class Screen(ctx: Context) : View(ctx) {
    private val py = Python.getInstance().getModule("core")
    private val pref = ctx.getSharedPreferences("s", 0)
    private val d = resources.displayMetrics.density
    private val opts = listOf(
        "Появление" to listOf("Россыпь", "Волна", "Сразу"), "Пружина" to listOf("Пружина", "Мягко", "Резко", "Без"),
        "Скорость" to listOf("1", "1.6", "0", "0.6"), "Тема" to listOf("Тёмная", "Светлая"),
        "Цвет" to listOf("Акцент", "Красный", "Оранж", "Жёлтый", "Зелёный", "Синий", "Фиолет", "Розовый"),
        "Точка" to listOf("0.42", "0.50", "0.30"), "Размер" to listOf("1.0", "0.82", "0.66"), "Сетка" to listOf("Да", "Нет"),
        "Точек в полосе" to listOf("30", "45", "20"), "Высота полосы" to listOf("14", "20", "9"),
        "Блок капель" to listOf("300", "390", "220"), "Капель" to listOf("11", "16", "6"), "Домашка" to listOf("Капли", "Список"))
    private val colors = listOf("#4FD1C5", "#FF5A5F", "#FF9F43", "#F6C945", "#4CD964", "#4D8DFF", "#A66BFF", "#FF6FB5").map(Color::parseColor)
    private fun idx(i: Int) = pref.getInt("o$i", 0)
    private fun opt(i: Int) = opts[i].second[idx(i)]
    private var st = JSONObject(py.callAttr("state").toString())
    private var dots = mutableListOf<Dot>()
    private var shownP = 0f
    private var born = 0f
    private var last = 0L
    private var open = -1
    private val heights = FloatArray(16)
    private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
    private var contentH = 0f
    private val tick = object : Runnable {
        override fun run() {
            val n = JSONObject(py.callAttr("state").toString())
            if (n.getString("time") != st.getString("time")) morph(n.getString("time"))
            st = n; invalidate(); postDelayed(this, 1000)
        }
    }
    init { appear() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }

    private fun appear() {
        val a = JSONArray(py.callAttr("appear", st.getString("time"), idx(0)).toString())
        dots = MutableList(a.length()) { i ->
            val p = a.getJSONArray(i); fun f(k: Int) = p.getDouble(k).toFloat()
            Dot(f(0), f(1), f(2), f(3), f(4)).also { if (idx(0) == 2) it.a = 1f }
        }
        born = 0f
    }
    private fun morph(time: String) {
        val old = JSONArray(); dots.filter { it.ta > 0 }.also { dots = it.toMutableList() }.forEach { old.put(JSONArray().put(it.x.toDouble()).put(it.y.toDouble())) }
        val r = JSONArray(py.callAttr("morph", old.toString(), time).toString())
        dots = MutableList(r.length()) { i ->
            val p = r.getJSONArray(i); fun f(k: Int) = p.getDouble(k).toFloat()
            val from = p.getInt(0)
            (if (from >= 0) dots[from] else Dot(f(1), f(2), 0f, 0f, 0f)).also { it.tx = f(3); it.ty = f(4); it.ta = f(5) }
        }
    }
    private fun step(dt: Float): Boolean {
        val speed = opt(2).toFloat()
        val (z, k0) = listOf(.7f to 170f, 1f to 55f, .45f to 900f, 1f to 100000f)[idx(1)]
        val snap = speed == 0f || idx(1) == 3
        val k = if (snap) 0f else k0 / (speed * speed)
        var busy = false
        for (p in dots) {
            if (snap) { p.x = p.tx; p.y = p.ty; p.a = p.ta; continue }
            if (p.wait > 0) { p.wait -= dt / speed; busy = true; continue }
            repeat(8) {
                val h = dt / 8
                p.vx += (-k * (p.x - p.tx) - 2 * z * sqrt(k) * p.vx) * h; p.x += p.vx * h
                p.vy += (-k * (p.y - p.ty) - 2 * z * sqrt(k) * p.vy) * h; p.y += p.vy * h
            }
            p.a += (p.ta - p.a) * min(1f, dt * 8 / speed)
            if (abs(p.x - p.tx) + abs(p.y - p.ty) + abs(p.a - p.ta) + abs(p.vx) + abs(p.vy) > .02f) busy = true
        }
        val ease = if (speed == 0f) 1f else min(1f, dt * 6 / speed)
        val target = st.getDouble("progress").toFloat()
        shownP += (target - shownP) * ease; born += (1 - born) * ease
        for (i in heights.indices) {
            val t = if (i == open) 34f else 0f
            heights[i] += (t - heights[i]) * ease
            if (abs(t - heights[i]) > .2f) busy = true
        }
        return busy || born < .99f || abs(target - shownP) > .002f
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime(); val dt = min(.032f, (now - last) / 1e9f); last = now
        val busy = step(dt)
        val dark = idx(3) == 0
        val fg = if (dark) Color.WHITE else Color.BLACK
        val pale = (fg and 0xFFFFFF) or 0x22000000
        val acc = colors[idx(4)]
        c.drawColor(if (dark) Color.BLACK else Color.WHITE)
        hits.clear()
        val p = Paint(1)
        val line = Paint(1).apply { color = pale or 0x55000000; style = Paint.Style.STROKE; strokeWidth = 3 * d
            strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(.1f * d, 6 * d), 0f) }
        val m = 16 * d; val w = width - 2 * m
        fun rule(y: Float) = c.drawPath(Path().apply { moveTo(m, y); lineTo(m + w, y) }, line)

        val cell = w / 29 * opt(6).toFloat(); val left = (width - cell * 29) / 2; val top = 24 * d
        val rad = cell * opt(5).toFloat()
        if (idx(7) == 0) { p.color = pale; for (x in 0 until 29) for (y in 0 until 7) c.drawCircle(left + (x + .5f) * cell, top + (y + .5f) * cell, rad, p) }
        p.color = acc
        for (q in dots) { p.alpha = (255 * q.a.coerceIn(0f, 1f)).toInt(); c.drawCircle(left + (q.x + .5f) * cell, top + (q.y + .5f) * cell, rad * q.a.coerceIn(0f, 1f), p) }
        var y = top + 7 * cell + 20 * d
        dotText(c, st.getString("next"), m, y, 18 * d, fg); y += 34 * d
        val n = opt(8).toInt(); val r = min(opt(9).toFloat() * d / 2, w / n * .45f)
        for (i in 0 until n) { p.color = if (i < (shownP * n).roundToInt()) acc else pale; c.drawCircle(m + w / n * (i + .5f), y, r, p) }
        y += 24 * d; rule(y); y += 14 * d

        val ls = st.getJSONArray("lessons")
        for (i in 0 until ls.length()) {
            val l = ls.getJSONArray(i); val h = (30 + heights[i]) * d
            dotText(c, l.getString(0), m, y, 17 * d, fg)
            c.save(); c.clipRect(m, y + 28 * d, m + w, y + h)
            dotText(c, "${l.getString(1)}-${l.getString(2)}  ${l.getString(3)}", m, y + 32 * d, 15 * d, acc)
            c.restore()
            hits.add(RectF(m, y, m + w, y + h) to { open = if (open == i) -1 else i })
            y += h + 6 * d
        }
        rule(y); y += 14 * d

        val hw = st.getJSONArray("homework"); val shown = min(hw.length(), opt(11).toInt())
        val box = opt(10).toFloat() * d; val rows = (shown + 2) / 3
        for (i in 0 until shown) {
            val h = hw.getJSONArray(i); val days = h.getInt(1); val name = h.getString(0); val text = h.getString(2)
            val due = when { days < 0 -> "просрочено"; days == 0 -> "сегодня"; days == 1 -> "завтра"; else -> "через $days дн." }
            val show = { AlertDialog.Builder(context).setTitle("$name, $due").setMessage(text).show(); Unit }
            if (idx(12) == 1) {
                dotText(c, "$name: $due", m, y, 16 * d, acc); dotText(c, text.take(70), m, y + 22 * d, 11 * d, fg)
                hits.add(RectF(m, y, m + w, y + 44 * d) to show); y += 48 * d
            } else {
                val cx = m + w / 3 * (i % 3 + .5f); val cy = y + box / rows * (i / 3 + .55f)
                val size = (1.22f - days.coerceIn(0, 7) * .06f)
                val R = min(w / 8, box / rows / 3.2f) * size * born
                p.color = acc
                val s = R / 5
                if (s > 0) for (gx in -5..5) for (gy in -10..5) {
                    val inside = if (gy >= 0) gx * gx + gy * gy <= 25 else abs(gx) <= 5 * (1 + gy / 10f)
                    if (inside) c.drawCircle(cx + gx * s, cy + gy * s, s * .42f, p)
                }
                dotText(c, name, cx - w / 7, cy + R + 6 * d, 11 * d, fg)
                hits.add(RectF(cx - w / 6, cy - 2 * R, cx + w / 6, cy + R + 20 * d) to show)
            }
        }
        if (idx(12) == 0) y += box
        if (hw.length() > shown) { dotText(c, "и ещё ${hw.length() - shown}", m, y, 14 * d, fg); y += 24 * d }
        rule(y); y += 16 * d

        opts.indices.forEach { i ->
            dotText(c, "${opts[i].first}: ${opt(i)}", m, y, 15 * d, fg)
            hits.add(RectF(m, y - 6 * d, m + w, y + 26 * d) to {
                pref.edit().putInt("o$i", (idx(i) + 1) % opts[i].second.size).apply()
                if (i == 0 || i == 2) appear()
                if (i == 3 || i == 4) NextWidget.refresh(context)
            })
            y += 34 * d
        }
        if (abs(y + m - contentH) > 1) { contentH = y + m; post { requestLayout() } }
        if (busy) postInvalidateOnAnimation()
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), max(contentH.toInt(), MeasureSpec.getSize(h)))
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) hits.firstOrNull { it.first.contains(e.x, e.y) }?.let { it.second(); last = System.nanoTime(); invalidate() }
        return true
    }
}
