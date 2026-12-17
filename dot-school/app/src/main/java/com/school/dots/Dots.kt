package com.school.dots
import android.graphics.*

private val cache = HashMap<String, List<Pair<Int, Int>>>()

fun dotText(c: Canvas, s: String, x: Float, y: Float, h: Float, color: Int) {
    val pts = cache.getOrPut(s) {
        val src = Paint().apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD }
        val b = Bitmap.createBitmap(src.measureText(s).toInt() + 2, 17, Bitmap.Config.ARGB_8888)
        Canvas(b).drawText(s, 0f, 13f, src)
        val out = ArrayList<Pair<Int, Int>>()
        for (i in 0 until b.width) for (j in 0 until b.height) if (Color.alpha(b.getPixel(i, j)) > 100) out.add(i to j)
        b.recycle(); out
    }
    val cell = h / 13f
    val p = Paint(1).apply { this.color = color }
    for ((i, j) in pts) c.drawCircle(x + i * cell, y + j * cell, cell * .46f, p)
}
