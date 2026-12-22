package com.lumina.tv.ui.screens.settings

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.Coil
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.store.PlayerPreferences
import com.lumina.tv.data.store.ServerStore
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.theme.LuminaColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: ServerSession,
    prefs: PlayerPreferences,
    store: ServerStore,
    onLoggedOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheHint by remember { mutableStateOf("") }
    val freeMb = remember(cacheHint) {
        runCatching {
            val s = StatFs(context.filesDir.absolutePath)
            s.availableBytes / (1024L * 1024L)
        }.getOrDefault(0L)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuminaColors.Bg)
            .padding(horizontal = 52.dp, vertical = 32.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "设置",
                color = LuminaColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            LuminaButton("返回首页", onClick = onBack)
        }
        Spacer(Modifier.height(22.dp))

        SettingsGroup("Emby 服务器") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(session.serverName, color = LuminaColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${session.serverUrl} · 用户 ${session.username}", color = LuminaColors.TextSecondary, fontSize = 13.sp)
                }
                LuminaButton("切换服务器 / 退出", onClick = {
                    scope.launch {
                        store.clearSession()
                        onLoggedOut()
                    }
                })
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsGroup("播放与解码") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("默认播放内核", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (prefs.playerEngine == "exo") "Media3 零拷贝硬解（流畅不卡 + 内置 MKV zlib 字幕解压）"
                        else "libmpv（支持复杂特效 ASS 字幕）",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuminaButton(
                        text = "Media3 硬解",
                        primary = prefs.playerEngine == "exo",
                        onClick = { scope.launch { store.updatePlayerEngine("exo") } }
                    )
                    LuminaButton(
                        text = "MPV 内核",
                        primary = prefs.playerEngine == "mpv",
                        onClick = { scope.launch { store.updatePlayerEngine("mpv") } }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("MPV 默认硬件解码", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("仅作用于 MPV 内核；Media3 固定使用零拷贝硬解", color = LuminaColors.TextSecondary, fontSize = 12.sp)
                }
                LuminaButton(
                    text = if (prefs.useHwDec) "已开启（推荐）" else "软件解码",
                    primary = prefs.useHwDec,
                    onClick = { scope.launch { store.updateUseHwDec(!prefs.useHwDec) } }
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("局域网缓冲上限（${prefs.cacheSizeMb} MiB）", color = LuminaColors.TextPrimary, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(32, 48, 64).forEach { mb ->
                        LuminaButton(
                            text = "${mb}M",
                            primary = prefs.cacheSizeMb == mb,
                            onClick = { scope.launch { store.updateCacheSizeMb(mb) } }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsGroup("存储与缓存") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("当前可用空间：${freeMb} MB", color = LuminaColors.TextPrimary, fontSize = 15.sp)
                    Text(
                        cacheHint.ifBlank { "海报缓存硬上限 32 MB，防止撑爆电视存储" },
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                LuminaButton("清理图片缓存", onClick = {
                    @Suppress("OPT_IN_USAGE")
                    Coil.imageLoader(context).diskCache?.clear()
                    Coil.imageLoader(context).memoryCache?.clear()
                    cacheHint = "已清理图片缓存"
                })
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LuminaColors.Surface)
            .padding(22.dp)
    ) {
        Text(title, color = LuminaColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        content()
    }
}
