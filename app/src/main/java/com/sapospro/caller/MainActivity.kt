package com.sapospro.caller

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var etServerUrl: EditText
    private lateinit var etLineName: EditText
    private lateinit var btnToggle: Button
    private lateinit var btnPing: Button
    private lateinit var btnTestCall: Button
    private lateinit var btnPerms: Button
    private lateinit var btnBattery: Button
    private lateinit var btnClearLog: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvLogs: TextView

    private val REQ_PERMS = 2001

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshLogs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etServerUrl = findViewById(R.id.et_server_url)
        etLineName = findViewById(R.id.et_line_name)
        btnToggle = findViewById(R.id.btn_toggle_service)
        btnPing = findViewById(R.id.btn_ping)
        btnTestCall = findViewById(R.id.btn_test_call)
        btnPerms = findViewById(R.id.btn_permissions)
        btnBattery = findViewById(R.id.btn_battery)
        btnClearLog = findViewById(R.id.btn_clear_logs)
        tvStatus = findViewById(R.id.tv_status)
        tvLogs = findViewById(R.id.tv_logs)

        etServerUrl.setText(Prefs.getServerUrl(this))
        etLineName.setText(Prefs.getLineName(this))

        handleDeepLink(intent)

        btnToggle.setOnClickListener {
            saveInputs()
            if (Prefs.isEnabled(this)) {
                Prefs.setEnabled(this, false)
                CallListenerService.stop(this)
                tvStatus.text = "Arama aktarımı durduruldu."
                refreshUiState()
            } else {
                if (!hasCallPermissions()) {
                    requestNeededPermissions()
                    Toast.makeText(this, "Önce Telefon ve Arama Kaydı izinlerini onaylayın.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                Prefs.setEnabled(this, true)
                CallListenerService.start(this)
                tvStatus.text = "Arama aktarımı başlatıldı -> ${Prefs.getServerUrl(this)}"
                refreshUiState()
            }
        }

        btnPing.setOnClickListener {
            saveInputs()
            tvStatus.text = "Kasa sunucusuna bağlanılıyor..."
            CallerSender.ping(Prefs.getServerUrl(this)) { ok, msg ->
                tvStatus.text = msg
                tvStatus.setTextColor(if (ok) Color.parseColor("#047857") else Color.parseColor("#BE123C"))
            }
        }

        btnTestCall.setOnClickListener {
            saveInputs()
            tvStatus.text = "Test çağrısı kasaya gönderiliyor..."
            CallerSender.sendCall(this, "05320001122", "${Prefs.getLineName(this)} (Test)") { ok, msg ->
                tvStatus.text = if (ok) "Test çağrısı kasa ekranına düştü!" else "Hata: $msg"
                tvStatus.setTextColor(if (ok) Color.parseColor("#047857") else Color.parseColor("#BE123C"))
                refreshLogs()
            }
        }

        btnPerms.setOnClickListener { requestNeededPermissions() }
        btnBattery.setOnClickListener { openBatteryWhitelist() }
        btnClearLog.setOnClickListener {
            Prefs.clearLogs(this)
            refreshLogs()
        }

        if (Prefs.isEnabled(this) && hasCallPermissions()) {
            CallListenerService.start(this)
        }
        refreshUiState()
        refreshLogs()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(CallerSender.ACTION_LOG_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(logReceiver, filter)
        }
        refreshUiState()
        refreshLogs()
    }

    override fun onPause() {
        try { unregisterReceiver(logReceiver) } catch (_: Exception) {}
        super.onPause()
    }

    private fun handleDeepLink(intent: Intent) {
        val data: Uri = intent.data ?: return
        if (data.scheme == "sapos-caller" && data.host == "pair") {
            val url = data.getQueryParameter("url")
            val line = data.getQueryParameter("line")
            if (!url.isNullOrBlank()) {
                val clean = Prefs.normalizeUrl(url)
                Prefs.setServerUrl(this, clean)
                etServerUrl.setText(clean)
            }
            if (!line.isNullOrBlank()) {
                Prefs.setLineName(this, line)
                etLineName.setText(line)
            }
            Toast.makeText(this, "SaPOS QR eşleştirildi!", Toast.LENGTH_SHORT).show()
            CallerSender.ping(Prefs.getServerUrl(this)) { ok, msg ->
                tvStatus.text = "QR Eşleşti • $msg"
                tvStatus.setTextColor(if (ok) Color.parseColor("#047857") else Color.parseColor("#BE123C"))
            }
        }
    }

    private fun saveInputs() {
        Prefs.setServerUrl(this, etServerUrl.text.toString())
        Prefs.setLineName(this, etLineName.text.toString())
        etServerUrl.setText(Prefs.getServerUrl(this))
    }

    private fun requiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    private fun hasCallPermissions(): Boolean {
        val p1 = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val p2 = checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        return p1 && p2
    }

    private fun requestNeededPermissions() {
        requestPermissions(requiredPermissions(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) {
            if (hasCallPermissions()) {
                Toast.makeText(this, "İzinler onaylandı! Şimdi AÇIK yapabilirsiniz.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Telefon ve Arama Kaydı izinleri gerekli.", Toast.LENGTH_LONG).show()
            }
            refreshUiState()
        }
    }

    private fun openBatteryWhitelist() {
        try {
            val pm = getSystemService(PowerManager::class.java)
            if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } else {
                Toast.makeText(this, "Pil kısıtlaması zaten kapalı.", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {}
        }
    }

    private fun refreshUiState() {
        val on = Prefs.isEnabled(this)
        if (on) {
            btnToggle.text = "ARAMA AKTARIMI: AÇIK (DURDUR)"
            btnToggle.setBackgroundColor(Color.parseColor("#059669"))
        } else {
            btnToggle.text = "ARAMA AKTARIMI: KAPALI (BAŞLAT)"
            btnToggle.setBackgroundColor(Color.parseColor("#DC2626"))
        }
        btnPerms.text = if (hasCallPermissions()) "İzinler: TAMAM" else "1. İzinleri Ver"
    }

    private fun refreshLogs() {
        tvLogs.text = Prefs.getLogsText(this)
    }
}
