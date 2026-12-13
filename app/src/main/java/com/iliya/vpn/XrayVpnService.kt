package com.iliya.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import org.json.JSONArray
import org.json.JSONObject

class XrayVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.iliya.vpn.action.START_XRAY"
        const val ACTION_STOP = "com.iliya.vpn.action.STOP_XRAY"
        const val ACTION_STATUS = "com.iliya.vpn.action.XRAY_STATUS"
        const val EXTRA_STATUS = "status"
        const val PREFS = "iliya_vpn"
        const val KEY_CONFIG = "xray_config"
        const val KEY_XRAY_WAS_USED = "xray_was_used"
        private const val CHANNEL_ID = "iliya_vpn_connection"
        private const val NOTIFICATION_ID = 7101
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var coreController: CoreController? = null

    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long = 0L
        override fun shutdown(): Long = 0L
        override fun onEmitStatus(code: Long, message: String?): Long {
            if (!message.isNullOrBlank()) sendStatus("Xray: $message")
            return 0L
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopTunnel()
            ACTION_START -> startTunnel()
            else -> sendStatus("فرمان سرویس شناخته نشد.")
        }
        return START_NOT_STICKY
    }

    private fun startTunnel() {
        try {
            startAsForeground()
            if (coreController?.isRunning == true) {
                sendStatus("اتصال Xray از قبل فعال است.")
                return
            }

            val rawConfig = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_CONFIG, null)
                ?: error("فایل JSON ذخیره‌شده پیدا نشد.")
            val config = JSONObject(rawConfig)

            // aetherCommand is metadata for a separate program, not an Xray-core option.
            // It is intentionally not executed or passed to Xray.
            config.remove("aetherCommand")

            val inbounds = config.optJSONArray("inbounds") ?: JSONArray()
            val tunInbound = JSONObject()
                .put("tag", "iliya-tun")
                .put("port", 0)
                .put("protocol", "tun")
                .put(
                    "settings",
                    JSONObject()
                        .put("name", "iliya0")
                        .put("mtu", 1500)
                )
            inbounds.put(tunInbound)
            config.put("inbounds", inbounds)

            Seq.setContext(applicationContext)
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            val established = Builder()
                .setSession("ILIYA VPN")
                .setMtu(1500)
                .addAddress("10.111.0.1", 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addAddress("fd11:1111::1", 126)
                .addRoute("::", 0)
                .addDnsServer("2606:4700:4700::1111")
                // Keep Xray's own sockets outside this VPN to prevent a routing loop.
                .addDisallowedApplication(packageName)
                .establish() ?: error("اندروید رابط VPN را ایجاد نکرد.")

            vpnInterface = established
            val controller = Libv2ray.newCoreController(callback)
            coreController = controller
            controller.startLoop(config.toString(), established.fd)
            if (!controller.isRunning) error("هسته Xray شروع نشد.")

            getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_XRAY_WAS_USED, true)
                .apply()
            updateNotification("اتصال Xray فعال است")
            sendStatus("تونل Xray فعال شد. اتصال به سرور را با بازکردن یک صفحه یا بازی آزمایش کن.")
        } catch (error: Exception) {
            sendStatus("اجرای Xray ناموفق بود: ${error.message ?: error.javaClass.simpleName}")
            stopCoreAndInterface()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopTunnel() {
        stopCoreAndInterface()
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_XRAY_WAS_USED, false)
            .apply()
        sendStatus("اتصال Xray قطع شد.")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopCoreAndInterface() {
        try {
            coreController?.stopLoop()
        } catch (_: Exception) {
        }
        coreController = null
        try {
            vpnInterface?.close()
        } catch (_: Exception) {
        }
        vpnInterface = null
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "اتصال VPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = buildNotification("در حال راه‌اندازی Xray...")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("ILIYA VPN")
            .setContentText(message)
            .setOngoing(true)
            .build()
    }

    private fun sendStatus(message: String) {
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, message)
        )
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopCoreAndInterface()
        super.onDestroy()
    }
}
