package com.mindful.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * Waits politely while another VPN owns Android's single VPN slot.
 *
 * Recovery is deliberately checked only once every 10 minutes. If any VPN
 * transport is currently active while MINDFUL is inactive, we assume another
 * VPN owns the slot and do not try to start MINDFUL.
 */
class VpnHandoverMonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var connectivityManager: ConnectivityManager? = null

    private val recoveryCheck = object : Runnable {
        override fun run() {
            checkAndRecover()
            handler.postDelayed(this, RECOVERY_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification("Waiting for the next 10-minute VPN check."))
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        // Do not compete immediately with the VPN that just replaced MINDFUL.
        handler.postDelayed(recoveryCheck, RECOVERY_INTERVAL_MS)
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

    @Synchronized
    private fun checkAndRecover() {
        val prefs = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) {
            stopSelf()
            return
        }

        if (AdultContentVpnService.active) {
            // Recovery is complete. The VPN service will start a fresh monitor
            // itself if Android later revokes its VPN ownership again.
            stopSelf()
            return
        }

        // VPN consent can be revoked independently of the service. Do not
        // waste recovery attempts when Android requires the user to approve it again.
        if (VpnService.prepare(this) != null) {
            updateNotification("VPN permission needed · open MINDFUL to enable protection again.")
            Log.w(TAG, "VPN consent is missing; automatic recovery requires user approval")
            return
        }

        val manager = connectivityManager
        if (manager == null) {
            updateNotification("VPN status unavailable · will check again in 10 minutes.")
            Log.w(TAG, "ConnectivityManager unavailable; recovery deferred")
            return
        }

        val anotherVpnIsConnected = try {
            manager.allNetworks.any { network ->
                manager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to inspect active VPN networks; recovery deferred for safety", e)
            updateNotification("Could not verify VPN status · will check again in 10 minutes.")
            return
        }

        if (anotherVpnIsConnected) {
            updateNotification("Another VPN is connected · MINDFUL will wait 10 minutes.")
            Log.i(TAG, "Another VPN detected; skipping this recovery attempt")
            return
        }

        updateNotification("No other VPN detected · trying to restore MINDFUL protection.")
        try {
            val startIntent = Intent(this, AdultContentVpnService::class.java).apply {
                action = AdultContentVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(startIntent)
            } else {
                startService(startIntent)
            }
            Log.i(TAG, "Requested MINDFUL VPN recovery; next check is in 10 minutes")
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start MINDFUL VPN recovery; next check will retry", e)
            updateNotification("Reconnect attempt failed · will try again in 10 minutes.")
        }
    }

    private fun notification(message: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MINDFUL VPN recovery", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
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
        handler.removeCallbacks(recoveryCheck)
        connectivityManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "MindfulVpnHandover"
        private const val CHANNEL_ID = "mindful_vpn_handover"
        private const val NOTIFICATION_ID = 555
        private const val RECOVERY_INTERVAL_MS = 10 * 60 * 1000L
    }
}
