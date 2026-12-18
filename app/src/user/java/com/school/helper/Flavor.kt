package com.school.helper

import android.app.Activity
import android.webkit.WebView

/** Пользовательская версия: ник/ID и проверка бана. */
object Flavor {
    const val IS_ADMIN = false

    fun attach(act: Activity, web: WebView) {
        Identity.askNickIfNeeded(act)
        BanGuard.attach(act, web)
    }

    fun onResume(act: Activity) {
        BanGuard.check(act)
    }

    fun onLogo(act: Activity) {
        Identity.showCard(act)
    }
}
