package com.lumina.tv.ui.screens.settings

import android.os.Build
import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.Coil
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.store.PlayerPreferences
import com.lumina.tv.data.store.ServerStore
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import com.lumina.tv.ui.theme.supportsRealtimeGlassBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

fun computeDirectorySizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    if (dir.isFile) return dir.length()
    var total = 0L
    dir.walkTopDown().forEach { f ->
        if (f.isFile) total += f.length()
    }
    return total
}

fun formatStorageBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        safe >= 1024L -> "${safe / 1024L} KB"
        else -> "0 KB"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    session: ServerSession,
    savedSessions: List<ServerSession>,
    prefs: PlayerPreferences,
    store: ServerStore,
    embyApi: EmbyApiClient,
    onAddServer: () -> Unit,
    onServerSwitched: () -> Unit,
    onLoggedOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheHint by remember { mutableStateOf("") }
    var cacheRefreshTick by remember { mutableIntStateOf(0) }
    var imageCacheBytes by remember { mutableLongStateOf(0L) }
    var totalCacheBytes by remember { mutableLongStateOf(0L) }
    var freeMb by remember { mutableLongStateOf(0L) }

    LaunchedEffect(cacheRefreshTick) {
        val (imgBytes, allBytes, availMb) = withContext(Dispatchers.IO) {
            val imgDir = File(context.cacheDir, "image_cache")
            val img = computeDirectorySizeBytes(imgDir)
            val all = computeDirectorySizeBytes(context.cacheDir)
            val avail = runCatching {
                StatFs(context.filesDir.absolutePath).availableBytes / (1024L * 1024L)
            }.getOrDefault(0L)
            Triple(img, all, avail)
        }
        imageCacheBytes = imgBytes
        totalCacheBytes = allBytes
        freeMb = availMb
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 52.dp, vertical = 28.dp)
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

        SettingsGroup("媒体服务器（Emby / Jellyfin · 已保存 ${savedSessions.size.coerceAtLeast(1)} 个）") {
            val listToShow = if (savedSessions.isNotEmpty()) savedSessions else listOf(session)
            listToShow.forEachIndexed { idx, srv ->
                val isActive = srv.sessionKey == session.sessionKey
                val typeLabel = if (srv.serverType.equals("jellyfin", ignoreCase = true)) "Jellyfin" else "Emby"
                if (idx > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = srv.serverName,
                                color = LuminaColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = typeLabel,
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (isActive) {
                                Text(
                                    text = "当前",
                                    color = LuminaColors.Accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "${srv.serverUrl} · 用户 ${srv.username}",
                            color = LuminaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isActive) {
                            LuminaButton(
                                text = "切换",
                                primary = true,
                                compact = true,
                                onClick = {
                                    scope.launch {
                                        embyApi.clearSearchCatalogCache()
                                        store.switchSession(srv.sessionKey)
                                        onServerSwitched()
                                    }
                                }
                            )
                        }
                        LuminaButton(
                            text = if (isActive && listToShow.size == 1) "退出登录" else "删除",
                            compact = true,
                            onClick = {
                                scope.launch {
                                    embyApi.clearSearchCatalogCache()
                                    val removingLast = listToShow.size <= 1
                                    store.removeSession(srv.sessionKey)
                                    if (removingLast) {
                                        onLoggedOut()
                                    } else if (isActive) {
                                        onServerSwitched()
                                    }
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LuminaButton(
                    text = "添加服务器 / 账号",
                    primary = true,
                    compact = true,
                    onClick = onAddServer
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsGroup("公网服与兼容性") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("本地全量片单索引（拼音 / 模糊搜索）", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (prefs.localCatalogSearchEnabled) "已开启：适合自建局域网/轻量公网服，零网盘请求"
                        else "仅服务端搜索：适合限流严格的公网/公益服，避免拉取全量片单",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuminaButton(
                        text = "已开启",
                        primary = prefs.localCatalogSearchEnabled,
                        compact = true,
                        onClick = { scope.launch { store.updateLocalCatalogSearchEnabled(true) } }
                    )
                    LuminaButton(
                        text = "仅服务端",
                        primary = !prefs.localCatalogSearchEnabled,
                        compact = true,
                        onClick = {
                            scope.launch {
                                embyApi.clearSearchCatalogCache()
                                store.updateLocalCatalogSearchEnabled(false)
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Text("客户端标识（User-Agent）", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "当前：${EmbyApiClient.profileFor(prefs.clientIdentity).clientName}（部分公网服会校验客户端标识，支持 8 种常用预设）",
                    color = LuminaColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EmbyApiClient.CLIENT_IDENTITY_PROFILES.forEach { profile ->
                        LuminaButton(
                            text = profile.displayName,
                            primary = prefs.clientIdentity == profile.id,
                            compact = true,
                            onClick = { scope.launch { store.updateClientIdentity(profile.id) } }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsGroup("播放与解码") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("特效字幕渲染（libass）", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (prefs.assRenderMode != "canvas") "OpenGL 独立线程渲染，动画特效字幕更流畅不卡界面"
                        else "Canvas 兼容模式（仅当 OpenGL 渲染异常时切换）",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuminaButton(
                        text = "OpenGL 独立线程（推荐）",
                        primary = prefs.assRenderMode != "canvas",
                        compact = true,
                        onClick = { scope.launch { store.updateAssRenderMode("opengl") } }
                    )
                    LuminaButton(
                        text = "Canvas 兼容模式",
                        primary = prefs.assRenderMode == "canvas",
                        compact = true,
                        onClick = { scope.launch { store.updateAssRenderMode("canvas") } }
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
                    val capMb = com.lumina.tv.data.store.bufferTargetBytesForDuration(prefs.bufferDurationSec) / (1024 * 1024)
                    Text("预缓冲时长（${prefs.bufferDurationSec} 秒）", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("纯内存环形缓冲，不占电视存储 · 内存上限 ${capMb} MiB（含 20s 回退缓冲，减少网盘请求）", color = LuminaColors.TextSecondary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 120, 180, 300).forEach { sec ->
                        LuminaButton(
                            text = "${sec}秒",
                            primary = prefs.bufferDurationSec == sec,
                            onClick = { scope.launch { store.updateBufferDurationSec(sec) } }
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "跳过片头片尾（默认 ${prefs.defaultIntroSec}s / ${prefs.defaultOutroSec}s）",
                        color = LuminaColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "优先读取 Emby 章节/片头标记；无标记时按设定时长自动跳过（播放页可按剧集单独微调）",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuminaButton(
                        text = if (prefs.skipIntroOutroEnabled) "自动跳过：开" else "自动跳过：关",
                        primary = prefs.skipIntroOutroEnabled,
                        compact = true,
                        onClick = { scope.launch { store.updateSkipIntroOutroEnabled(!prefs.skipIntroOutroEnabled) } }
                    )
                    listOf(90 to "90秒", 105 to "105秒", 120 to "120秒", 0 to "仅标记").forEach { (sec, label) ->
                        LuminaButton(
                            text = label,
                            primary = prefs.defaultIntroSec == sec && prefs.defaultOutroSec == sec,
                            compact = true,
                            onClick = { scope.launch { store.updateDefaultSkipDurations(sec, sec) } }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        SettingsGroup("外观与质感") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("液态玻璃动态模糊", color = LuminaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (supportsRealtimeGlassBlur()) {
                            if (prefs.liquidGlassBlurEnabled) "已开启：弹窗与详情背景自动使用硬件级 RenderEffect 模糊"
                            else "轻量高光玻璃：关闭背景动态模糊，保留高光折射描边与通透渐变"
                        } else {
                            "当前为 Android ${Build.VERSION.RELEASE}，已自动启用零开销高光液态玻璃（流畅不掉帧）"
                        },
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                if (supportsRealtimeGlassBlur()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LuminaButton(
                            text = "硬件动态模糊",
                            primary = prefs.liquidGlassBlurEnabled,
                            compact = true,
                            onClick = { scope.launch { store.updateLiquidGlassBlurEnabled(true) } }
                        )
                        LuminaButton(
                            text = "轻量高光玻璃",
                            primary = !prefs.liquidGlassBlurEnabled,
                            compact = true,
                            onClick = { scope.launch { store.updateLiquidGlassBlurEnabled(false) } }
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
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        "当前缓存占用：${formatStorageBytes(totalCacheBytes)}（海报缓存 ${formatStorageBytes(imageCacheBytes)} / 上限 32 MB）",
                        color = LuminaColors.TextPrimary,
                        fontSize = 15.sp
                    )
                    Text(
                        "电视可用空间：${freeMb} MB" + if (cacheHint.isNotBlank()) " · $cacheHint" else "",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                LuminaButton("清理图片缓存", onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            @Suppress("OPT_IN_USAGE")
                            Coil.imageLoader(context).diskCache?.clear()
                            Coil.imageLoader(context).memoryCache?.clear()
                            val imgDir = File(context.cacheDir, "image_cache")
                            if (imgDir.exists()) {
                                imgDir.deleteRecursively()
                            }
                        }
                        cacheHint = "已清理图片缓存"
                        cacheRefreshTick++
                    }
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
            .liquidGlass(shape = RoundedCornerShape(20.dp), tone = GlassTone.PANEL)
            .padding(22.dp)
    ) {
        Text(title, color = LuminaColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        content()
    }
}
