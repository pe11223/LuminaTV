package com.lumina.tv.ui.screens.setup

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.lumina.tv.ui.components.TvKeyboardMode
import com.lumina.tv.ui.components.TvOnScreenKeyboard
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SetupField { SERVER, USERNAME, PASSWORD }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SetupScreen(
    embyApi: MediaServerClient,
    deviceIdProvider: suspend () -> String,
    onAuthenticated: suspend (ServerSession) -> Unit,
    onBack: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val kbFocus = remember { FocusRequester() }
    val serverFieldFocus = remember { FocusRequester() }
    val userFieldFocus = remember { FocusRequester() }
    val pwdFieldFocus = remember { FocusRequester() }

    var discovered by remember { mutableStateOf<List<DiscoveredServer>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("正在扫描局域网 Emby / Jellyfin 服务器…") }

    var selectedServerType by remember { mutableStateOf("auto") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var activeField by remember { mutableStateOf<SetupField?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    val tvIp = remember { LanWebSetupServer.getLocalIpv4Address() ?: "127.0.0.1" }
    val webUrl = "http://$tvIp:8765"
    val qrBitmap = remember(webUrl) { QrCodeUtil.generate(webUrl, 340) }

    val webServer = remember {
        LanWebSetupServer(embyApi, deviceIdProvider, scope, port = 8765)
    }

    DisposableEffect(Unit) {
        webServer.start(defaultServerUrl = serverUrl)
        onDispose { webServer.stop() }
    }

    LaunchedEffect(Unit) {
        webServer.sessionFlow.collect { session ->
            onAuthenticated(session)
        }
    }

    BackHandler(enabled = activeField != null) {
        val target = when (activeField) {
            SetupField.SERVER -> serverFieldFocus
            SetupField.USERNAME -> userFieldFocus
            SetupField.PASSWORD -> pwdFieldFocus
            null -> null
        }
        activeField = null
        scope.launch {
            delay(40)
            target?.let { runCatching { it.requestFocus() } }
        }
    }

    LaunchedEffect(activeField) {
        if (activeField != null) {
            delay(60)
            runCatching { kbFocus.requestFocus() }
        }
    }

    fun scanLan() {
        scope.launch {
            scanning = true
            statusText = "正在扫描局域网 Emby / Jellyfin 服务器…"
            val servers = EmbyUdpDiscovery.discover(timeoutMs = 2500, context = context)
            discovered = servers
            if (servers.isNotEmpty() && serverUrl.isBlank()) {
                serverUrl = servers.first().address
                selectedServerType = servers.first().serverType
            }
            statusText = if (servers.isEmpty()) {
                "未自动发现服务器（局域网请放行 UDP 7359），可手动输入或右侧扫码快连"
            } else {
                "已发现 ${servers.size} 台局域网服务器，点击可直接填入地址"
            }
            scanning = false
        }
    }

    fun submitLogin() {
        val trimmedUrl = serverUrl.trim()
        val trimmedUser = username.trim()
        if (trimmedUrl.isEmpty() || trimmedUser.isEmpty()) {
            loginError = "请填写服务器地址和用户名"
            return
        }
        if (submitting) return
        scope.launch {
            submitting = true
            loginError = null
            val deviceId = deviceIdProvider()
            val result = embyApi.authenticateByName(
                rawServerUrl = trimmedUrl,
                username = trimmedUser,
                password = password,
                deviceId = deviceId,
                preferredServerType = selectedServerType
            )
            result.fold(
                onSuccess = { session ->
                    activeField = null
                    onAuthenticated(session)
                },
                onFailure = { err ->
                    loginError = err.message ?: "登录失败，请检查地址与账号"
                }
            )
            submitting = false
        }
    }

    fun dismissKeyboard() {
        val target = when (activeField) {
            SetupField.SERVER -> serverFieldFocus
            SetupField.USERNAME -> userFieldFocus
            SetupField.PASSWORD -> pwdFieldFocus
            null -> null
        }
        activeField = null
        scope.launch {
            delay(40)
            target?.let { runCatching { it.requestFocus() } }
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
            .padding(horizontal = 40.dp, vertical = 26.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: LAN Discovery + Direct Manual Login Form
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(LuminaColors.Accent)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "LUMINA TV",
                        color = LuminaColors.Accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "连接你的媒体库",
                    color = LuminaColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = statusText,
                    color = LuminaColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Server type selector (Auto / Emby / Jellyfin)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "自动识别", "emby" to "Emby", "jellyfin" to "Jellyfin").forEach { (type, label) ->
                        LuminaButton(
                            text = label,
                            primary = selectedServerType == type,
                            compact = true,
                            onClick = { selectedServerType = type }
                        )
                    }
                }

                // LAN-discovered servers row
                if (discovered.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(discovered, key = { "${it.serverType}|${it.address}" }) { srv ->
                            val typeTag = if (srv.serverType.equals("jellyfin", true)) "Jellyfin" else "Emby"
                            DiscoveredChip(
                                name = "${srv.name.ifBlank { typeTag }} · $typeTag",
                                address = srv.address,
                                selected = serverUrl == srv.address,
                                onClick = {
                                    serverUrl = srv.address
                                    selectedServerType = srv.serverType
                                    loginError = null
                                    webServer.stop()
                                    webServer.start(srv.address)
                                    statusText = "已填入 ${srv.name.ifBlank { srv.address }} ($typeTag)"
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                SetupInputFieldCard(
                    label = "服务器地址",
                    value = serverUrl,
                    placeholder = "http://192.168.1.97:8096 或 https://...",
                    active = activeField == SetupField.SERVER,
                    modifier = Modifier.focusRequester(serverFieldFocus),
                    onClick = { activeField = SetupField.SERVER }
                )
                Spacer(Modifier.height(10.dp))
                SetupInputFieldCard(
                    label = "用户名",
                    value = username,
                    placeholder = "点击使用小键盘输入",
                    active = activeField == SetupField.USERNAME,
                    modifier = Modifier.focusRequester(userFieldFocus),
                    onClick = { activeField = SetupField.USERNAME }
                )
                Spacer(Modifier.height(10.dp))
                SetupInputFieldCard(
                    label = "密码（无密码可留空）",
                    value = if (password.isEmpty()) "" else "•".repeat(password.length),
                    placeholder = "点击输入密码",
                    active = activeField == SetupField.PASSWORD,
                    modifier = Modifier.focusRequester(pwdFieldFocus),
                    onClick = { activeField = SetupField.PASSWORD }
                )

                if (!loginError.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = loginError.orEmpty(),
                        color = LuminaColors.Danger,
                        fontSize = 12.sp,
                        maxLines = 2
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LuminaButton(
                        text = if (submitting) "正在连接…" else "连接登录",
                        primary = true,
                        compact = true,
                        onClick = { submitLogin() }
                    )
                    LuminaButton(
                        text = if (scanning) "扫描中…" else "重新扫描",
                        compact = true,
                        onClick = { if (!scanning) scanLan() }
                    )
                    if (onBack != null) {
                        LuminaButton(
                            text = "返回",
                            compact = true,
                            onClick = onBack
                        )
                    }
                }
            }

            // Right: QR Code Card OR Embedded TV Remote Soft Keyboard
            Box(
                modifier = Modifier.weight(1.05f),
                contentAlignment = Alignment.Center
            ) {
                val field = activeField
                if (field == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xCC131926))
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "手机 / 电脑扫码免打字快连",
                            color = LuminaColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "同一局域网打开下方地址，提交后自动登录",
                            color = LuminaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(16.dp))

                        if (qrBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .size(196.dp)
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
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B0E14))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = webUrl,
                                color = LuminaColors.Accent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "点击左侧输入框可切换内置遥控器小键盘",
                            color = LuminaColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    val (label, value, masked, mode, actionLabel) = when (field) {
                        SetupField.SERVER -> KeyboardSpec("服务器地址", serverUrl, false, TvKeyboardMode.URL, "下一项")
                        SetupField.USERNAME -> KeyboardSpec("用户名", username, false, TvKeyboardMode.TEXT, "下一项")
                        SetupField.PASSWORD -> KeyboardSpec("密码", password, true, TvKeyboardMode.TEXT, "登录")
                    }
                    TvOnScreenKeyboard(
                        mode = mode,
                        title = label,
                        currentValue = value,
                        masked = masked,
                        actionLabel = actionLabel,
                        firstKeyFocus = kbFocus,
                        onInsert = { text ->
                            loginError = null
                            when (field) {
                                SetupField.SERVER -> serverUrl += text
                                SetupField.USERNAME -> username += text
                                SetupField.PASSWORD -> password += text
                            }
                        },
                        onBackspace = {
                            when (field) {
                                SetupField.SERVER -> if (serverUrl.isNotEmpty()) serverUrl = serverUrl.dropLast(1)
                                SetupField.USERNAME -> if (username.isNotEmpty()) username = username.dropLast(1)
                                SetupField.PASSWORD -> if (password.isNotEmpty()) password = password.dropLast(1)
                            }
                        },
                        onClear = {
                            when (field) {
                                SetupField.SERVER -> serverUrl = ""
                                SetupField.USERNAME -> username = ""
                                SetupField.PASSWORD -> password = ""
                            }
                        },
                        onAction = {
                            when (field) {
                                SetupField.SERVER -> activeField = SetupField.USERNAME
                                SetupField.USERNAME -> activeField = SetupField.PASSWORD
                                SetupField.PASSWORD -> submitLogin()
                            }
                        },
                        onDismiss = { dismissKeyboard() }
                    )
                }
            }
        }
    }
}

private data class KeyboardSpec(
    val title: String,
    val value: String,
    val masked: Boolean,
    val mode: TvKeyboardMode,
    val actionLabel: String
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SetupInputFieldCard(
    label: String,
    value: String,
    placeholder: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        focused -> LuminaColors.Accent
        active -> Color(0xFF0EA5E9)
        else -> Color(0x28FFFFFF)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusHighlight(
                focused = focused,
                shape = RoundedCornerShape(10.dp),
                scale = 1.02f,
                borderWidth = 2.dp,
                borderColor = borderColor
            )
            .background(if (active || focused) Color(0xFF172338) else LuminaColors.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (active || focused) LuminaColors.Accent else LuminaColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value.ifEmpty { placeholder },
            color = if (value.isEmpty()) LuminaColors.TextMuted else LuminaColors.TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoveredChip(
    name: String,
    address: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .tvFocusHighlight(focused, RoundedCornerShape(10.dp), scale = 1.03f, borderWidth = 2.dp)
            .background(if (selected) Color(0xFF172D46) else LuminaColors.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(name, color = LuminaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(address, color = LuminaColors.Accent, fontSize = 11.sp, maxLines = 1)
    }
}
