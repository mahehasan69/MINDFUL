package com.mindful.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Independent foreground monitor. Unlike the VPN service, this service is not
 * itself a VpnService and can remain alive while another app owns Android's VPN.
 */
class VpnHandoverMonitorService : Service() {
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var reconnectRequested = false

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification("Waiting for the other VPN to disconnect."))
        val manager = getSystemService(ConnectivityManager::class.java) ?: run {
            stopSelf()
            return
        }
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                checkNetwork(manager)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    reconnectIfProtectionStillEnabled()
                }
            }
        }
        callback = networkCallback
        try {
            manager.registerDefaultNetworkCallback(networkCallback)
            // Handle the case where the competing VPN disconnected before registration.
            checkNetwork(manager)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to monitor default network for VPN handover", e)
            stopSelf()
        }
    }

    private fun checkNetwork(manager: ConnectivityManager) {
        val network = manager.activeNetwork ?: return
        val caps = manager.getNetworkCapabilities(network) ?: return
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) reconnectIfProtectionStillEnabled()
    }

    @Synchronized
    private fun reconnectIfProtectionStillEnabled() {
        if (reconnectRequested) return
        val prefs = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) {
            stopSelf()
            return
        }
        reconnectRequested = true
        try {
            val intent = Intent(this, AdultContentVpnService::class.java).apply {
                action = AdultContentVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            Log.i(TAG, "Requested MINDFUL VPN restoration after competing VPN disconnected")
            stopSelf()
        } catch (e: Exception) {
            reconnectRequested = false
            Log.e(TAG, "Unable to request MINDFUL VPN restoration", e)
        }
    }

    private fun notification(message: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MINDFUL VPN handover", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
            else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("MINDFUL protection")
            .setContentText(message)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        callback?.let {
            try { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
            catch (_: Exception) { }
        }
        callback = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "MindfulVpnHandover"
        private const val CHANNEL_ID = "mindful_vpn_handover"
        private const val NOTIFICATION_ID = 555
    }
}
