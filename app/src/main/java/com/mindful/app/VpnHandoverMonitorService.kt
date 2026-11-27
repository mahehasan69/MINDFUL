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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * Long-lived foreground observer started from the user's protection toggle.
 * It watches the default network and retries VPN recovery after a competing
 * VPN releases ownership.
 */
class VpnHandoverMonitorService : Service() {
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var hasObservedVpn = false
    @Volatile private var lastRecoveryAttemptAt = 0L
    private var connectivityManager: ConnectivityManager? = null

    private val poll = object : Runnable {
        override fun run() {
            connectivityManager?.let { inspectDefaultNetwork(it) }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification("Automatic recovery is ready."))
        val manager = getSystemService(ConnectivityManager::class.java) ?: run {
            stopSelf()
            return
        }
        connectivityManager = manager
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                inspectDefaultNetwork(manager)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                // registerDefaultNetworkCallback only reports the current default
                // network. Do not compare against activeNetwork here: Android can
                // deliver this callback before activeNetwork reflects the change.
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    hasObservedVpn = true
                    updateNotification("VPN detected · monitoring for its disconnect.")
                } else if (hasObservedVpn) {
                    requestVpnRecovery()
                }
            }

            override fun onLost(network: Network) {
                inspectDefaultNetwork(manager)
            }
        }
        callback = networkCallback
        try {
            manager.registerDefaultNetworkCallback(networkCallback)
            inspectDefaultNetwork(manager)
            handler.post(poll)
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
            updateNotification("VPN detected · monitoring for its disconnect.")
        } else if (hasObservedVpn) {
            requestVpnRecovery()
        }
    }

    @Synchronized
    private fun requestVpnRecovery() {
        val prefs = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) {
            stopSelf()
            return
        }
        if (AdultContentVpnService.active) return

        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRecoveryAttemptAt < RECOVERY_RETRY_MS) return
        lastRecoveryAttemptAt = now
        updateNotification("Other VPN disconnected · restoring MINDFUL protection.")
        try {
            val intent = Intent(this, AdultContentVpnService::class.java).apply {
                action = AdultContentVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Log.i(TAG, "Requested MINDFUL VPN recovery; monitor will retry until the tunnel is active")
        } catch (e: Exception) {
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
        handler.removeCallbacks(poll)
        callback?.let {
            try { connectivityManager?.unregisterNetworkCallback(it) }
            catch (_: Exception) { }
        }
        callback = null
        connectivityManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "MindfulVpnHandover"
        private const val CHANNEL_ID = "mindful_vpn_handover"
        private const val NOTIFICATION_ID = 555
        private const val POLL_INTERVAL_MS = 1_000L
        private const val RECOVERY_RETRY_MS = 2_500L
    }
}
