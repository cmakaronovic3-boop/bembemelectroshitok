package com.school.helper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.security.MessageDigest

/**
 * Ник и короткий ID устройства. Всё хранится только на телефоне и никуда не отправляется:
 * ID нужен, чтобы сверить его со списком банов и чтобы пользователь мог сам назвать его админу.
 */
object Identity {
    private const val PREFS = "identity"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 10 символов (A–F, 0–9) из SHA-256(ANDROID_ID). */
    fun deviceId(c: Context): String {
        val raw = Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val d = MessageDigest.getInstance("SHA-256").digest(("shp:" + raw).toByteArray())
        val sb = StringBuilder()
        for (b in d) sb.append(String.format("%02X", b))
        return sb.substring(0, 10)
    }

    /** A1B2C-3D4E5 */
    fun pretty(id: String): String = id.chunked(5).joinToString("-")

    fun normalize(s: String): String = s.uppercase().filter { it.isLetterOrDigit() }

    fun nick(c: Context): String = prefs(c).getString("nick", "") ?: ""

    private fun setNick(c: Context, n: String) {
        prefs(c).edit().putString("nick", n.trim().take(24)).putBoolean("asked", true).apply()
    }

    fun askNickIfNeeded(act: Activity) {
        if (!prefs(act).getBoolean("asked", false)) showCard(act, true)
    }

    fun showCard(act: Activity, first: Boolean = false) {
        val d = act.resources.displayMetrics.density
        val pad = (20 * d).toInt()
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(pad, pad / 2, pad, 0)

        val info = TextView(act)
        info.textSize = 14f
        info.text = "Твой ID: " + pretty(deviceId(act)) +
            "\n\nНик и ID хранятся только на этом телефоне и никуда не отправляются. " +
            "ID нужен, чтобы администратор мог ограничить доступ, если ты сам его назовёшь." +
            "\n\nЭту карточку можно открыть снова: нажми и удержи значок «Ш» вверху."
        val input = EditText(act)
        input.hint = "Ник (необязательно)"
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.setSingleLine(true)
        input.setText(nick(act))
        box.addView(info)
        box.addView(input)

        val dlg = AlertDialog.Builder(act)
            .setTitle("Кто ты?")
            .setView(box)
            .setCancelable(!first)
            .setPositiveButton("Сохранить") { _, _ -> setNick(act, input.text.toString()) }
            .setNegativeButton(if (first) "Пропустить" else "Закрыть") { _, _ ->
                if (first) prefs(act).edit().putBoolean("asked", true).apply()
            }
            .setNeutralButton("Копировать ID", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ID", pretty(deviceId(act))))
                Toast.makeText(act, "ID скопирован", Toast.LENGTH_SHORT).show()
            }
        }
        dlg.show()
    }
}
