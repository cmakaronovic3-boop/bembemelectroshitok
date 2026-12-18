package com.school.helper

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.util.TimeZone

/**
 * Виджет «Дневника». Здесь только то, что умеет Kotlin и Android: провайдер виджета,
 * размер, будильник обновления, нажатие. Весь дизайн (тексты, точки, цифры, кадры секунд,
 * расписание) считает и рисует Python: app/src/main/python/design.py.
 *
 * Python возвращает набор PNG и описание, какую картинку в какой View положить.
 * Секунды идут сами: ViewFlipper листает 60 готовых кадров раз в секунду.
 */
class ScheduleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(context)
    override fun onEnabled(context: Context) = updateAll(context)
    override fun onDisabled(context: Context) = cancel(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            REFRESH,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> updateAll(context)
        }
    }

    companion object {
        const val REFRESH = "com.school.helper.REFRESH"

        /** Имена View, которыми оперирует Python (design.py), и их id в widget_schedule.xml. */
        private val VIEWS = mapOf(
            "w_label" to R.id.w_label, "w_pill" to R.id.w_pill,
            "w_name" to R.id.w_name, "w_meta" to R.id.w_meta,
            "w_prev_h" to R.id.w_prev_h, "w_prev_b" to R.id.w_prev_b,
            "w_next_h" to R.id.w_next_h, "w_next_b" to R.id.w_next_b,
            "w_prog" to R.id.w_prog, "w_clock_img" to R.id.w_clock_img,
            "w_cd_box" to R.id.w_cd_box, "w_cd_colon" to R.id.w_cd_colon,
            "w_cd_m1" to R.id.w_cd_m1, "w_cd_m2" to R.id.w_cd_m2,
            "w_cd_s1" to R.id.w_cd_s1, "w_cd_s2" to R.id.w_cd_s2,
            "w_ck_s1" to R.id.w_ck_s1, "w_ck_s2" to R.id.w_ck_s2,
            "w_bg" to R.id.w_bg, "w_border" to R.id.w_border
        )

        private fun python(c: Context): Python {
            if (!Python.isStarted()) Python.start(AndroidPlatform(c.applicationContext))
            return Python.getInstance()
        }

        private fun refreshIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
            c, 1, Intent(c, ScheduleWidget::class.java).setAction(REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        private fun cancel(c: Context) {
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(refreshIntent(c))
        }

        fun updateAll(c: Context) {
            try {
                doUpdate(c)
            } catch (t: Throwable) {
                android.util.Log.e("ScheduleWidget", "update failed", t)
                showMessage(c, "Ошибка: " + t.javaClass.simpleName + ": " + (t.message ?: "").take(300))
            }
        }

        private fun showMessage(c: Context, text: String) {
            try {
                val m = AppWidgetManager.getInstance(c)
                val ids = m.getAppWidgetIds(ComponentName(c, ScheduleWidget::class.java))
                val rv = RemoteViews(c.packageName, R.layout.widget_loading)
                rv.setTextViewText(R.id.w_msg, text)
                m.updateAppWidget(ids, rv)
            } catch (t: Throwable) {
                android.util.Log.e("ScheduleWidget", "fallback failed", t)
            }
        }

        private fun doUpdate(c: Context) {
            val manager = AppWidgetManager.getInstance(c)
            val ids = manager.getAppWidgetIds(ComponentName(c, ScheduleWidget::class.java))
            if (ids.isEmpty()) {
                cancel(c)
                return
            }

            // реальный размер виджета: дизайн подгоняется под него
            val opt = manager.getAppWidgetOptions(ids[0])
            val wDp = opt.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).let { if (it > 0) it else 300 }
            val hDp = opt.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).let { if (it > 0) it else 230 }
            val density = c.resources.displayMetrics.density

            val prefs = c.getSharedPreferences("sched", Context.MODE_PRIVATE)
            val raw = prefs.getString("json", null)
            val fx = prefs.getString("wfx", null) ?: ""
            val bgFile = java.io.File(c.filesDir, "widget_bg.jpg")
            val bgPath = if (bgFile.exists()) bgFile.absolutePath else ""
            val now = System.currentTimeMillis()
            val offset = TimeZone.getDefault().getOffset(now)

            // Python рисует всё
            val scene = python(c).getModule("design")
                .callAttr("render", raw, now, offset, wDp, hDp, density.toDouble(), bgPath, fx)
            val meta = JSONObject(scene.callAttr("__getitem__", "meta").toString())
            val bitmaps: List<Bitmap> = scene.callAttr("__getitem__", "png")!!.asList().map {
                val b = it.toJava(ByteArray::class.java)
                BitmapFactory.decodeByteArray(b, 0, b.size)
            }

            // Kotlin раскладывает готовое по виджету
            val rv = RemoteViews(c.packageName, R.layout.widget_schedule)

            val images = meta.getJSONObject("images")
            for (name in images.keys()) {
                rv.setImageViewBitmap(VIEWS.getValue(name), bitmaps[images.getInt(name)])
            }

            val frames = meta.getJSONObject("frames")
            for (name in frames.keys()) {
                val id = VIEWS.getValue(name)
                val list = frames.getJSONArray(name)
                rv.removeAllViews(id)
                for (i in 0 until list.length()) {
                    val f = RemoteViews(c.packageName, R.layout.widget_frame)
                    f.setImageViewBitmap(R.id.f_img, bitmaps[list.getInt(i)])
                    rv.addView(id, f)
                }
            }

            val show = meta.getJSONArray("show")
            for (i in 0 until show.length()) rv.setViewVisibility(VIEWS.getValue(show.getString(i)), View.VISIBLE)
            val hide = meta.getJSONArray("hide")
            for (i in 0 until hide.length()) rv.setViewVisibility(VIEWS.getValue(hide.getString(i)), View.GONE)

            rv.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            manager.updateAppWidget(ids, rv)

            // следующее обновление назначает Python: к концу урока или через минуту
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + meta.getLong("next_ms"),
                refreshIntent(c)
            )
        }
    }
}
