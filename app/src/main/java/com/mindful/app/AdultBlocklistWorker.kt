package com.mindful.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.net.HttpURLConnection
import java.net.IDN
import java.net.URL

/**
 * Refreshes the adult-domain database independently of VPN restarts.
 * The last successful list is persisted so filtering can start offline.
 */
class AdultBlocklistWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(
            AdultContentVpnService.PREFS, Context.MODE_PRIVATE
        )
        return try {
            val connection = (URL(BLOCKLIST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MINDFUL-Adult-Protection/2.0")
            }
            val domains = try {
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("Blocklist HTTP ${connection.responseCode}")
                }
                connection.inputStream.bufferedReader().useLines { lines ->
                    lines.mapNotNull(::parseDomain).toSet()
                }
            } finally {
                connection.disconnect()
            }

            if (domains.isEmpty()) throw IllegalStateException("Downloaded blocklist was empty")
            prefs.edit()
                .putStringSet(AdultContentVpnService.PREF_DOWNLOADED_DOMAINS, domains)
                .putLong(AdultContentVpnService.PREF_BLOCKLIST_UPDATED_AT, System.currentTimeMillis())
                .putInt(AdultContentVpnService.PREF_BLOCKLIST_DOMAIN_COUNT, domains.size)
                .apply()

            // Ask the running service to load the newly persisted list. If Android
            // disallows a background service start, the list remains saved for next start.
            if (prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) {
                try {
                    val intent = Intent(applicationContext, AdultContentVpnService::class.java).apply {
                        action = AdultContentVpnService.ACTION_REFRESH_BLOCKLIST
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        applicationContext.startForegroundService(intent)
                    } else {
                        applicationContext.startService(intent)
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "List saved; live service refresh deferred", error)
                }
            }
            Log.i(TAG, "Saved ${domains.size} adult-blocking domains")
            Result.success()
        } catch (error: Exception) {
            Log.w(TAG, "Blocklist refresh failed; keeping last known-good list", error)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun parseDomain(raw: String): String? {
        var line = raw.substringBefore('#').substringBefore('!').trim().lowercase()
        if (line.isEmpty()) return null

        if (line.startsWith("||")) {
            line = line.removePrefix("||").substringBefore('^').substringBefore('$')
        } else {
            val fields = line.split(Regex("\\s+")).filter(String::isNotBlank)
            line = when {
                fields.size >= 2 && fields[0] in setOf("0.0.0.0", "127.0.0.1", "::") -> fields[1]
                else -> fields.firstOrNull() ?: return null
            }
        }

        line = line.removePrefix("www.").trimEnd('.')
        return try {
            val ascii = IDN.toASCII(line, IDN.USE_STD3_ASCII_RULES).lowercase()
            if (ascii.length > 253 || !ascii.contains('.') ||
                ascii.split('.').any { it.isEmpty() || it.length > 63 } ||
                ascii.split('.').any { label -> !label.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?")) }
            ) null else ascii
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        private const val TAG = "MindfulBlocklist"
        private const val BLOCKLIST_URL =
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/domains/porn.txt"
    }
}
