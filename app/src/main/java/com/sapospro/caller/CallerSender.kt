package com.sapospro.caller

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object CallerSender {
    const val ACTION_LOG_UPDATED = "com.sapospro.caller.LOG_UPDATED"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun ping(serverUrl: String, callback: (Boolean, String) -> Unit) {
        executor.execute {
            val base = Prefs.normalizeUrl(serverUrl)
            try {
                val url = URL("$base/api/caller-id?ping=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4000
                    readTimeout = 4000
                }
                val code = conn.responseCode
                val body = readBody(conn)
                conn.disconnect()
                if (code in 200..299) {
                    val biz = try {
                        JSONObject(body).optString("businessName", "SaPOS")
                    } catch (_: Exception) { "SaPOS" }
                    mainHandler.post { callback(true, "Bağlandı: $biz (HTTP $code)") }
                } else {
                    mainHandler.post { callback(false, "Sunucu yanıtı: HTTP $code") }
                }
            } catch (e: Exception) {
                mainHandler.post { callback(false, "Bağlantı hatası: ${e.message ?: "Erişilemedi"}") }
            }
        }
    }

    fun sendCall(
        ctx: Context,
        rawPhone: String,
        lineOverride: String? = null,
        callback: ((Boolean, String) -> Unit)? = null
    ) {
        val appCtx = ctx.applicationContext
        val cleanPhone = rawPhone.trim()
        if (cleanPhone.isEmpty()) return

        executor.execute {
            val base = Prefs.getServerUrl(appCtx)
            val line = (lineOverride ?: Prefs.getLineName(appCtx)).trim().ifEmpty { "Cep Hattı" }
            val encPhone = URLEncoder.encode(cleanPhone, "UTF-8")
            val encLine = URLEncoder.encode(line, "UTF-8")
            val targetUrl = "$base/api/caller-id?phone=$encPhone&line=$encLine"

            var ok = false
            var msg = ""
            for (attempt in 1..2) {
                try {
                    val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 4000
                        readTimeout = 4000
                    }
                    val code = conn.responseCode
                    conn.disconnect()
                    if (code in 200..299) {
                        ok = true
                        msg = "Kasaya iletildi"
                        break
                    } else {
                        msg = "HTTP $code"
                    }
                } catch (e: Exception) {
                    msg = e.message ?: "Ağ hatası"
                }
                if (attempt == 1) {
                    try { Thread.sleep(600) } catch (_: InterruptedException) {}
                }
            }

            Prefs.addLog(appCtx, cleanPhone, ok, msg)
            appCtx.sendBroadcast(Intent(ACTION_LOG_UPDATED).setPackage(appCtx.packageName))
            if (callback != null) {
                mainHandler.post { callback(ok, msg) }
            }
        }
    }

    private fun readBody(conn: HttpURLConnection): String {
        return try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            if (stream == null) return ""
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }
}
