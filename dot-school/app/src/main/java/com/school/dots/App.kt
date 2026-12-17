package com.school.dots
import android.app.*
import android.appwidget.*
import android.content.*
import android.graphics.*
import android.os.Bundle
import android.widget.*
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject

fun startPy(c: Context) { if (!Python.isStarted()) Python.start(AndroidPlatform(c.applicationContext)) }

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); startPy(this)
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(Screen(context)) })
    }
}

class NextWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        startPy(c)
        val pref = c.getSharedPreferences("s", 0); val dark = pref.getInt("o3", 0) == 0
        val fg = if (dark) Color.WHITE else Color.BLACK
        val b = Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888); val k = Canvas(b)
        k.drawColor(if (dark) Color.BLACK else Color.WHITE)
        dotText(k, "Следующий урок", 24f, 24f, 34f, fg)
        dotText(k, JSONObject(Python.getInstance().getModule("core").callAttr("state").toString()).getString("next"), 24f, 120f, 46f, fg)
        k.drawPath(Path().apply { moveTo(24f, 95f); lineTo(576f, 95f) }, Paint(1).apply { color = fg; style = Paint.Style.STROKE
            strokeWidth = 7f; strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(.1f, 16f), 0f) })
        val v = RemoteViews(c.packageName, R.layout.widget).apply {
            setImageViewBitmap(R.id.img, b)
            setOnClickPendingIntent(R.id.img, PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
        ids.forEach { m.updateAppWidget(it, v) }
    }
    companion object {
        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            NextWidget().onUpdate(c, m, m.getAppWidgetIds(ComponentName(c, NextWidget::class.java)))
        }
    }
}
