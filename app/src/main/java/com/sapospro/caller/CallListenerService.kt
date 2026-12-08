package com.sapospro.caller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.TelephonyManager

class CallListenerService : Service() {

    companion object {
        private const val CHANNEL_ID = "sapos_caller_channel"
        private const val NOTIF_ID = 1042

        fun start(ctx: Context) {
            val intent = Intent(ctx, CallListenerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, CallListenerService::class.java))
        }
    }

    private var lastSentPhone: String = ""
    private var lastSentTs: Long = 0L
    private var receiverRegistered = false

    private val phoneStateReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            if (state != TelephonyManager.EXTRA_STATE_RINGING) return

            val incoming = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.trim()
            if (incoming.isNullOrEmpty()) return

            val now = System.currentTimeMillis()
            if (incoming == lastSentPhone && (now - lastSentTs) < 8000L) {
                return
            }
            lastSentPhone = incoming
            lastSentTs = now

            CallerSender.sendCall(context, incoming)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (!receiverRegistered) {
            val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(phoneStateReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(phoneStateReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(phoneStateReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "SaPOS Arama Aktarımı",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Gelen cep aramalarını SaPOS kasa ekranına iletir"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, 0, openIntent, piFlags)
        val srv = Prefs.getServerUrl(this)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("SaPOS Caller Aktif")
            .setContentText("Gelen aramalar aktarılıyor -> $srv")
            .setSmallIcon(R.drawable.ic_phone_notif)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }
}
