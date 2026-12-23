package com.lumina.tv.ui.screens.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.DiscoveredServer
import com.lumina.tv.data.emby.MediaServerClient
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.lan.EmbyUdpDiscovery
import com.lumina.tv.lan.LanWebSetupServer
import com.lumina.tv.lan.QrCodeUtil
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SetupScreen(
    embyApi: MediaServerClient,
    deviceIdProvider: suspend () -> String,
    onAuthenticated: suspend (ServerSession) -> Unit,
    onBack: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var discovered by remember { mutableStateOf<List<DiscoveredServer>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var selectedAddress by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("正在扫描局域网 Emby 服务器…") }

    val tvIp = remember { LanWebSetupServer.getLocalIpv4Address() ?: "127.0.0.1" }
    val webUrl = "http://$tvIp:8765"
    val qrBitmap = remember(webUrl) { QrCodeUtil.generate(webUrl, 340) }

    val webServer = remember {
        LanWebSetupServer(embyApi, deviceIdProvider, scope, port = 8765)
    }

    DisposableEffect(Unit) {
        webServer.start(defaultServerUrl = selectedAddress)
        onDispose { webServer.stop() }
    }

    LaunchedEffect(Unit) {
        webServer.sessionFlow.collect { session ->
            onAuthenticated(session)
        }
    }

    fun scanLan() {
        scope.launch {
            scanning = true
            statusText = "正在扫描局域网 Emby 服务器…"
            val servers = EmbyUdpDiscovery.discover(timeoutMs = 2500)
            discovered = servers
            if (servers.isNotEmpty() && selectedAddress.isBlank()) {
                selectedAddress = servers.first().address
            }
            statusText = if (servers.isEmpty()) {
                "未自动发现服务器，请使用右侧手机/电脑扫码快连"
            } else {
                "已发现 ${servers.size} 台局域网 Emby 服务器，请在右侧扫码填入账号登录"
            }
            scanning = false
        }
    }

    LaunchedEffect(Unit) {
        scanLan()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF070A10), Color(0xFF0D1524), Color(0xFF091B2C))
                )
            )
            .padding(horizontal = 56.dp, vertical = 42.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Branding + LAN Discovered Emby Servers
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(LuminaColors.Accent)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "LUMINA TV",
                        color = LuminaColors.Accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "连接你的 Emby 媒体库",
                    color = LuminaColors.TextPrimary,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = statusText,
                    color = LuminaColors.TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(26.dp))

                if (discovered.isNotEmpty()) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(discovered) { srv ->
                            var focused by remember { mutableStateOf(false) }
                            val isSelected = selectedAddress == srv.address
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(focused, RoundedCornerShape(12.dp), scale = 1.02f)
                                    .background(
                                        if (isSelected) Color(0xFF17273D) else LuminaColors.Surface
                                    )
                                    .onFocusChanged { focused = it.isFocused }
                                    .clickable {
                                        selectedAddress = srv.address
                                        webServer.stop()
                                        webServer.start(srv.address)
                                        statusText = "已选中 ${srv.name.ifBlank { srv.address }}，请在右侧网页填入账号密码"
                                    }
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = srv.name.ifBlank { "Emby Server" },
                                    color = LuminaColors.TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = srv.address,
                                    color = LuminaColors.Accent,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LuminaButton(
                        text = if (scanning) "正在扫描…" else "重新扫描局域网",
                        primary = true,
                        onClick = { if (!scanning) scanLan() }
                    )
                    if (onBack != null) {
                        LuminaButton(
                            text = "返回",
                            onClick = onBack
                        )
                    }
                }
            }

            // Right: Zero-typing QR & LAN Web Setup Card
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC131926))
                    .padding(30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "手机 / 电脑扫码免打字快连",
                    color = LuminaColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "同一局域网打开下方地址，提交后自动登录",
                    color = LuminaColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(20.dp))

                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(10.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = webUrl,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0E14))
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = webUrl,
                        color = LuminaColors.Accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
