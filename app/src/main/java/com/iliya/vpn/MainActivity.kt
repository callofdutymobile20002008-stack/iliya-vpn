package com.iliya.vpn

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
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
    private var configText: String? = null
    private var selectedSummary by mutableStateOf<ConfigSummary?>(null)
    private var statusText by mutableStateOf("هنوز کانفیگی انتخاب نشده است.")
    private var backend: GoBackend? = null
    private val tunnel = WgTunnel()

    private val configPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) loadConfig(uri)
    }

    private val vpnPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            connectTunnel()
        } else {
            statusText = "اجازه اتصال VPN داده نشد."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                            configPicker.launch(arrayOf("text/*", "application/octet-stream"))
                        },
                        onConnect = { requestVpnPermission() },
                        onDisconnect = { disconnectTunnel() }
                    )
                }
            }
        }
    }

    private fun loadConfig(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw IllegalStateException("امکان خواندن فایل وجود ندارد")

            val summary = summarizeConfig(uri, text)
            // Validate syntax before keeping the configuration in memory.
            Config.parse(text.byteInputStream())
            configText = text
            selectedSummary = summary
            statusText = "کانفیگ معتبر خوانده شد؛ برای اتصال آماده است."
        } catch (error: Exception) {
            configText = null
            selectedSummary = null
            statusText = error.message ?: "فایل کانفیگ معتبر نیست."
        }
    }

    private fun summarizeConfig(uri: Uri, text: String): ConfigSummary {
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
            endpoint = endpoint.ifBlank { "مشخص نشده" },
            dns = dns.ifBlank { "مشخص نشده" }
        )
    }

    private fun requestVpnPermission() {
        if (configText == null) {
            statusText = "اول یک فایل کانفیگ معتبر انتخاب کن."
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermission.launch(intent)
        } else {
            connectTunnel()
        }
    }

    private fun connectTunnel() {
        val text = configText ?: return
        statusText = "در حال آماده‌سازی اتصال..."
        Thread {
            try {
                val config = Config.parse(text.byteInputStream())
                val activeBackend = backend ?: GoBackend(applicationContext).also {
                    backend = it
                }
                activeBackend.setState(tunnel, Tunnel.State.UP, config)
                runOnUiThread {
                    statusText = "تونل فعال شد؛ برقراری ارتباط با سرور در حال بررسی است."
                }
            } catch (error: Exception) {
                runOnUiThread {
                    statusText = "اتصال برقرار نشد: ${error.message ?: "خطای نامشخص"}"
                }
            }
        }.start()
    }

    private fun disconnectTunnel() {
        val activeBackend = backend
        if (activeBackend == null) {
            statusText = "اتصالی برای قطع‌کردن وجود ندارد."
            return
        }
        statusText = "در حال قطع اتصال..."
        Thread {
            try {
                activeBackend.setState(tunnel, Tunnel.State.DOWN, null)
                runOnUiThread { statusText = "اتصال قطع شد." }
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
    val endpoint: String,
    val dns: String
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
        modifier = Modifier
            .fillMaxSize()
            .padding(22.dp),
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
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("وضعیت اتصال")
                Spacer(modifier = Modifier.height(8.dp))
                Text(status)
                summary?.let { config ->
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("نام فایل: ${config.fileName}")
                    Text("سرور: ${config.endpoint}")
                    Text("DNS: ${config.dns}")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "کلید خصوصی نمایش داده نمی‌شود.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        Button(onClick = onPickConfig, modifier = Modifier.fillMaxWidth()) {
            Text("انتخاب فایل کانفیگ")
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onConnect,
            enabled = summary != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("اتصال")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Text("قطع اتصال")
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            "برای اتصال، کانفیگ معتبر و سرور فعال WireGuard لازم است.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
