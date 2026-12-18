package com.school.helper

import android.app.Activity
import android.content.Intent
import android.view.Gravity
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout

/** Админ-версия: без проверки бана, плюс кнопка входа в админ-панель. */
object Flavor {
    const val IS_ADMIN = true

    fun attach(act: Activity, web: WebView) {
        val d = act.resources.displayMetrics.density
        val btn = Button(act)
        btn.text = "🛡 Админ"
        btn.isAllCaps = false
        btn.alpha = 0.85f
        btn.setOnClickListener { onLogo(act) }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            (40 * d).toInt(),
            Gravity.BOTTOM or Gravity.END
        )
        lp.setMargins(0, 0, (12 * d).toInt(), (24 * d).toInt())
        act.addContentView(btn, lp)
    }

    fun onResume(act: Activity) {}

    fun onLogo(act: Activity) {
        act.startActivity(Intent(act, AdminActivity::class.java))
    }
}
