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
 * Long-lived foreground observer started from the user's protection toggle.
 * It must exist before Android revokes MINDFUL's VPN, so recovery does not
 * depend on starting a service from VpnService.onRevoke().
 */
class VpnHandoverMonitorService : Service() {
    private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var hasObservedVpn = false
    @Volatile private var reconnectRequested = false

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification("Automatic recovery is ready."))
        val manager = getSystemService(ConnectivityManager::class.java) ?: run {
            stopSelf()
            return
        }
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = inspectDefaultNetwork(manager)
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (network != manager.activeNetwork) return
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    hasObservedVpn = true
                    reconnectRequested = false
                    updateNotification("VPN detected · monitoring for its disconnect.")
                } else if (hasObservedVpn) {
                    requestVpnRecovery()
                }
            }
            override fun onLost(network: Network) = inspectDefaultNetwork(manager)
        }
        callback = networkCallback
        try {
            manager.registerDefaultNetworkCallback(networkCallback)
            inspectDefaultNetwork(manager)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to register VPN handover observer", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val enabled = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
            .getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)
        if (!enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun inspectDefaultNetwork(manager: ConnectivityManager) {
        val network = manager.activeNetwork ?: return
        val capabilities = manager.getNetworkCapabilities(network) ?: return
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            hasObservedVpn = true
            reconnectRequested = false
            updateNotification("VPN detected · monitoring for its disconnect.")
        } else if (hasObservedVpn) {
            requestVpnRecovery()
        }
    }

    @Synchronized
    private fun requestVpnRecovery() {
        if (reconnectRequested) return
        val prefs = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) {
            stopSelf()
            return
        }
        reconnectRequested = true
        updateNotification("Other VPN disconnected · restoring MINDFUL protection.")
        try {
            val intent = Intent(this, AdultContentVpnService::class.java).apply {
                action = AdultContentVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            Log.i(TAG, "Requested VPN recovery after default network left VPN transport")
        } catch (e: Exception) {
            reconnectRequested = false
            Log.e(TAG, "Unable to start MINDFUL VPN recovery", e)
        }
    }

    private fun notification(message: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MINDFUL VPN recovery", NotificationManager.IMPORTANCE_LOW)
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

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(message))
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
