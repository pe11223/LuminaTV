package com.lumina.tv.lan

import com.lumina.tv.data.emby.MediaServerClient
import com.lumina.tv.data.emby.ServerSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

@Serializable
data class LanLoginPayload(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val serverType: String = "auto"
)

class LanWebSetupServer(
    private val embyApi: MediaServerClient,
    private val deviceIdProvider: suspend () -> String,
    private val scope: CoroutineScope,
    val port: Int = 8765
) {
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private val _sessionFlow = MutableSharedFlow<ServerSession>(extraBufferCapacity = 1)
    val sessionFlow: SharedFlow<ServerSession> = _sessionFlow

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun start(defaultServerUrl: String = "") {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val ss = ServerSocket(port)
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        handleClient(client, defaultServerUrl)
                    }
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
    }

    private suspend fun handleClient(socket: Socket, defaultServerUrl: String) {
        socket.use { s ->
            s.soTimeout = 10_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = String(headerBytes, Charsets.UTF_8)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")

            val contentLength = lines.firstOrNull {
                it.startsWith("Content-Length:", ignoreCase = true)
            }?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0

            val body = if (contentLength in 1..65536) {
                val buf = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(buf, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read, Charsets.UTF_8)
            } else ""

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    writeResponse(out, 200, "OK", "text/html; charset=utf-8", buildHtml(defaultServerUrl))
                }
                method == "POST" && path == "/submit" -> {
                    val contentType = lines.firstOrNull {
                        it.startsWith("Content-Type:", ignoreCase = true)
                    } ?: ""
                    val payload = parseLoginPayload(body, contentType)
                    if (payload.serverUrl.isBlank() || payload.username.isBlank()) {
                        writeResponse(
                            out, 400, "Bad Request", "application/json; charset=utf-8",
                            """{"ok":false,"message":"请填写服务器地址和用户名"}"""
                        )
                        return
                    }
                    val deviceId = deviceIdProvider()
                    val result = embyApi.authenticateByName(
                        rawServerUrl = payload.serverUrl,
                        username = payload.username,
                        password = payload.password,
                        deviceId = deviceId,
                        preferredServerType = payload.serverType
                    )
                    result.fold(
                        onSuccess = { session ->
                            _sessionFlow.tryEmit(session)
                            writeResponse(
                                out, 200, "OK", "application/json; charset=utf-8",
                                """{"ok":true,"message":"登录成功，电视端即将自动进入首页"}"""
                            )
                        },
                        onFailure = { err ->
                            val safeMsg = (err.message ?: "登录失败").replace("\"", "'")
                            writeResponse(
                                out, 401, "Unauthorized", "application/json; charset=utf-8",
                                """{"ok":false,"message":"$safeMsg"}"""
                            )
                        }
                    )
                }
                else -> {
                    writeResponse(out, 404, "Not Found", "text/plain; charset=utf-8", "Not Found")
                }
            }
        }
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var matched = 0
        val target = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (out.size() < 16384) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            if (b.toByte() == target[matched]) {
                matched++
                if (matched == 4) return out.toByteArray()
            } else {
                matched = if (b.toByte() == target[0]) 1 else 0
            }
        }
        return null
    }

    private fun writeResponse(out: OutputStream, code: Int, reason: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parseLoginPayload(body: String, contentType: String): LanLoginPayload {
            val trimmed = body.trim()
            if (contentType.contains("application/json", ignoreCase = true) || trimmed.startsWith("{")) {
                return runCatching {
                    lenientJson.decodeFromString<LanLoginPayload>(trimmed)
                }.getOrDefault(LanLoginPayload())
            }
            val map = mutableMapOf<String, String>()
            for (pair in trimmed.split("&")) {
                if (pair.isBlank()) continue
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
            return LanLoginPayload(
                serverUrl = map["serverUrl"].orEmpty().ifBlank { map["url"].orEmpty() },
                username = map["username"].orEmpty().ifBlank { map["user"].orEmpty() },
                password = map["password"].orEmpty().ifBlank { map["pwd"].orEmpty() },
                serverType = map["serverType"].orEmpty().ifBlank { "auto" }
            )
        }

        fun getLocalIpv4Address(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                interfaces.asSequence()
                    .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                    .flatMap { it.inetAddresses.toList().asSequence() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            }.getOrNull()
        }
    }

    private fun buildHtml(defaultServerUrl: String): String = """
        <!doctype html>
        <html lang="zh-CN">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>Lumina TV 快速连接</title>
          <style>
            body{margin:0;background:#0B0E14;color:#F8FAFC;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:20px;box-sizing:border-box}
            .card{width:100%;max-width:420px;background:#131926;border:1px solid #243047;border-radius:18px;padding:28px;box-shadow:0 20px 50px rgba(0,0,0,.45)}
            h1{margin:0 0 6px;font-size:22px;font-weight:600}
            p{margin:0 0 22px;color:#94A3B8;font-size:14px}
            label{display:block;font-size:13px;color:#CBD5E1;margin:14px 0 6px}
            input,select{width:100%;box-sizing:border-box;background:#0B0E14;border:1px solid #2C3A54;color:#F8FAFC;border-radius:10px;padding:12px 14px;font-size:15px;outline:none}
            input:focus,select:focus{border-color:#38BDF8}
            button{width:100%;margin-top:22px;background:#38BDF8;color:#06121E;border:0;border-radius:12px;padding:13px;font-size:16px;font-weight:600;cursor:pointer}
            #msg{margin-top:14px;font-size:14px;text-align:center;min-height:20px}
          </style>
        </head>
        <body>
          <div class="card">
            <h1>Lumina TV · 局域网快连</h1>
            <p>填写你的 Emby 或 Jellyfin 服务器信息，提交后电视将自动登录。</p>
            <form id="f">
              <label>服务器类型</label>
              <select id="serverType">
                <option value="auto" selected>自动识别（推荐）</option>
                <option value="emby">Emby</option>
                <option value="jellyfin">Jellyfin</option>
              </select>
              <label>服务器地址</label>
              <input id="serverUrl" type="url" value="$defaultServerUrl" placeholder="http://192.168.1.97:8096 或 https://media.example.com" required />
              <label>用户名</label>
              <input id="username" type="text" placeholder="admin" required />
              <label>密码</label>
              <input id="password" type="password" placeholder="留空表示无密码" />
              <button type="submit">连接电视端</button>
            </form>
            <div id="msg"></div>
          </div>
          <script>
            document.getElementById('f').addEventListener('submit', async (e) => {
              e.preventDefault();
              const msg = document.getElementById('msg');
              msg.style.color = '#94A3B8';
              msg.textContent = '正在验证连接…';
              try {
                const res = await fetch('/submit', {
                  method: 'POST',
                  headers: {'Content-Type': 'application/json'},
                  body: JSON.stringify({
                    serverType: document.getElementById('serverType').value,
                    serverUrl: document.getElementById('serverUrl').value.trim(),
                    username: document.getElementById('username').value.trim(),
                    password: document.getElementById('password').value
                  })
                });
                const data = await res.json();
                msg.style.color = data.ok ? '#34D399' : '#F87171';
                msg.textContent = data.message || (data.ok ? '成功' : '失败');
              } catch (err) {
                msg.style.color = '#F87171';
                msg.textContent = '请求失败，请确认手机与电视在同一局域网';
              }
            });
          </script>
        </body>
        </html>
    """.trimIndent()
}
