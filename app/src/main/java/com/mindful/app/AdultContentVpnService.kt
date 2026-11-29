package com.mindful.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DNS-only adult-domain filter. It routes DNS queries addressed to the VPN's
 * private DNS address through this service; ordinary app traffic is not tunneled.
 */
class AdultContentVpnService : VpnService() {
    private var tunnel: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    @Volatile private var blockedDomains: Set<String> = starterDomains

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        scheduleBlocklistUpdates()
        reloadCustomDomains()
        executor.execute { refreshBlocklist() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(PREF_PROTECTION_ENABLED, false).apply()
                running.set(false)
                active = false
                try { tunnel?.close() } catch (_: Exception) {}
                tunnel = null
                stopService(Intent(this, VpnHandoverMonitorService::class.java))
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_BLOCKLIST -> reloadCustomDomains()
        }
        if (!running.get()) establishTunnel()
        return START_STICKY
    }

    private fun reloadCustomDomains() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val custom = prefs.getStringSet(PREF_CUSTOM_DOMAINS, emptySet()).orEmpty()
        downloadedDomains = prefs.getStringSet(PREF_DOWNLOADED_DOMAINS, emptySet()).orEmpty()
        blockedDomains = starterDomains + downloadedDomains + custom
        Log.i(TAG, "Loaded ${downloadedDomains.size} saved and ${custom.size} custom domains")
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun scheduleBlocklistUpdates() {
        val workManager = WorkManager.getInstance(applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val refresh = PeriodicWorkRequestBuilder<AdultBlocklistWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            BLOCKLIST_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            refresh
        )
        val initial = OneTimeWorkRequestBuilder<AdultBlocklistWorker>()
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniqueWork(
            BLOCKLIST_INITIAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            initial
        )
    }

    private fun establishTunnel() {
        try {
            val builder = Builder()
                .setSession("MINDFUL Adult Protection")
                .setMtu(1500)
                .addAddress(TUN_ADDRESS, 32)
                .addAddress(TUN_IPV6_ADDRESS, 128)
                .addDnsServer(VPN_ADDRESS)
                .addDnsServer(VPN_IPV6_ADDRESS)
                .addRoute(VPN_ADDRESS, 32)
                .addRoute(VPN_IPV6_ADDRESS, 128)
            val established = builder.establish()
            if (established == null) {
                active = false
                running.set(false)
                Log.i(TAG, "VPN is currently owned by another app; waiting for the default network to become available")
                startHandoverMonitor()
                updateNotification("Waiting for another VPN to disconnect.")
                return
            }
            tunnel = established
            val fd = established.fileDescriptor
            running.set(true)
            active = true
                updateNotification("Adult-domain DNS filtering is running.")
            executor.execute { packetLoop(fd) }
        } catch (e: Exception) {
            active = false
            running.set(false)
            Log.e(TAG, "Unable to establish DNS filter VPN; waiting for another VPN to disconnect", e)
            startHandoverMonitor()
            updateNotification("Protection paused · waiting to reconnect.")
        } finally {
        }
    }

    private fun startHandoverMonitor() {
        try {
            val intent = Intent(this, VpnHandoverMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Could not start independent VPN handover monitor", e)
        }
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun packetLoop(fd: java.io.FileDescriptor) {
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)
        val packet = ByteArray(32767)
        while (running.get()) {
            try {
                val length = input.read(packet)
                if (length <= 0) continue
                when ((packet[0].toInt() ushr 4) and 0x0f) {
                    4 -> handleIpv4Packet(packet, length, output)
                    6 -> handleIpv6Packet(packet, length, output)
                }
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "DNS packet processing failed", e)
            }
        }
    }

    private fun handleIpv4Packet(packet: ByteArray, length: Int, output: FileOutputStream) {
        if (length < 28) return
        val version = (packet[0].toInt() ushr 4) and 0x0f
        val ihl = (packet[0].toInt() and 0x0f) * 4
        if (version != 4 || ihl < 20 || length < ihl + 8 || packet[9].toInt() != 17) return
        val udpOffset = ihl
        val destinationPort = u16(packet, udpOffset + 2)
        if (destinationPort != 53) return
        val dnsOffset = udpOffset + 8
        val udpLength = u16(packet, udpOffset + 4)
        val dnsLength = udpLength - 8
        if (dnsLength < 17 || dnsOffset + dnsLength > length) return
        val query = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val domain = readQuestionName(query)?.trimEnd('.')?.lowercase() ?: return
        val blocked = isBlocked(domain)
        val response = if (blocked) {
            recordBlockedLookup()
            blockedResponse(query)
        } else {
            forwardDns(query)
        }
        if (response == null || response.size > 60000) return
        val reply = buildIpv4UdpReply(packet, ihl, udpOffset, response)
        output.write(reply)
    }

    private fun handleIpv6Packet(packet: ByteArray, length: Int, output: FileOutputStream) {
        // IPv6 base header only. Extension-header chains and fragments are ignored safely.
        if (length < 48 || ((packet[0].toInt() ushr 4) and 0x0f) != 6) return
        if ((packet[6].toInt() and 0xff) != 17) return
        val udpOffset = 40
        if (u16(packet, udpOffset + 2) != 53) return
        val udpLength = u16(packet, udpOffset + 4)
        val dnsLength = udpLength - 8
        if (dnsLength < 17 || udpOffset + udpLength > length) return
        val query = packet.copyOfRange(udpOffset + 8, udpOffset + 8 + dnsLength)
        val domain = readQuestionName(query)?.trimEnd('.')?.lowercase() ?: return
        val response = if (isBlocked(domain)) {
            recordBlockedLookup()
            blockedResponse(query)
        } else {
            forwardDns(query)
        } ?: return
        if (response.size > 60000) return
        output.write(buildIpv6UdpReply(packet, response))
    }

    private fun buildIpv6UdpReply(request: ByteArray, dns: ByteArray): ByteArray {
        val udpLength = 8 + dns.size
        val result = ByteArray(40 + udpLength)
        request.copyInto(result, 0, 0, 40)
        // Swap IPv6 source and destination addresses.
        for (i in 0 until 16) {
            result[8 + i] = request[24 + i]
            result[24 + i] = request[8 + i]
        }
        put16(result, 4, udpLength)
        result[7] = 64
        put16(result, 40, u16(request, 42))
        put16(result, 42, u16(request, 40))
        put16(result, 44, udpLength)
        put16(result, 46, 0)
        dns.copyInto(result, 48)
        put16(result, 46, ipv6UdpChecksum(result, udpLength))
        return result
    }

    private fun ipv6UdpChecksum(packet: ByteArray, udpLength: Int): Int {
        var sum = 0L
        fun addWord(value: Int) { sum += value.toLong() }
        var p = 8
        while (p < 40) {
            addWord(u16(packet, p))
            p += 2
        }
        addWord((udpLength ushr 16) and 0xffff)
        addWord(udpLength and 0xffff)
        addWord(17) // UDP next-header value in the IPv6 pseudo-header.
        p = 40
        while (p + 1 < 40 + udpLength) {
            addWord(u16(packet, p))
            p += 2
        }
        if (p < 40 + udpLength) addWord((packet[p].toInt() and 0xff) shl 8)
        while ((sum ushr 16) != 0L) sum = (sum and 0xffff) + (sum ushr 16)
        val checksum = sum.inv().toInt() and 0xffff
        return if (checksum == 0) 0xffff else checksum
    }

    private fun forwardDns(query: ByteArray): ByteArray? {
        val servers = listOf(UPSTREAM_DNS, FALLBACK_UPSTREAM_DNS)
        for (serverAddress in servers) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                if (!protect(socket)) throw IllegalStateException("Could not protect upstream DNS socket")
                socket.soTimeout = 2500
                val server = InetAddress.getByName(serverAddress)
                socket.send(DatagramPacket(query, query.size, server, 53))
                val buffer = ByteArray(4096)
                val reply = DatagramPacket(buffer, buffer.size)
                socket.receive(reply)
                return buffer.copyOf(reply.length)
            } catch (error: Exception) {
                Log.w(TAG, "DNS upstream $serverAddress failed; trying fallback if available", error)
            } finally {
                socket?.close()
            }
        }
        recordUpstreamFailure()
        return null
    }

    private fun recordBlockedLookup() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        prefs.edit()
            .putLong(PREF_BLOCKED_LOOKUP_COUNT, prefs.getLong(PREF_BLOCKED_LOOKUP_COUNT, 0L) + 1L)
            .putLong(PREF_LAST_BLOCKED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun recordUpstreamFailure() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        prefs.edit()
            .putLong(PREF_UPSTREAM_FAILURE_COUNT, prefs.getLong(PREF_UPSTREAM_FAILURE_COUNT, 0L) + 1L)
            .putLong(PREF_LAST_UPSTREAM_FAILURE_AT, System.currentTimeMillis())
            .apply()
    }

    private fun isBlocked(domain: String): Boolean {
        // Check hostname suffixes in O(label-count), rather than scanning every
        // entry in a potentially large downloaded blocklist for each DNS query.
        var candidate = domain.trimEnd('.').lowercase()
        while (candidate.isNotEmpty()) {
            if (blockedDomains.contains(candidate)) return true
            val separator = candidate.indexOf('.')
            if (separator < 0) break
            candidate = candidate.substring(separator + 1)
        }
        return false
    }

    private fun blockedResponse(query: ByteArray): ByteArray {
        val response = query.copyOf()
        val flags = u16(response, 2)
        put16(response, 2, (flags or 0x8000 or 0x0080 or 0x0003) and 0xfffb)
        put16(response, 6, 0)
        put16(response, 8, 0)
        put16(response, 10, 0)
        return response
    }

    private fun buildIpv4UdpReply(
        request: ByteArray,
        ipHeaderLength: Int,
        udpOffset: Int,
        dns: ByteArray
    ): ByteArray {
        val totalLength = ipHeaderLength + 8 + dns.size
        val result = ByteArray(totalLength)
        request.copyInto(result, 0, 0, ipHeaderLength)
        // Swap IPv4 source and destination.
        for (i in 0..3) {
            result[12 + i] = request[16 + i]
            result[16 + i] = request[12 + i]
        }
        put16(result, 2, totalLength)
        result[8] = 64
        result[10] = 0; result[11] = 0
        put16(result, 10, ipv4Checksum(result, ipHeaderLength))
        val sourcePort = u16(request, udpOffset + 2)
        val destinationPort = u16(request, udpOffset)
        put16(result, ipHeaderLength, sourcePort)
        put16(result, ipHeaderLength + 2, destinationPort)
        put16(result, ipHeaderLength + 4, 8 + dns.size)
        put16(result, ipHeaderLength + 6, 0)
        dns.copyInto(result, ipHeaderLength + 8)
        return result
    }

    private fun readQuestionName(dns: ByteArray): String? {
        if (dns.size < 17 || u16(dns, 4) < 1) return null
        var p = 12
        val labels = ArrayList<String>()
        while (p < dns.size) {
            val size = dns[p++].toInt() and 0xff
            if (size == 0) break
            if ((size and 0xc0) != 0 || size > 63 || p + size > dns.size) return null
            labels += String(dns, p, size, Charsets.US_ASCII)
            p += size
        }
        if (labels.isEmpty() || p + 4 > dns.size) return null
        return labels.joinToString(".")
    }

    @Volatile private var downloadedDomains: Set<String> = emptySet()

    private fun refreshBlocklist() {
        try {
            val connection = URL(BLOCKLIST_URL).openConnection()
            connection.connectTimeout = 7000
            connection.readTimeout = 12000
            connection.setRequestProperty("User-Agent", "MINDFUL-Adult-Protection/1.0")
            val downloaded = connection.getInputStream().bufferedReader().useLines { lines ->
                lines.mapNotNull { raw ->
                    var line = raw.substringBefore('#').substringBefore('!').trim().lowercase()
                    if (line.isEmpty()) return@mapNotNull null

                    // Accept hosts-file entries, plain domains, and common adblock rules.
                    if (line.startsWith("||")) {
                        line = line.removePrefix("||").substringBefore('^').substringBefore(36.toChar())
                    } else {
                        val fields = line.split(Regex("\\s+")).filter { it.isNotBlank() }
                        line = when {
                            fields.size >= 2 && (fields[0] == "0.0.0.0" || fields[0] == "127.0.0.1" || fields[0] == "::") -> fields[1]
                            else -> fields.firstOrNull() ?: return@mapNotNull null
                        }
                    }

                    line = line.removePrefix("www.").trimEnd('.')
                    if (line.matches(Regex("[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?")) &&
                        line.contains('.') && !line.startsWith('.') && !line.contains("..") &&
                        !line.endsWith(".local")) line else null
                }.toSet()
            }
            downloadedDomains = downloaded
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            prefs.edit()
                .putStringSet(PREF_DOWNLOADED_DOMAINS, downloaded)
                .putLong(PREF_BLOCKLIST_UPDATED_AT, System.currentTimeMillis())
                .putInt(PREF_BLOCKLIST_DOMAIN_COUNT, downloaded.size)
                .apply()
            val custom = prefs.getStringSet(PREF_CUSTOM_DOMAINS, emptySet()).orEmpty()
            blockedDomains = starterDomains + downloaded + custom
            Log.i(TAG, "Loaded ${downloaded.size} downloaded adult domains and ${custom.size} custom domains; ${blockedDomains.size} total")
        } catch (e: Exception) {
            Log.w(TAG, "Using bundled starter blocklist; update failed", e)
        }
    }

    private fun buildNotification(status: String = "Adult-domain DNS filtering is running."): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MINDFUL Adult Protection", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("MINDFUL protection is active")
            .setContentText(status)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        running.set(false)
        active = false
        try { tunnel?.close() } catch (_: Exception) {}
        tunnel = null
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onRevoke() {
        Log.i(TAG, "VPN ownership revoked by Android; keeping handover monitor alive")
        running.set(false)
        active = false
        try { tunnel?.close() } catch (_: Exception) {}
        tunnel = null
        updateNotification("Protection paused · another VPN is active.")
        // Keep recovery independent from the revoked VPN service. Android's
        // VPN interface is already gone; release this service instance cleanly.
        startHandoverMonitor()
        super.onRevoke()
        stopSelf()
    }

    companion object {
        const val ACTION_START = "com.mindful.app.action.START_ADULT_PROTECTION"
        const val ACTION_STOP = "com.mindful.app.action.STOP_ADULT_PROTECTION"
        const val ACTION_REFRESH_BLOCKLIST = "com.mindful.app.action.REFRESH_BLOCKLIST"
        const val VPN_ADDRESS = "10.111.222.1"
        const val PREFS = "mindful_protection"
        const val PREF_CUSTOM_DOMAINS = "custom_blocked_domains"
        const val PREF_DOWNLOADED_DOMAINS = "downloaded_adult_domains"
        const val PREF_BLOCKLIST_UPDATED_AT = "adult_blocklist_updated_at"
        const val PREF_BLOCKLIST_DOMAIN_COUNT = "adult_blocklist_domain_count"
        const val PREF_BLOCKED_LOOKUP_COUNT = "adult_blocked_lookup_count"
        const val PREF_LAST_BLOCKED_AT = "adult_last_blocked_at"
        const val PREF_UPSTREAM_FAILURE_COUNT = "adult_upstream_failure_count"
        const val PREF_LAST_UPSTREAM_FAILURE_AT = "adult_last_upstream_failure_at"
        private const val BLOCKLIST_WORK_NAME = "mindful_adult_blocklist_daily"
        private const val BLOCKLIST_INITIAL_WORK_NAME = "mindful_adult_blocklist_initial"
        const val PREF_PROTECTION_ENABLED = "protection_enabled"
        private const val TUN_ADDRESS = "10.111.222.2"
        private const val VPN_IPV6_ADDRESS = "fd00:1111:2222::1"
        private const val TUN_IPV6_ADDRESS = "fd00:1111:2222::2"
        private const val UPSTREAM_DNS = "1.1.1.1"
        private const val FALLBACK_UPSTREAM_DNS = "8.8.8.8"
        private const val BLOCKLIST_URL = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/domains/porn.txt"
        private const val CHANNEL_ID = "mindful_adult_protection"
        private const val NOTIFICATION_ID = 554
        private const val TAG = "MindfulAdultVPN"
        @Volatile var active: Boolean = false
            private set

        private val starterDomains = setOf(
            "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com",
            "redtube.com", "youporn.com", "tube8.com", "spankbang.com",
            "chaturbate.com", "onlyfans.com", "brazzers.com", "naughtyamerica.com",
            "adultfriendfinder.com", "literotica.com", "rule34.xxx"
        )

        private fun u16(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xff) shl 8) or (data[offset + 1].toInt() and 0xff)

        private fun put16(data: ByteArray, offset: Int, value: Int) {
            data[offset] = (value ushr 8).toByte()
            data[offset + 1] = value.toByte()
        }

        private fun ipv4Checksum(data: ByteArray, length: Int): Int {
            var sum = 0L
            var i = 0
            while (i < length) {
                sum += u16(data, i)
                i += 2
            }
            while ((sum ushr 16) != 0L) sum = (sum and 0xffff) + (sum ushr 16)
            return sum.inv().toInt() and 0xffff
        }
    }
}
