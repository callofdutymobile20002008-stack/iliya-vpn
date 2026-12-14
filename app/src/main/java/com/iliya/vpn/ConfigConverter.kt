package com.iliya.vpn

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/** Initial converter for single VLESS, VMess, Trojan and Shadowsocks share links. */
object ConfigConverter {
    fun convert(raw: String): String {
        val value = raw.trim()
        require(value.isNotEmpty()) { "لینک کانفیگ خالی است." }
        if (value.startsWith("{")) {
            val parsed = JSONObject(value)
            require(!parsed.has("aetherCommand")) {
                "این فایل به موتور اختصاصی Aether/Psiphon وابسته است و با موتور sing-box این برنامه قابل اجرا نیست."
            }
            val outbounds = parsed.optJSONArray("outbounds")
                ?: throw IllegalArgumentException("فایل JSON بخش outbounds ندارد.")
            require(outbounds.length() > 0) { "فهرست outbounds خالی است." }
            val first = outbounds.optJSONObject(0)
                ?: throw IllegalArgumentException("ساختار outbound معتبر نیست.")
            val isXray = first.has("protocol") || parsed.optJSONArray("inbounds")
                ?.let { it.length() > 0 && it.optJSONObject(0)?.has("protocol") == true } == true
            require(!isXray) {
                "این فایل با قالب Xray است، نه sing-box؛ اجرای مستقیم آن با موتور فعلی ممکن نیست."
            }
            for (index in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(index)
                    ?: throw IllegalArgumentException("ساختار outbound شماره ${index + 1} معتبر نیست.")
                require(outbound.optString("type").isNotBlank()) {
                    "outbound شماره ${index + 1} نوع sing-box ندارد."
                }
            }
            return parsed.toString()
        }
        val outbound = when {
            value.startsWith("vless://", true) -> vless(value)
            value.startsWith("vmess://", true) -> vmess(value)
            value.startsWith("trojan://", true) -> trojan(value)
            value.startsWith("ss://", true) -> shadowsocks(value)
            else -> throw IllegalArgumentException("این نوع لینک هنوز پشتیبانی نمی‌شود.")
        }
        return JSONObject()
            .put("log", JSONObject().put("level", "info"))
            .put("outbounds", JSONArray().put(outbound).put(JSONObject().put("type", "direct").put("tag", "direct")))
            .put("route", JSONObject().put("final", "proxy"))
            .toString(2)
    }

    private fun vless(raw: String): JSONObject {
        val uri = Uri.parse(raw)
        val host = required(uri.host, "آدرس سرور")
        val port = uri.port.takeIf { it > 0 } ?: throw IllegalArgumentException("پورت سرور مشخص نیست.")
        val id = required(uri.userInfo, "شناسه کاربر")
        val q = query(uri)
        val result = JSONObject().put("type", "vless").put("tag", "proxy")
            .put("server", host).put("server_port", port).put("uuid", decode(id))
        q["flow"]?.takeIf { it.isNotBlank() }?.let { result.put("flow", it) }
        addTransport(result, q)
        addTls(result, q)
        return result
    }

    private fun trojan(raw: String): JSONObject {
        val uri = Uri.parse(raw)
        val host = required(uri.host, "آدرس سرور")
        val port = uri.port.takeIf { it > 0 } ?: throw IllegalArgumentException("پورت سرور مشخص نیست.")
        val password = required(uri.userInfo, "رمز عبور")
        val q = query(uri)
        val result = JSONObject().put("type", "trojan").put("tag", "proxy")
            .put("server", host).put("server_port", port).put("password", decode(password))
        addTransport(result, q)
        addTls(result, q)
        return result
    }

    private fun shadowsocks(raw: String): JSONObject {
        val uri = Uri.parse(raw)
        val host = required(uri.host, "آدرس سرور")
        val port = uri.port.takeIf { it > 0 } ?: throw IllegalArgumentException("پورت سرور مشخص نیست.")
        var userInfo = decode(required(uri.userInfo, "روش رمزنگاری و رمز عبور"))
        if (!userInfo.contains(":")) userInfo = decodeBase64(userInfo)
        val split = userInfo.indexOf(':')
        require(split > 0 && split < userInfo.lastIndex) { "فرمت اطلاعات Shadowsocks معتبر نیست." }
        return JSONObject().put("type", "shadowsocks").put("tag", "proxy")
            .put("server", host).put("server_port", port)
            .put("method", userInfo.substring(0, split)).put("password", userInfo.substring(split + 1))
    }

    private fun vmess(raw: String): JSONObject {
        val payload = raw.substringAfter("vmess://", "")
        val source = JSONObject(decodeBase64(payload))
        val host = required(source.optString("add"), "آدرس سرور")
        val port = source.optString("port").toIntOrNull() ?: throw IllegalArgumentException("پورت VMess معتبر نیست.")
        val result = JSONObject().put("type", "vmess").put("tag", "proxy")
            .put("server", host).put("server_port", port)
            .put("uuid", required(source.optString("id"), "شناسه VMess"))
            .put("security", source.optString("scy").ifBlank { "auto" })
        when (source.optString("net").lowercase()) {
            "ws" -> {
                val headers = JSONObject()
                source.optString("host").takeIf { it.isNotBlank() }?.let { headers.put("Host", it) }
                result.put("transport", JSONObject().put("type", "ws")
                    .put("path", source.optString("path").ifBlank { "/" }).put("headers", headers))
            }
            "grpc" -> result.put("transport", JSONObject().put("type", "grpc").put("service_name", source.optString("path")))
            "", "tcp", "http" -> Unit
            else -> throw IllegalArgumentException("نوع انتقال VMess پشتیبانی نشده است.")
        }
        if (source.optString("tls").equals("tls", true)) {
            result.put("tls", JSONObject().put("enabled", true)
                .put("server_name", source.optString("sni").ifBlank { source.optString("host") }))
        }
        return result
    }

    private fun addTransport(out: JSONObject, q: Map<String, String>) {
        when (q["type"]?.lowercase()) {
            "ws" -> {
                val headers = JSONObject()
                q["host"]?.takeIf { it.isNotBlank() }?.let { headers.put("Host", it) }
                out.put("transport", JSONObject().put("type", "ws")
                    .put("path", q["path"]?.ifBlank { "/" } ?: "/").put("headers", headers))
            }
            "grpc" -> out.put("transport", JSONObject().put("type", "grpc")
                .put("service_name", q["serviceName"] ?: q["service_name"] ?: ""))
            null, "", "tcp", "http" -> Unit
            else -> throw IllegalArgumentException("نوع انتقال لینک پشتیبانی نشده است.")
        }
    }

    private fun addTls(out: JSONObject, q: Map<String, String>) {
        val security = q["security"]?.lowercase()
        if (security == "tls" || security == "reality") {
            val tls = JSONObject().put("enabled", true)
            q["sni"]?.takeIf { it.isNotBlank() }?.let { tls.put("server_name", it) }
            q["alpn"]?.takeIf { it.isNotBlank() }?.let { tls.put("alpn", JSONArray(it.split(',').map(String::trim))) }
            q["fp"]?.takeIf { it.isNotBlank() }?.let { tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", it)) }
            if (security == "reality") {
                val publicKey = q["pbk"]?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("کلید عمومی Reality در لینک نیست.")
                val reality = JSONObject().put("enabled", true).put("public_key", publicKey)
                q["sid"]?.takeIf { it.isNotBlank() }?.let { reality.put("short_id", it) }
                tls.put("reality", reality)
            }
            out.put("tls", tls)
        }
    }

    private fun query(uri: Uri): Map<String, String> {
        val names = listOf("type", "security", "sni", "fp", "pbk", "sid", "flow", "path", "host", "serviceName", "service_name", "alpn")
        return names.mapNotNull { name -> uri.getQueryParameter(name)?.let { name to it } }.toMap()
    }
    private fun decode(value: String): String = URLDecoder.decode(value, "UTF-8")
    private fun decodeBase64(value: String): String {
        val normalized = value.substringBefore('#').replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return try {
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            String(Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        }
    }
    private fun required(value: String?, label: String): String =
        value?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("$label وارد نشده است.")
}
