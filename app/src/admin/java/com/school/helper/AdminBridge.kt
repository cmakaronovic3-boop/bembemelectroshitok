package com.school.helper

import android.app.Activity
import android.content.Context
import android.util.Base64
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Мост админ-панели. Работает напрямую с GitHub API по токену, который вводится в настройках
 * панели и хранится только на этом телефоне (в APK его нет).
 */
class AdminBridge(private val act: Activity, private val post: (String) -> Unit) {

    private val prefs get() = act.getSharedPreferences("admin_cfg", Context.MODE_PRIVATE)

    private fun cfg(k: String, def: String = ""): String = prefs.getString(k, def) ?: def
    private fun owner() = cfg("owner", "cmakaronovic3-boop")
    private fun repo() = cfg("repo", "bembemelectroshitok")
    private fun branch() = cfg("branch", "main")

    @JavascriptInterface
    fun info(): String = JSONObject()
        .put("myId", Identity.pretty(Identity.deviceId(act)))
        .put("owner", owner())
        .put("repo", repo())
        .put("branch", branch())
        .put("hasToken", cfg("ghToken").isNotEmpty())
        .toString()

    @JavascriptInterface
    fun saveConfig(json: String) {
        val j = JSONObject(json)
        val e = prefs.edit()
        for (k in listOf("owner", "repo", "branch")) {
            if (j.has(k)) e.putString(k, j.optString(k).trim())
        }
        val t = j.optString("token").trim()
        if (t.isNotEmpty()) e.putString("ghToken", t)
        e.apply()
    }

    @JavascriptInterface
    fun close() {
        act.runOnUiThread { act.finish() }
    }

    @JavascriptInterface
    fun call(id: String, op: String, payload: String) {
        Thread {
            val res = try {
                val p = JSONObject(if (payload.isBlank()) "{}" else payload)
                when (op) {
                    "verify" -> verify()
                    "loadBans" -> loadBans()
                    "saveBans" -> saveBans(p)
                    "stats" -> stats()
                    else -> err("Неизвестная операция")
                }
            } catch (e: Exception) {
                err(e.message ?: e.javaClass.simpleName)
            }
            post("window.__adminCb(" + JSONObject.quote(id) + "," + JSONObject.quote(res.toString()) + ")")
        }.start()
    }

    // ---------- GitHub ----------

    private fun err(msg: String): JSONObject = JSONObject().put("ok", false).put("error", msg)

    private class Resp(val code: Int, val text: String)

    private fun gh(method: String, path: String, body: JSONObject? = null): Resp {
        val token = cfg("ghToken")
        if (token.isEmpty()) throw IllegalStateException("Не задан GitHub-токен (вкладка «Настройки»)")
        val conn = URL("https://api.github.com" + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.setRequestProperty("Authorization", "Bearer " + token)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "school-helper-admin")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return Resp(code, text)
    }

    private fun ghError(r: Resp): String {
        val m = try { JSONObject(r.text).optString("message") } catch (e: Exception) { "" }
        return when (r.code) {
            401 -> "GitHub не принял токен (401). Проверь токен."
            403 -> "Нет прав (403). У токена должно быть право Contents: Read and write. " + m
            404 -> "Не найдено (404). Проверь владельца, репозиторий и права токена."
            else -> "Ошибка GitHub (" + r.code + "). " + m
        }
    }

    private fun iso(): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date())
    }

    private fun filePath() = "/repos/" + owner() + "/" + repo() + "/contents/bans.json"

    // ---------- операции ----------

    private fun verify(): JSONObject {
        val r = gh("GET", "/repos/" + owner() + "/" + repo())
        if (r.code != 200) return err(ghError(r))
        val push = JSONObject(r.text).optJSONObject("permissions")?.optBoolean("push") ?: false
        return if (push) JSONObject().put("ok", true).put("msg", "Подключено: " + owner() + "/" + repo())
        else err("Токен видит репозиторий, но не может писать. Нужно право Contents: Read and write.")
    }

    private fun loadBans(): JSONObject {
        val r = gh("GET", filePath() + "?ref=" + branch())
        if (r.code == 404) return JSONObject().put("ok", true).put("bans", JSONArray())
        if (r.code != 200) return err(ghError(r))
        val content = JSONObject(r.text).optString("content")
        val txt = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
        val bans = JSONObject(txt).optJSONArray("bans") ?: JSONArray()
        return JSONObject().put("ok", true).put("bans", bans)
    }

    private fun saveBans(p: JSONObject): JSONObject {
        val bans = p.optJSONArray("bans") ?: JSONArray()
        val text = JSONObject().put("v", 1).put("updated", iso()).put("bans", bans).toString(2)
        val cur = gh("GET", filePath() + "?ref=" + branch())
        val body = JSONObject()
            .put("message", p.optString("message", "Обновление списка банов"))
            .put("content", Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            .put("branch", branch())
        if (cur.code == 200) body.put("sha", JSONObject(cur.text).optString("sha"))
        else if (cur.code != 404) return err(ghError(cur))
        val r = gh("PUT", filePath(), body)
        return if (r.code == 200 || r.code == 201) JSONObject().put("ok", true) else err(ghError(r))
    }

    private fun stats(): JSONObject {
        val r = gh("GET", "/repos/" + owner() + "/" + repo() + "/releases?per_page=100")
        if (r.code != 200) return err(ghError(r))
        val arr = JSONArray(r.text)
        val list = JSONArray()
        var total = 0
        for (i in 0 until arr.length()) {
            val x = arr.optJSONObject(i) ?: continue
            val assets = x.optJSONArray("assets") ?: JSONArray()
            var n = 0
            for (k in 0 until assets.length()) {
                val a = assets.optJSONObject(k) ?: continue
                if (a.optString("name").endsWith(".apk")) n += a.optInt("download_count")
            }
            total += n
            list.put(
                JSONObject()
                    .put("tag", x.optString("tag_name"))
                    .put("name", x.optString("name"))
                    .put("date", x.optString("published_at"))
                    .put("downloads", n)
            )
        }
        return JSONObject().put("ok", true).put("total", total).put("releases", list)
    }
}
