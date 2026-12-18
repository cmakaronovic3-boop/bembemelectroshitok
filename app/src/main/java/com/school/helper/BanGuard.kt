package com.school.helper

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Проверка бана для пользовательской версии. Список лежит в bans.json в репозитории;
 * без интернета действует последнее известное состояние.
 */
object BanGuard {
    private const val BANS_URL =
        "https://raw.githubusercontent.com/cmakaronovic3-boop/bembemelectroshitok/main/bans.json"
    private const val PREFS = "banguard"

    private var web: WebView? = null
    private var dialog: AlertDialog? = null

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun attach(act: Activity, w: WebView) {
        web = w
        if (prefs(act).getBoolean("banned", false)) show(act, prefs(act).getString("reason", ""))
    }

    fun check(act: Activity) {
        val app = act.applicationContext
        Thread {
            try {
                val conn = URL(BANS_URL + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Cache-Control", "no-cache")
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val bans = JSONObject(text).optJSONArray("bans") ?: JSONArray()
                    val me = Identity.deviceId(app)
                    var banned = false
                    var reason = ""
                    for (i in 0 until bans.length()) {
                        val b = bans.optJSONObject(i) ?: continue
                        if (Identity.normalize(b.optString("id")) == me) {
                            banned = true
                            reason = b.optString("reason")
                            break
                        }
                    }
                    prefs(app).edit().putBoolean("banned", banned).putString("reason", reason).apply()
                    act.runOnUiThread { if (banned) show(act, reason) else hide() }
                }
                conn.disconnect()
            } catch (e: Exception) {
                // нет сети — остаётся последнее известное состояние
            }
        }.start()
    }

    private fun show(act: Activity, reason: String?) {
        if (act.isFinishing) return
        web?.visibility = View.INVISIBLE
        if (dialog?.isShowing == true) return
        val msg = StringBuilder("Администратор ограничил доступ к приложению.")
        if (!reason.isNullOrBlank()) msg.append("\n\nПричина: ").append(reason)
        msg.append("\n\nТвой ID: ").append(Identity.pretty(Identity.deviceId(act)))
        dialog = AlertDialog.Builder(act)
            .setTitle("Доступ закрыт")
            .setMessage(msg.toString())
            .setCancelable(false)
            .setPositiveButton("Закрыть") { _, _ -> act.finishAffinity() }
            .show()
    }

    private fun hide() {
        dialog?.dismiss()
        dialog = null
        web?.visibility = View.VISIBLE
    }
}
