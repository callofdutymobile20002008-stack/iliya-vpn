package com.iliya.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import org.json.JSONObject
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config

class MainActivity : ComponentActivity() {
    private var wireGuardConfigText: String? = null
    private var xrayConfigText: String? = null
    private var selectedSummary by mutableStateOf<ConfigSummary?>(null)
    private var statusText by mutableStateOf("هنوز کانفیگی انتخاب نشده است.")
    private var backend: GoBackend? = null
    private val tunnel = WgTunnel()

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            statusText = intent?.getStringExtra(XrayVpnService.EXTRA_STATUS)
                ?: statusText
        }
    }

    private val configPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) loadConfig(uri)
    }

    private val vpnPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            if (xrayConfigText != null) startXray() else connectWireGuard()
        } else {
            statusText = "اجازه اتصال VPN داده نشد."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(XrayVpnService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(statusReceiver, filter)
        }
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    IliyaVpnScreen(
                        summary = selectedSummary,
                        status = statusText,
                        onPickConfig = {
                            configPicker.launch(
                                arrayOf("application/json", "text/*", "application/octet-stream")
                            )
                        },
                        onConnect = { requestVpnPermission() },
                        onDisconnect = { disconnectTunnel() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(statusReceiver)
        super.onDestroy()
    }

    private fun loadConfig(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw IllegalStateException("امکان خواندن فایل وجود ندارد")

            if (text.trimStart().startsWith("{")) {
                val summary = summarizeXrayJson(uri, text)
                wireGuardConfigText = null
                xrayConfigText = text
                selectedSummary = summary
                statusText = "کانفیگ Xray آماده اجراست؛ بخش Aether جداگانه اجرا نمی‌شود."
            } else {
                Config.parse(text.byteInputStream())
                val summary = summarizeWireGuard(uri, text)
                wireGuardConfigText = text
                xrayConfigText = null
                selectedSummary = summary
                statusText = "کانفیگ WireGuard معتبر است و برای اتصال آماده است."
            }
        } catch (error: Exception) {
            wireGuardConfigText = null
            xrayConfigText = null
            selectedSummary = null
            statusText = error.message ?: "ساختار فایل کانفیگ معتبر نیست."
        }
    }

    private fun summarizeWireGuard(uri: Uri, text: String): ConfigSummary {
        require(text.contains("[Interface]", ignoreCase = true) &&
            text.contains("[Peer]", ignoreCase = true)) {
            "ساختار فایل WireGuard کامل نیست."
        }
        val endpoint = text.lineSequence()
            .firstOrNull { it.trim().startsWith("Endpoint =", ignoreCase = true) }
            ?.substringAfter("=")?.trim().orEmpty()
        val dns = text.lineSequence()
            .firstOrNull { it.trim().startsWith("DNS =", ignoreCase = true) }
            ?.substringAfter("=")?.trim().orEmpty()
        return ConfigSummary(
            fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل کانفیگ",
            type = "WireGuard",
            server = endpoint.ifBlank { "مشخص نشده" },
            details = "DNS: " + dns.ifBlank { "مشخص نشده" },
            canConnect = true
        )
    }

    private fun summarizeXrayJson(uri: Uri, text: String): ConfigSummary {
        val root = JSONObject(text)
        val inbounds = root.optJSONArray("inbounds")
            ?: throw IllegalArgumentException("بخش inbounds در فایل JSON پیدا نشد.")
        val outbounds = root.optJSONArray("outbounds")
            ?: throw IllegalArgumentException("بخش outbounds در فایل JSON پیدا نشد.")
        require(inbounds.length() > 0) { "فهرست inbounds خالی است." }
        require(outbounds.length() > 0) { "فهرست outbounds خالی است." }

        val remarks = root.optString("remarks").ifBlank { "بدون نام" }
        val hasAether = root.optString("aetherCommand").isNotBlank()
        val hasRouting = root.has("routing")
        val details = buildString {
            append("ورودی‌ها: ${inbounds.length()}  •  خروجی‌ها: ${outbounds.length()}")
            append("\nAether: ")
            append(if (hasAether) "در فایل تعریف شده؛ اجرای آن فعال نیست" else "تعریف نشده")
            append("\nقوانین مسیریابی: ")
            append(if (hasRouting) "موجود" else "وجود ندارد")
            append("\nهسته Xray برای اجرای تونل به فایل اضافه شده است.")
        }
        return ConfigSummary(
            fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل JSON",
            type = if (hasAether) "Xray JSON + Aether" else "Xray JSON",
            server = remarks,
            details = details,
            canConnect = true
        )
    }

    private fun requestVpnPermission() {
        if (wireGuardConfigText == null && xrayConfigText == null) {
            statusText = "اول یک فایل JSON یا WireGuard معتبر انتخاب کن."
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermission.launch(intent)
        } else {
            if (xrayConfigText != null) startXray() else connectWireGuard()
        }
    }

    private fun startXray() {
        val config = xrayConfigText ?: return
        getSharedPreferences(XrayVpnService.PREFS, MODE_PRIVATE)
            .edit()
            .putString(XrayVpnService.KEY_CONFIG, config)
            .apply()
        val intent = Intent(this, XrayVpnService::class.java)
            .setAction(XrayVpnService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            statusText = "درخواست اجرای Xray ارسال شد؛ منتظر نتیجه اتصال..."
        } catch (error: Exception) {
            statusText = "شروع سرویس ناموفق بود: ${error.message ?: "خطای نامشخص"}"
        }
    }

    private fun connectWireGuard() {
        val text = wireGuardConfigText ?: return
        statusText = "در حال آماده‌سازی اتصال WireGuard..."
        Thread {
            try {
                val config = Config.parse(text.byteInputStream())
                val activeBackend = backend ?: GoBackend(applicationContext).also { backend = it }
                activeBackend.setState(tunnel, Tunnel.State.UP, config)
                runOnUiThread {
                    statusText = "تونل WireGuard فعال شد؛ ارتباط با سرور باید جداگانه آزمایش شود."
                }
            } catch (error: Exception) {
                runOnUiThread {
                    statusText = "اتصال برقرار نشد: ${error.message ?: "خطای نامشخص"}"
                }
            }
        }.start()
    }

    private fun disconnectTunnel() {
        if (xrayConfigText != null || getSharedPreferences(XrayVpnService.PREFS, MODE_PRIVATE)
                .getBoolean(XrayVpnService.KEY_XRAY_WAS_USED, false)) {
            val intent = Intent(this, XrayVpnService::class.java)
                .setAction(XrayVpnService.ACTION_STOP)
            startService(intent)
            statusText = "درخواست قطع اتصال Xray ارسال شد."
            return
        }
        val activeBackend = backend
        if (activeBackend == null) {
            statusText = "اتصال فعالی برای قطع‌کردن وجود ندارد."
            return
        }
        statusText = "در حال قطع اتصال WireGuard..."
        Thread {
            try {
                activeBackend.setState(tunnel, Tunnel.State.DOWN, null)
                runOnUiThread { statusText = "اتصال WireGuard قطع شد." }
            } catch (error: Exception) {
                runOnUiThread {
                    statusText = "قطع اتصال ناموفق بود: ${error.message ?: "خطای نامشخص"}"
                }
            }
        }.start()
    }
}

private data class ConfigSummary(
    val fileName: String,
    val type: String,
    val server: String,
    val details: String,
    val canConnect: Boolean
)

@androidx.compose.runtime.Composable
private fun IliyaVpnScreen(
    summary: ConfigSummary?,
    status: String,
    onPickConfig: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "ILIYA VPN",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text("مدیریت کانفیگ‌های اتصال", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(28.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("وضعیت اتصال")
                Spacer(modifier = Modifier.height(8.dp))
                Text(status)
                summary?.let { config ->
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("نام فایل: ${config.fileName}")
                    Text("نوع کانفیگ: ${config.type}")
                    Text("نام/سرور: ${config.server}")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(config.details, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("کلیدهای خصوصی در صفحه نمایش داده نمی‌شوند.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        Button(onClick = onPickConfig, modifier = Modifier.fillMaxWidth()) {
            Text("انتخاب فایل کانفیگ (JSON / WireGuard)")
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onConnect,
            enabled = summary?.canConnect == true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("اتصال VPN")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Text("قطع اتصال")
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            "Xray از هسته رسمی استفاده می‌کند؛ فرمان Aether در این نسخه اجرا نمی‌شود.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
