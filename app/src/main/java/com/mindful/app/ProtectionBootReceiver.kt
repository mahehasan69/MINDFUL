package com.mindful.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log

class ProtectionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences(AdultContentVpnService.PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) return
        if (VpnService.prepare(context) != null) {
            Log.i("MindfulProtectionBoot", "VPN approval is no longer available; protection was not started")
            return
        }
        try {
            val monitorIntent = Intent(context, VpnHandoverMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(monitorIntent)
            else context.startService(monitorIntent)

            val serviceIntent = Intent(context, AdultContentVpnService::class.java).apply {
                action = AdultContentVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
        } catch (error: Exception) {
            Log.e("MindfulProtectionBoot", "Could not restart protection after reboot", error)
        }
    }
}
