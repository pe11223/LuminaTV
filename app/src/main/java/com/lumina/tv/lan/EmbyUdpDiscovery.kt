package com.lumina.tv.lan

import android.content.Context
import android.net.wifi.WifiManager
import com.lumina.tv.data.emby.DiscoveredServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL

object EmbyUdpDiscovery {
    private const val DISCOVERY_PORT = 7359
    private const val EMULATOR_HOST_IP = "10.0.2.2"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    internal fun buildProbeTargets(
        subnetBroadcasts: List<String>,
        hasEmulatorNatInterface: Boolean
    ): List<String> {
        val targets = linkedSetOf<String>()
        targets.add("255.255.255.255")
        for (raw in subnetBroadcasts) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty() &&
                trimmed != "0.0.0.0" &&
                !trimmed.startsWith("127.")
            ) {
                targets.add(trimmed)
            }
        }
        if (hasEmulatorNatInterface) {
            targets.add(EMULATOR_HOST_IP)
        }
        return targets.toList()
    }

    internal fun normalizeDiscoveredAddress(
        rawAddress: String,
        senderHost: String?
    ): String {
        val trimmed = rawAddress.trim().trimEnd('/')
        if (trimmed.isEmpty()) return trimmed

        val cleanSender = senderHost?.trim()?.removePrefix("/")?.takeIf { candidate ->
            candidate.isNotEmpty() &&
                !candidate.startsWith("127.") &&
                candidate != "0.0.0.0" &&
                candidate != "255.255.255.255" &&
                candidate != "::1" &&
                candidate != "[::1]"
        } ?: return trimmed

        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase() ?: return@runCatching trimmed
            val isLoopbackOrWildcard = host == "127.0.0.1" ||
                host == "localhost" ||
                host == "0.0.0.0" ||
                host == "::1" ||
                host == "[::1]"
            if (!isLoopbackOrWildcard) return@runCatching trimmed

            val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "http"
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val pathPart = uri.rawPath?.trimEnd('/').orEmpty()
            "$scheme://$cleanSender$portPart$pathPart"
        }.getOrDefault(trimmed)
    }

    private fun collectLocalNetworkInfo(): Pair<List<String>, Boolean> {
        val broadcasts = linkedSetOf<String>()
        var hasEmulatorNat = false
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ifAddr in nif.interfaceAddresses) {
                    val addr = ifAddr.address
                    if (addr is Inet4Address) {
                        val ip = addr.hostAddress.orEmpty()
                        if (ip.startsWith("10.0.2.")) {
                            hasEmulatorNat = true
                        }
                        val brd = ifAddr.broadcast?.hostAddress.orEmpty()
                        if (brd.isNotEmpty() && brd != "0.0.0.0" && !brd.startsWith("127.")) {
                            broadcasts.add(brd)
                        }
                    }
                }
            }
        }
        return broadcasts.toList() to hasEmulatorNat
    }

    private fun sendBurst(
        socket: DatagramSocket,
        msg: ByteArray,
        targets: List<String>
    ) {
        for (target in targets) {
            runCatching {
                val packet = DatagramPacket(
                    msg,
                    msg.size,
                    InetAddress.getByName(target),
                    DISCOVERY_PORT
                )
                socket.send(packet)
            }
        }
    }

    private suspend fun discoverProbe(
        probeMessage: String,
        serverType: String,
        targets: List<String>,
        timeoutMs: Int
    ): List<DiscoveredServer> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredServer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350
                val msg = probeMessage.toByteArray(Charsets.UTF_8)
                val startTime = System.currentTimeMillis()
                val deadline = startTime + timeoutMs
                var secondBurstSent = false

                sendBurst(socket, msg, targets)

                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    if (!secondBurstSent &&
                        found.isEmpty() &&
                        System.currentTimeMillis() - startTime >= 600L
                    ) {
                        secondBurstSent = true
                        sendBurst(socket, msg, targets)
                    }
                    try {
                        val reply = DatagramPacket(buf, buf.size)
                        socket.receive(reply)
                        val raw = String(reply.data, 0, reply.length, Charsets.UTF_8)
                        val parsed = json.decodeFromString<DiscoveredServer>(raw)
                        val normalizedAddr = normalizeDiscoveredAddress(
                            rawAddress = parsed.address,
                            senderHost = reply.address?.hostAddress
                        )
                        if (normalizedAddr.isNotBlank()) {
                            val tagged = parsed.copy(address = normalizedAddr, serverType = serverType)
                            val key = "$serverType|${tagged.id.ifBlank { tagged.address }}"
                            found[key] = tagged
                        }
                    } catch (_: SocketTimeoutException) {
                        // Keep waiting until deadline
                    } catch (_: Exception) {
                        // Ignore malformed packets
                    }
                }
            }
        }
        found.values.toList()
    }

    private suspend fun probeEmulatorHttpFallback(): DiscoveredServer? = withContext(Dispatchers.IO) {
        val baseUrl = "http://$EMULATOR_HOST_IP:8096"
        var conn: HttpURLConnection? = null
        runCatching {
            conn = (URL("$baseUrl/System/Info/Public").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 900
                readTimeout = 900
                setRequestProperty("Accept", "application/json")
            }
            if (conn!!.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            val body = conn!!.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val obj = json.parseToJsonElement(body).jsonObject
            val serverName = obj["ServerName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val id = obj["Id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (serverName.isEmpty() && id.isEmpty()) return@runCatching null
            val productName = obj["ProductName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val serverType = if (productName.contains("jellyfin", ignoreCase = true)) "jellyfin" else "emby"
            DiscoveredServer(
                address = baseUrl,
                id = id.ifBlank { baseUrl },
                name = serverName.ifBlank { if (serverType == "jellyfin") "Jellyfin" else "Emby" },
                serverType = serverType
            )
        }.onFailure {
            // Best-effort fallback only
        }.getOrNull().also {
            runCatching { conn?.disconnect() }
        }
    }

    suspend fun discover(
        timeoutMs: Int = 2500,
        context: Context? = null
    ): List<DiscoveredServer> = withContext(Dispatchers.IO) {
        val multicastLock = context?.let { ctx ->
            runCatching {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wm?.createMulticastLock("lumina_lan_discovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
        }

        try {
            val (subnetBroadcasts, hasEmulatorNat) = collectLocalNetworkInfo()
            val targets = buildProbeTargets(subnetBroadcasts, hasEmulatorNat)

            val udpServers = coroutineScope {
                val embyDef = async { discoverProbe("who is EmbyServer?", "emby", targets, timeoutMs) }
                val jellyfinDef = async { discoverProbe("who is JellyfinServer?", "jellyfin", targets, timeoutMs) }
                val merged = linkedMapOf<String, DiscoveredServer>()
                for (srv in embyDef.await() + jellyfinDef.await()) {
                    val key = srv.id.ifBlank { srv.address.lowercase() }
                    merged.putIfAbsent(key, srv)
                }
                merged.values.toList()
            }

            if (udpServers.isNotEmpty()) {
                return@withContext udpServers
            }

            if (hasEmulatorNat) {
                val fallback = probeEmulatorHttpFallback()
                if (fallback != null) {
                    return@withContext listOf(fallback)
                }
            }

            emptyList()
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
    }
}
