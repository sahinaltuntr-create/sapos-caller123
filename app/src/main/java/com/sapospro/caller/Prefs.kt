package com.sapospro.caller

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Prefs {
    private const val FILE = "sapos_caller_prefs"
    private const val KEY_URL = "server_url"
    private const val KEY_LINE = "line_name"
    private const val KEY_ENABLED = "service_enabled"
    private const val KEY_LOGS = "call_logs"

    fun getServerUrl(ctx: Context): String {
        val raw = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_URL, "http://192.168.1.100:3000") ?: "http://192.168.1.100:3000"
        return normalizeUrl(raw)
    }

    fun setServerUrl(ctx: Context, url: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_URL, normalizeUrl(url)).apply()
    }

    fun getLineName(ctx: Context): String {
        return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_LINE, "Cep Hattı") ?: "Cep Hattı"
    }

    fun setLineName(ctx: Context, line: String) {
        val clean = line.trim().ifEmpty { "Cep Hattı" }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_LINE, clean).apply()
    }

    fun isEnabled(ctx: Context): Boolean {
        return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun normalizeUrl(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (u.isEmpty()) return "http://192.168.1.100:3000"
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "http://$u"
        }
        return u
    }

    fun addLog(ctx: Context, phone: String, ok: Boolean, detail: String) {
        val prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_LOGS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date())
        val item = JSONObject()
            .put("time", timeStr)
            .put("phone", phone)
            .put("ok", ok)
            .put("detail", detail)

        val next = JSONArray()
        next.put(item)
        val maxKeep = 20
        for (i in 0 until minOf(arr.length(), maxKeep - 1)) {
            next.put(arr.get(i))
        }
        prefs.edit().putString(KEY_LOGS, next.toString()).apply()
    }

    fun getLogsText(ctx: Context): String {
        val prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_LOGS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        if (arr.length() == 0) return "Henüz aktarılan arama yok."
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val mark = if (o.optBoolean("ok")) "OK" else "HATA"
            sb.append("[").append(o.optString("time")).append("] ")
                .append(o.optString("phone"))
                .append("  ->  ").append(mark)
            val det = o.optString("detail")
            if (det.isNotEmpty()) sb.append(" (").append(det).append(")")
            if (i < arr.length() - 1) sb.append("
")
        }
        return sb.toString()
    }

    fun clearLogs(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOGS, "[]").apply()
    }
}
