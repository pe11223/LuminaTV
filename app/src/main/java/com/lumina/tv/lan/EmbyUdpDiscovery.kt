package com.lumina.tv.lan

import com.lumina.tv.data.emby.DiscoveredServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

object EmbyUdpDiscovery {
    private const val DISCOVERY_PORT = 7359
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun discoverProbe(
        probeMessage: String,
        serverType: String,
        timeoutMs: Int
    ): List<DiscoveredServer> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredServer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 450
                val msg = probeMessage.toByteArray(Charsets.UTF_8)
                val packet = DatagramPacket(
                    msg,
                    msg.size,
                    InetAddress.getByName("255.255.255.255"),
                    DISCOVERY_PORT
                )
                socket.send(packet)

                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val reply = DatagramPacket(buf, buf.size)
                        socket.receive(reply)
                        val raw = String(reply.data, 0, reply.length, Charsets.UTF_8)
                        val parsed = json.decodeFromString<DiscoveredServer>(raw)
                        if (parsed.address.isNotBlank()) {
                            val tagged = parsed.copy(serverType = serverType)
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

    suspend fun discover(timeoutMs: Int = 2500): List<DiscoveredServer> = coroutineScope {
        val embyDef = async { discoverProbe("who is EmbyServer?", "emby", timeoutMs) }
        val jellyfinDef = async { discoverProbe("who is JellyfinServer?", "jellyfin", timeoutMs) }
        val merged = linkedMapOf<String, DiscoveredServer>()
        for (srv in embyDef.await() + jellyfinDef.await()) {
            val key = srv.id.ifBlank { srv.address.lowercase() }
            merged.putIfAbsent(key, srv)
        }
        merged.values.toList()
    }
}
