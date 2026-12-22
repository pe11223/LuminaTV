package com.lumina.tv.lan

import com.lumina.tv.data.emby.DiscoveredServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

object EmbyUdpDiscovery {
    private const val EMBY_DISCOVERY_PORT = 7359
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun discover(timeoutMs: Int = 2500): List<DiscoveredServer> =
        withContext(Dispatchers.IO) {
            val found = linkedMapOf<String, DiscoveredServer>()
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 500
                    val msg = "who is EmbyServer?".toByteArray(Charsets.UTF_8)
                    val packet = DatagramPacket(
                        msg,
                        msg.size,
                        InetAddress.getByName("255.255.255.255"),
                        EMBY_DISCOVERY_PORT
                    )
                    socket.send(packet)

                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buf = ByteArray(4096)
                    while (System.currentTimeMillis() < deadline) {
                        try {
                            val reply = DatagramPacket(buf, buf.size)
                            socket.receive(reply)
                            val raw = String(reply.data, 0, reply.length, Charsets.UTF_8)
                            val server = json.decodeFromString<DiscoveredServer>(raw)
                            if (server.address.isNotBlank()) {
                                val key = server.id.ifBlank { server.address }
                                found[key] = server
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
}
