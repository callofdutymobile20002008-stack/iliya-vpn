package com.iliya.vpn

import android.net.Uri
import android.provider.OpenableColumns
import android.content.Intent
import android.content.ClipboardManager
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    // Imported profiles are stored in the app's private configs directory.
    // Embedded profile labels take precedence over source filenames.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "نامشخص"
        setContent {
            MaterialTheme {
                var configText by remember { mutableStateOf("") }
                var configName by remember { mutableStateOf("my-config") }
                var message by remember { mutableStateOf("یک لینک یا فایل کانفیگ وارد کن.") }
                var savedCount by remember { mutableIntStateOf(configDirectory().listFiles()?.size ?: 0) }

                val vpnPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK) {
                        val serviceIntent = Intent(this@MainActivity, SingBoxVpnService::class.java).apply {
                            action = SingBoxVpnService.ACTION_START
                            putExtra(SingBoxVpnService.EXTRA_CONFIG, configText.trim())
                        }
                        ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                        message = "درخواست اتصال به موتور sing-box ارسال شد."
                    } else {
                        message = "مجوز VPN صادر نشد."
                    }
                }

                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        runCatching {
                            val displayName = contentResolver.query(
                                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                            )?.use { cursor ->
                                if (cursor.moveToFirst()) {
                                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (index >= 0) cursor.getString(index) else null
                                } else null
                            }
                            val fileName = displayName?.substringBeforeLast('.', displayName)
                                ?.takeIf { it.isNotBlank() }
                                ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                                    ?.takeIf { it.isNotBlank() }
                            val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                ?: error("خواندن فایل ممکن نشد")
                            fileName to content
                        }.onSuccess { (fileName, content) ->
                            configText = content
                            val profileName = extractConfigDisplayName(content) ?: fileName
                            if (!profileName.isNullOrBlank()) configName = profileName
                            message = when {
                                extractConfigDisplayName(content) != null ->
                                    "فایل دریافت شد؛ نام پروفایل از داخل کانفیگ خوانده شد: «$profileName»"
                                !fileName.isNullOrBlank() ->
                                    "نام داخلی پروفایل پیدا نشد؛ از نام فایل به‌عنوان جایگزین استفاده شد: «$profileName»"
                                else -> "فایل دریافت شد؛ نام پروفایل را وارد کن."
                            }
                        }.onFailure {
                            message = "خطا در خواندن فایل: ${it.message}"
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("ILIYA VPN", style = MaterialTheme.typography.headlineMedium)
                    Text("مدیریت کانفیگ‌ها • نسخه $appVersion", style = MaterialTheme.typography.titleMedium)
                    Text("فرمت‌های پشتیبانی‌شده: VLESS، VMess، Trojan، Shadowsocks، JSON و WireGuard")
                    OutlinedTextField(
                        value = configName,
                        onValueChange = { configName = it },
                        label = { Text("نام کانفیگ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = configText,
                        onValueChange = { configText = it },
                        label = { Text("لینک یا متن کانفیگ را وارد کن") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp),
                        minLines = 6
                    )
                    OutlinedButton(
                        onClick = {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                            val copiedText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString().orEmpty()
                            if (copiedText.isBlank()) {
                                message = "متنی در کلیپ‌بورد پیدا نشد؛ اول لینک کانفیگ را کپی کن."
                            } else {
                                configText = copiedText.trim()
                                message = "متن از کلیپ‌بورد وارد شد؛ حالا می‌توانی آن را بررسی و ذخیره کنی."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("چسباندن لینک از کلیپ‌بورد") }
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("وارد کردن فایل کانفیگ") }
                    TextButton(
                        onClick = {
                            configText = ""
                            configName = "my-config"
                            message = "ورودی پاک شد."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("پاک کردن ورودی") }
                    Button(
                        onClick = {
                            val result = validateConfig(configText)
                            if (result.first) {
                                runCatching {
                                    val safeName = configName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
                                        .take(48).ifBlank { "config" }
                                    configDirectory().mkdirs()
                                    File(configDirectory(), "$safeName.txt").writeText(configText.trim())
                                }.onSuccess {
                                    savedCount = configDirectory().listFiles()?.size ?: 0
                                    message = "کانفیگ معتبر شناسایی و ذخیره شد: ${result.second}"
                                }.onFailure {
                                    message = "ذخیره‌سازی ناموفق بود: ${it.message}"
                                }
                            } else {
                                message = result.second
                            }
                        },
                        enabled = configText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("بررسی و ذخیره کانفیگ") }
                    Button(
                        onClick = {
                            runCatching { ConfigConverter.convert(configText) }
                                .onSuccess { singBoxConfig ->
                                    configText = singBoxConfig
                                    val permissionIntent = VpnService.prepare(this@MainActivity)
                                    if (permissionIntent != null) {
                                        vpnPermissionLauncher.launch(permissionIntent)
                                    } else {
                                        val serviceIntent = Intent(this@MainActivity, SingBoxVpnService::class.java).apply {
                                            action = SingBoxVpnService.ACTION_START
                                            putExtra(SingBoxVpnService.EXTRA_CONFIG, singBoxConfig)
                                        }
                                        ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                                        message = "کانفیگ تبدیل شد؛ درخواست اتصال ارسال شد."
                                    }
                                }
                                .onFailure { error ->
                                    message = "تبدیل کانفیگ ناموفق بود: ${error.message}"
                                }
                        },
                        enabled = configText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("اتصال VPN") }
                    OutlinedButton(
                        onClick = {
                            startService(Intent(this@MainActivity, SingBoxVpnService::class.java).apply {
                                action = SingBoxVpnService.ACTION_STOP
                            })
                            message = "درخواست قطع اتصال ارسال شد."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("قطع اتصال") }
                    HorizontalDivider()
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                    Text("کانفیگ‌های ذخیره‌شده: $savedCount")
                    configDirectory().listFiles()?.filter { it.isFile && it.extension == "txt" }?.sortedBy { it.name }
                        ?.forEach { profile ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    onClick = {
                                        runCatching { profile.readText() }
                                            .onSuccess {
                                                configText = it
                                                configName = profile.nameWithoutExtension
                                                message = "کانفیگ «${profile.nameWithoutExtension}» بارگذاری شد."
                                            }
                                            .onFailure { message = "خواندن کانفیگ ناموفق بود: ${it.message}" }
                                    }
                                ) { Text(profile.nameWithoutExtension) }
                                TextButton(
                                    onClick = {
                                        runCatching { profile.delete() }
                                            .onSuccess {
                                                savedCount = configDirectory().listFiles()?.size ?: 0
                                                message = if (profile.exists()) "حذف کانفیگ ناموفق بود." else "کانفیگ حذف شد."
                                            }
                                            .onFailure { message = "حذف کانفیگ ناموفق بود: ${it.message}" }
                                    }
                                ) { Text("حذف") }
                            }
                        }
                    Text(
                        "مدیریت چند کانفیگ محلی اضافه شده است. QR، اشتراک آنلاین و آزمون اتصال واقعی هنوز در دست توسعه‌اند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    private fun extractConfigDisplayName(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // Share links commonly store the human-readable profile name in the URI fragment.
        text.lineSequence().map { it.trim() }.firstOrNull { line ->
            line.startsWith("vless://", true) || line.startsWith("vmess://", true) ||
                line.startsWith("trojan://", true) || line.startsWith("ss://", true)
        }?.let { link ->
            val fragment = link.substringAfter('#', "").trim()
            if (fragment.isNotEmpty()) {
                val decoded = Uri.decode(fragment).trim()
                if (decoded.isNotEmpty()) return decoded
            }
        }

        // JSON exports may carry an explicit profile label or an outbound tag.
        if (text.startsWith("{")) {
            runCatching {
                val root = JSONObject(text)
                listOf("profileName", "remarks", "remark", "name").forEach { key ->
                    root.optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }?.let { return it }
                }
                val outbounds = root.optJSONArray("outbounds")
                if (outbounds != null) {
                    for (i in 0 until outbounds.length()) {
                        val tag = outbounds.optJSONObject(i)?.optString("tag")?.trim().orEmpty()
                        if (tag.isNotEmpty() && !tag.equals("proxy", true) &&
                            !tag.equals("direct", true) && !tag.equals("block", true)) return tag
                    }
                }
            }
        }

        // WireGuard/text exports sometimes include a comment with the profile name.
        Regex("(?im)^\\s*#\\s*(?:name|profile|remarks)\\s*[:=]\\s*(.+?)\\s*$")
            .find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        return null
    }

    private fun configDirectory() = File(filesDir, "configs")

    private fun validateConfig(raw: String): Pair<Boolean, String> {
        val value = raw.trim()
        if (value.isEmpty()) return false to "کانفیگ خالی است."
        val lower = value.lowercase()
        val schemes = listOf("vless://", "vmess://", "trojan://", "ss://")
        if (schemes.any { lower.startsWith(it) }) {
            return true to "لینک ${value.substringBefore("://").uppercase()}"
        }
        if (value.startsWith("{")) {
            return try {
                val json = JSONObject(value)
                when {
                    json.has("aetherCommand") ->
                        false to "این فایل به موتور اختصاصی Aether/Psiphon وابسته است و با موتور فعلی sing-box اجرا نمی‌شود."
                    json.optJSONArray("outbounds")?.let { it.length() > 0 && it.optJSONObject(0)?.has("protocol") == true } == true ||
                        json.optJSONArray("inbounds")?.let { it.length() > 0 && it.optJSONObject(0)?.has("protocol") == true } == true ->
                        false to "این فایل JSON از قالب Xray است؛ موتور فعلی sing-box آن را مستقیم اجرا نمی‌کند."
                    json.optJSONArray("outbounds")?.let { arr ->
                        arr.length() > 0 && (0 until arr.length()).all { arr.optJSONObject(it)?.optString("type").orEmpty().isNotBlank() }
                    } == true ->
                        true to "فایل JSON با قالب sing-box"
                    else -> false to "ساختار JSON معتبر sing-box شناسایی نشد."
                }
            } catch (_: Exception) {
                false to "ساختار JSON معتبر نیست."
            }
        }
        if (lower.contains("[interface]") && lower.contains("[peer]")) {
            val required = listOf("privatekey", "address", "publickey", "endpoint")
            val missing = required.filterNot { Regex("(?im)^\\s*$it\\s*=").containsMatchIn(value) }
            return if (missing.isEmpty()) true to "فایل WireGuard"
            else false to "فایل WireGuard ناقص است؛ موارد لازم پیدا نشد: ${missing.joinToString()}"
        }
        return false to "فرمت شناسایی نشد. لینک‌های VLESS/VMess/Trojan/SS، JSON یا فایل WireGuard وارد کن."
    }
}
