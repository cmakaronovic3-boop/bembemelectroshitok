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
 * Мост админ-панели. Все действия с репозиторием идут через Composio REST API
 * (POST /api/v3/tools/execute/{tool_slug}). Ключ Composio вводится в настройках панели
 * и хранится только на этом телефоне — в APK его нет.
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
        .put("account", cfg("account"))
        .put("userId", cfg("userId"))
        .put("hasKey", cfg("key").isNotEmpty())
        .toString()

    @JavascriptInterface
    fun saveConfig(json: String) {
        val j = JSONObject(json)
        val e = prefs.edit()
        for (k in listOf("owner", "repo", "branch", "account", "userId")) {
            if (j.has(k)) e.putString(k, j.optString(k).trim())
        }
        val key = j.optString("key").trim()
        if (key.isNotEmpty()) e.putString("key", key)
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

    // ---------- Composio ----------

    private fun err(msg: String): JSONObject = JSONObject().put("ok", false).put("error", msg)

    private fun exec(slug: String, args: JSONObject): JSONObject {
        val key = cfg("key")
        if (key.isEmpty()) throw IllegalStateException("Не задан Composio API key (вкладка «Настройки»)")
        val body = JSONObject().put("arguments", args)
        if (cfg("account").isNotEmpty()) body.put("connected_account_id", cfg("account"))
        if (cfg("userId").isNotEmpty()) body.put("user_id", cfg("userId"))
        val conn = URL("https://backend.composio.dev/api/v3/tools/execute/" + slug).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 40000
        conn.setRequestProperty("x-api-key", key)
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        val j = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
        j.put("_http", code)
        return j
    }

    private fun ok(j: JSONObject): Boolean {
        val succ = if (j.has("successful")) j.optBoolean("successful") else true
        return succ && j.isNull("error") && j.optInt("_http") in 200..299
    }

    private fun errText(j: JSONObject): String {
        val e = j.opt("error")
        val t = if (e is JSONObject) e.optString("message") else if (e == null || e == JSONObject.NULL) "" else e.toString()
        return if (t.isBlank()) "Ошибка Composio (HTTP " + j.optInt("_http") + ")" else t
    }

    private fun findFile(o: Any?): JSONObject? {
        if (o is JSONObject) {
            if (o.opt("content") is String && o.optString("encoding") == "base64") return o
            val it = o.keys()
            while (it.hasNext()) {
                val r = findFile(o.opt(it.next()))
                if (r != null) return r
            }
        } else if (o is JSONArray) {
            for (i in 0 until o.length()) {
                val r = findFile(o.opt(i))
                if (r != null) return r
            }
        }
        return null
    }

    private fun findReleases(o: Any?): JSONArray? {
        if (o is JSONArray) {
            val first = o.optJSONObject(0)
            if (o.length() == 0 || (first != null && (first.has("assets") || first.has("tag_name")))) return o
            for (i in 0 until o.length()) {
                val r = findReleases(o.opt(i))
                if (r != null) return r
            }
        } else if (o is JSONObject) {
            val it = o.keys()
            while (it.hasNext()) {
                val r = findReleases(o.opt(it.next()))
                if (r != null) return r
            }
        }
        return null
    }

    private fun iso(): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date())
    }

    // ---------- операции ----------

    private fun verify(): JSONObject {
        val j = exec("GITHUB_GET_A_REPOSITORY", JSONObject().put("owner", owner()).put("repo", repo()))
        return if (ok(j)) JSONObject().put("ok", true).put("msg", "Подключено: " + owner() + "/" + repo())
        else err(errText(j))
    }

    private fun loadBans(): JSONObject {
        val j = exec(
            "GITHUB_GET_REPOSITORY_CONTENT",
            JSONObject().put("owner", owner()).put("repo", repo()).put("path", "bans.json").put("ref", branch())
        )
        if (!ok(j)) {
            val t = errText(j)
            return if (t.contains("404") || t.contains("not found", true))
                JSONObject().put("ok", true).put("bans", JSONArray())
            else err(t)
        }
        val f = findFile(j.opt("data")) ?: return err("Не удалось прочитать bans.json")
        val txt = String(Base64.decode(f.getString("content"), Base64.DEFAULT), Charsets.UTF_8)
        val bans = JSONObject(txt).optJSONArray("bans") ?: JSONArray()
        return JSONObject().put("ok", true).put("bans", bans)
    }

    private fun saveBans(p: JSONObject): JSONObject {
        val bans = p.optJSONArray("bans") ?: JSONArray()
        val text = JSONObject().put("v", 1).put("updated", iso()).put("bans", bans).toString(2)
        val j = exec(
            "GITHUB_CREATE_OR_UPDATE_FILE_CONTENTS",
            JSONObject()
                .put("owner", owner())
                .put("repo", repo())
                .put("path", "bans.json")
                .put("branch", branch())
                .put("message", p.optString("message", "Обновление списка банов"))
                .put("content", text)
        )
        return if (ok(j)) JSONObject().put("ok", true) else err(errText(j))
    }

    private fun stats(): JSONObject {
        val j = exec("GITHUB_LIST_RELEASES", JSONObject().put("owner", owner()).put("repo", repo()).put("per_page", 100))
        if (!ok(j)) return err(errText(j))
        val arr = findReleases(j.opt("data")) ?: JSONArray()
        val list = JSONArray()
        var total = 0
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val assets = r.optJSONArray("assets") ?: JSONArray()
            var n = 0
            for (k in 0 until assets.length()) {
                val a = assets.optJSONObject(k) ?: continue
                if (a.optString("name").endsWith(".apk")) n += a.optInt("download_count")
            }
            total += n
            list.put(
                JSONObject()
                    .put("tag", r.optString("tag_name"))
                    .put("name", r.optString("name"))
                    .put("date", r.optString("published_at"))
                    .put("downloads", n)
            )
        }
        return JSONObject().put("ok", true).put("total", total).put("releases", list)
    }
}
