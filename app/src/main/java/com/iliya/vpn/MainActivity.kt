package com.iliya.vpn

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    IliyaVpnScreen(
                        onReadConfig = { uri -> readConfigSummary(uri) }
                    )
                }
            }
        }
    }

    private fun readConfigSummary(uri: Uri): ConfigSummary {
        val text = contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: throw IllegalStateException("امکان خواندن فایل وجود ندارد")

        val endpoint = text.lineSequence()
            .firstOrNull { it.trim().startsWith("Endpoint =", ignoreCase = true) }
            ?.substringAfter("=")?.trim().orEmpty()

        val dns = text.lineSequence()
            .firstOrNull { it.trim().startsWith("DNS =", ignoreCase = true) }
            ?.substringAfter("=")?.trim().orEmpty()

        val hasInterface = text.contains("[Interface]", ignoreCase = true)
        val hasPeer = text.contains("[Peer]", ignoreCase = true)

        require(hasInterface && hasPeer) {
            "این فایل ساختار شناخته‌شدهٔ WireGuard را ندارد."
        }

        // PrivateKey is deliberately never returned or displayed.
        return ConfigSummary(
            fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل کانفیگ",
            endpoint = endpoint.ifBlank { "مشخص نشده" },
            dns = dns.ifBlank { "مشخص نشده" }
        )
    }
}

private data class ConfigSummary(
    val fileName: String,
    val endpoint: String,
    val dns: String
)

@androidx.compose.runtime.Composable
private fun IliyaVpnScreen(onReadConfig: (Uri) -> ConfigSummary) {
    var summary by remember { mutableStateOf<ConfigSummary?>(null) }
    var message by remember { mutableStateOf("هنوز کانفیگی انتخاب نشده است.") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                summary = onReadConfig(uri)
                message = "کانفیگ با موفقیت خوانده شد."
            } catch (error: Exception) {
                summary = null
                message = error.message ?: "خواندن فایل ناموفق بود."
            }
        }
    }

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
        Text(
            text = "مدیریت کانفیگ‌های اتصال",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(28.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(text = "وضعیت: آمادهٔ انتخاب کانفیگ")
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = message)
                summary?.let { config ->
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(text = "نام فایل: ${config.fileName}")
                    Text(text = "سرور: ${config.endpoint}")
                    Text(text = "DNS: ${config.dns}")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "کلید خصوصی نمایش داده نمی‌شود.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("انتخاب فایل کانفیگ")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = { message = "اتصال واقعی هنوز پیاده‌سازی نشده است؛ این نسخه فقط فایل کانفیگ را می‌خواند." },
            modifier = Modifier.fillMaxWidth(),
            enabled = summary != null
        ) {
            Text("اتصال (در نسخهٔ بعد فعال می‌شود)")
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "این نسخه هنوز تونل VPN برقرار نمی‌کند.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
