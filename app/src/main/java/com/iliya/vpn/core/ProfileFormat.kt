package com.iliya.vpn.core

import org.json.JSONObject

/**
 * Conservative format detection only. Detection does not imply that a profile
 * is valid, supported by an installed engine, or reachable on a server.
 */
object ProfileFormat {
    data class Detection(val engine: EngineKind, val label: String, val reason: String)

    fun detect(raw: String): Detection {
        val value = raw.trim()
        require(value.isNotEmpty()) { "کانفیگ خالی است." }
        val lower = value.lowercase()

        if (lower.startsWith("vless://") || lower.startsWith("vmess://") ||
            lower.startsWith("trojan://") || lower.startsWith("ss://")) {
            return Detection(EngineKind.XRAY, "لینک اشتراکی استاندارد", "برای اجرا باید لینک به ساختار پشتیبانی‌شدهٔ موتور تبدیل و اعتبارسنجی شود.")
        }

        if (lower.startsWith("wireguard://") ||
            (lower.contains("[interface]") && lower.contains("[peer]"))) {
            return Detection(EngineKind.WIREGUARD, "WireGuard", "پروفایل WireGuard شناسایی شد؛ اعتبارسنجی کلیدها و Endpoint جداگانه لازم است.")
        }

        if (value.startsWith("{")) {
            val json = runCatching { JSONObject(value) }
                .getOrElse { throw IllegalArgumentException("ساختار JSON معتبر نیست.") }

            if (json.has("aetherCommand")) {
                return Detection(EngineKind.UNSUPPORTED, "قالب اختصاصی Aether", "این قالب در موتورهای استاندارد این شاخه اجرا نمی‌شود.")
            }

            val outbounds = json.optJSONArray("outbounds")
            if (outbounds != null && outbounds.length() > 0) {
                val first = outbounds.optJSONObject(0)
                if (first?.has("type") == true) {
                    return Detection(EngineKind.SING_BOX, "JSON سازگار با ساختار sing-box", "سازگاری کامل باید با اعتبارسنجی خود موتور تأیید شود.")
                }
                if (first?.has("protocol") == true) {
                    return Detection(EngineKind.XRAY, "JSON با ساختار Xray", "برای اجرا به موتور Xray و اعتبارسنجی نسخهٔ قالب نیاز دارد.")
                }
            }
            return Detection(EngineKind.UNSUPPORTED, "JSON ناشناخته", "ساختار JSON با قالب‌های شناخته‌شده مطابقت ندارد.")
        }

        return Detection(EngineKind.UNSUPPORTED, "قالب ناشناخته", "فرمت ورودی شناسایی نشد.")
    }
}
