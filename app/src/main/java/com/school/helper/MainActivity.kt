package com.school.helper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Base64
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File

class Bridge(private val ctx: Context) {
    @JavascriptInterface
    fun save(json: String) {
        ctx.getSharedPreferences("sched", Context.MODE_PRIVATE).edit().putString("json", json).apply()
        ScheduleWidget.updateAll(ctx)
    }

    private fun prefs() = ctx.getSharedPreferences("sched", Context.MODE_PRIVATE)
    private fun bgFile() = File(ctx.filesDir, "widget_bg.jpg")

    /** Свой фон виджета: картинка приходит из панели настроек в base64 (JPEG). */
    @JavascriptInterface
    fun setWidgetBg(b64: String): Boolean = try {
        bgFile().writeBytes(Base64.decode(b64, Base64.DEFAULT))
        ScheduleWidget.updateAll(ctx)
        true
    } catch (e: Throwable) {
        false
    }

    @JavascriptInterface
    fun clearWidgetBg() {
        bgFile().delete()
        ScheduleWidget.updateAll(ctx)
    }

    /** Эффекты фона виджета: {"dim":0-90,"blur":0-20,"mono":true/false}. */
    @JavascriptInterface
    fun setWidgetFx(json: String) {
        prefs().edit().putString("wfx", json).apply()
        ScheduleWidget.updateAll(ctx)
    }

    @JavascriptInterface
    fun getWidgetFx(): String = try {
        JSONObject(prefs().getString("wfx", null) ?: "{}").put("hasBg", bgFile().exists()).toString()
    } catch (e: Throwable) {
        "{}"
    }

    private val b11Pkg = "com.viktor.dnevnik.school"
    private val b11Asset = "base11.apk"

    private fun b11Installed(): Boolean = try {
        ctx.packageManager.getPackageInfo(b11Pkg, 0); true
    } catch (e: Throwable) { false }

    private fun b11HasAsset(): Boolean = try {
        ctx.assets.open(b11Asset).close(); true
    } catch (e: Throwable) { false }

    /** installed / ready (APK лежит в assets) / missing */
    @JavascriptInterface
    fun base11State(): String = when {
        b11Installed() -> "installed"
        b11HasAsset() -> "ready"
        else -> "missing"
    }

    @JavascriptInterface
    fun base11Open(): Boolean {
        return try {
            val launch = ctx.packageManager.getLaunchIntentForPackage(b11Pkg)
            if (launch == null) {
                false
            } else {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(launch)
                true
            }
        } catch (e: Throwable) {
            false
        }
    }

    @JavascriptInterface
    fun base11Install(): String = try {
        if (!b11HasAsset()) {
            "missing"
        } else if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "permission"
        } else {
            val f = File(ctx.cacheDir, "base11.apk")
            ctx.assets.open(b11Asset).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "started"
        }
    } catch (e: Throwable) { "error" }
}

/** Мост для длинного нажатия на значок «Ш»: пользователю открывает карточку с ID, админу — панель. */
class IdBridge(private val act: Activity) {
    @JavascriptInterface
    fun open() {
        act.runOnUiThread { Flavor.onLogo(act) }
    }
}

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null

    private val pushJs = """
        (function(){
          window.__shpPush = function(){
            try {
              var L = window.__shpLS || localStorage, w = L.getItem('shp.week');
              var v = w ? JSON.stringify({week: JSON.parse(w)}) : L.getItem('schoolScheduleApp.v1');
              if (v && v !== window.__shpLast) { window.__shpLast = v; AndroidBridge.save(v); }
            } catch (e) {}
          };
          if (!window.__shpTimer) window.__shpTimer = setInterval(window.__shpPush, 2000);
          window.__shpPush();
        })();
    """.trimIndent()

    /** Длинное нажатие (0,7 с) на значок «Ш» в шапке. */
    private val logoJs = """
        (function(){
          if (window.__idHook) return;
          var el = document.querySelector('.logo');
          if (!el) return;
          window.__idHook = 1;
          var t = null;
          function start(){ clearTimeout(t); t = setTimeout(function(){ IdBridge.open(); }, 700); }
          function stop(){ clearTimeout(t); }
          el.addEventListener('touchstart', start, {passive: true});
          ['touchend','touchmove','touchcancel'].forEach(function(n){ el.addEventListener(n, stop, {passive: true}); });
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        setContentView(web)
        web.setBackgroundColor(0xFF050505.toInt())
        window.attributes = window.attributes.apply { preferredRefreshRate = 60f }
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.allowFileAccess = false
        web.addJavascriptInterface(Bridge(applicationContext), "AndroidBridge")
        web.addJavascriptInterface(IdBridge(this), "IdBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(pushJs, null)
                view.evaluateJavascript(logoJs, null)
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                return try {
                    startActivityForResult(params.createIntent(), 1)
                    true
                } catch (e: Exception) {
                    chooser = null
                    false
                }
            }
        }
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        Flavor.attach(this, web)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1) {
            chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            chooser = null
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onResume() {
        super.onResume()
        Flavor.onResume(this)
    }

    override fun onPause() {
        super.onPause()
        web.evaluateJavascript("window.__shpPush && window.__shpPush();", null)
    }
}
