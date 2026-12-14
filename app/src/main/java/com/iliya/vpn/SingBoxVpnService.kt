package com.iliya.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.*
import java.io.File

/**
 * Minimal Android VpnService bridge for the sing-box libbox engine.
 * Optional platform integrations (root shell, bridge, neighbor monitor) are intentionally disabled.
 */
class SingBoxVpnService : VpnService(), PlatformInterface, CommandServerHandler {
    companion object {
        const val ACTION_START = "com.iliya.vpn.START"
        const val ACTION_STOP = "com.iliya.vpn.STOP"
        const val EXTRA_CONFIG = "config"
        private const val CHANNEL_ID = "iliya_vpn"
        private const val NOTIFICATION_ID = 41
        private const val TAG = "IliyaSingBox"
    }

    private var commandServer: CommandServer? = null
    private var tunDescriptor: ParcelFileDescriptor? = null
    private var currentConfig: String? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("در حال آماده‌سازی موتور VPN"))
        try {
            val setupOptions = newSetupOptions()
            setupOptions.basePath = filesDir.absolutePath
            setupOptions.workingPath = getExternalFilesDir(null)?.absolutePath ?: filesDir.absolutePath
            setupOptions.tempPath = cacheDir.absolutePath
            setup(setupOptions)
            setupOptions.close()
            commandServer = checkNotNull(newCommandServer(this, this))
            commandServer!!.start()
        } catch (e: Exception) {
            Log.e(TAG, "libbox initialization failed", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopEngine()
            ACTION_START -> {
                val config = intent.getStringExtra(EXTRA_CONFIG).orEmpty()
                if (config.isBlank()) {
                    stopWithError("کانفیگ خالی است")
                } else {
                    startEngine(config)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startEngine(config: String) {
        try {
            val server = commandServer ?: error("موتور sing-box آماده نیست")
            currentConfig = config
            newOverrideOptions().use { options ->
                server.startOrReloadService(config, options)
            }
            updateNotification("در حال اتصال")
        } catch (e: Exception) {
            Log.e(TAG, "startOrReloadService failed", e)
            stopWithError(e.message ?: "خطا در شروع اتصال")
        }
    }

    private fun stopEngine() {
        runCatching { commandServer?.closeService() }
        runCatching { tunDescriptor?.close() }
        tunDescriptor = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopWithError(message: String) {
        Log.e(TAG, message)
        updateNotification(message)
        runCatching { commandServer?.closeService() }
        runCatching { tunDescriptor?.close() }
        tunDescriptor = null
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { commandServer?.goClose() }
        commandServer = null
        runCatching { tunDescriptor?.close() }
        tunDescriptor = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = super.onBind(intent)

    override fun openTun(options: TunOptionsRef?): Int {
        requireNotNull(options).use { tun ->
            check(prepare(this) == null) { "مجوز VPN صادر نشده است" }
            val builder = Builder().setSession("ILIYA VPN").setMtu(tun.getMTU())
            for (address in tun.getInet4Address()) builder.addAddress(address.address, address.prefix)
            for (address in tun.getInet6Address()) builder.addAddress(address.address, address.prefix)
            if (tun.getAutoRoute()) {
                if (tun.getDNSMode() != DNSModeDisabled) {
                    for (dns in tun.getDNSServerAddress()) builder.addDnsServer(dns)
                }
                for (route in tun.getInet4RouteRange()) builder.addRoute(route.address, route.prefix)
                for (route in tun.getInet6RouteRange()) builder.addRoute(route.address, route.prefix)
            }
            val pfd = builder.establish() ?: error("ساخت رابط TUN ناموفق بود")
            tunDescriptor?.close()
            tunDescriptor = pfd
            return pfd.fd
        }
    }

    override fun autoDetectInterfaceControl(fd: Int) { protect(fd) }
    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true
    override fun findConnectionOwner(ipProtocol: Int, sourceAddress: String, sourcePort: Int, destinationAddress: String, destinationPort: Int): ConnectionOwner =
        newConnectionOwner()
    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) {}
    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) { listener?.close() }
    override fun getInterfaces(): List<io.nekohasekai.libbox.NetworkInterface> = emptyList()
    override fun underNetworkExtension(): Boolean = false
    override fun underAppStore(): Boolean = false
    override fun includeAllNetworks(): Boolean = false
    override fun clearDNSCache() {}
    override fun readWIFIState(): WIFIState? = null
    override fun localDNSTransport(): LocalDNSTransport? = null
    override fun startNeighborMonitor(listener: NeighborUpdateListenerRef?) { listener?.close() }
    override fun closeNeighborMonitor(listener: NeighborUpdateListenerRef?) { listener?.close() }
    override fun usePlatformShell(): Boolean = false
    override fun checkPlatformShell() { error("Platform shell is disabled") }
    override fun openShellSession(user: PlatformUser?, command: String, environ: List<String>, term: String, rows: Int, cols: Int): ShellSession =
        error("Platform shell is disabled")
    override fun readSystemSSHHostKey(): String = ""
    override fun lookupSFTPServer(): String = ""
    override fun tailscaleHostname(): String = "ILIYA VPN"
    override fun usePlatformBridge(): Boolean = false
    override fun createBridge(options: BridgeOptions?): BridgeSession = error("Platform bridge is disabled")
    override fun usePlatformAutoRedirect(): Boolean = false
    override fun createAutoRedirect(options: ByteArray, handler: AutoRedirectHandlerRef?): AutoRedirectSession =
        error("Platform auto-redirect is disabled")
    override fun lookupUser(username: String): PlatformUser = error("Platform user lookup is disabled")
    override fun registerMyInterface(name: String) {}
    override fun sendNotification(notification: io.nekohasekai.libbox.Notification?) {}
    override fun cancelNotification(identifier: String, typeID: Int) {}

    override fun serviceStop() { stopEngine() }
    override fun serviceReload() { currentConfig?.let(::startEngine) }
    override fun getSystemProxyStatus(): SystemProxyStatus = newSystemProxyStatus()
    override fun setSystemProxyEnabled(isEnabled: Boolean) {}
    override fun triggerNativeCrash() { throw RuntimeException("native crash requested") }
    override fun writeDebugMessage(message: String) { Log.d(TAG, message) }
    override fun connectSSHAgent(): Int = -1

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "ILIYA VPN", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setContentTitle("ILIYA VPN").setContentText(message)
            .setSmallIcon(android.R.drawable.stat_sys_warning).setOngoing(true).build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }
}
