package com.lumina.tv.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.launch

private val LibraryTileScrim = Brush.verticalGradient(
    0f to Color(0x2A080B12),
    0.5f to Color(0x66080B12),
    1f to Color(0xD806090F)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LibrariesScreen(
    session: ServerSession,
    embyApi: EmbyApiClient,
    onOpenLibrary: (EmbyItem) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var libraries by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadLibraries() {
        scope.launch {
            loading = true
            errorMsg = null
            runCatching { embyApi.getViews(session) }
                .onSuccess { list ->
                    libraries = list
                    loading = false
                }
                .onFailure { err ->
                    errorMsg = err.message ?: "无法加载媒体库"
                    loading = false
                }
        }
    }

    LaunchedEffect(session.serverUrl, session.userId) {
        loadLibraries()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
            .padding(horizontal = 44.dp, vertical = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LuminaButton("返回", onClick = onBack)
                Column {
                    Text(
                        text = "媒体库",
                        color = LuminaColors.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (libraries.isNotEmpty()) "共 ${libraries.size} 个媒体库" else "按库浏览全部影片与番剧",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            LuminaButton("刷新", compact = true, onClick = { loadLibraries() })
        }

        Spacer(Modifier.height(22.dp))

        when {
            errorMsg != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg.orEmpty(), color = LuminaColors.Danger, fontSize = 15.sp)
                        Spacer(Modifier.height(12.dp))
                        LuminaButton("重试", primary = true, onClick = { loadLibraries() })
                    }
                }
            }
            loading && libraries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在加载媒体库…", color = LuminaColors.TextSecondary, fontSize = 15.sp)
                }
            }
            libraries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无可用媒体库", color = LuminaColors.TextMuted, fontSize = 15.sp)
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(libraries, key = { it.id }) { lib ->
                        LibraryWideCard(
                            item = lib,
                            serverUrl = session.serverUrl,
                            serverType = session.serverType,
                            onClick = { onOpenLibrary(lib) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LibraryWideCard(
    item: EmbyItem,
    serverUrl: String,
    serverType: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val imgUrl = remember(item.id, serverUrl, serverType) {
        EmbyApiClient.buildImageUrl(serverUrl, item.id, item.imageTags["Primary"], "Primary", 640, serverType)
    }
    val typeLabel = when (item.collectionType?.lowercase()) {
        "movies" -> "电影库"
        "tvshows" -> "剧集 / 番剧库"
        "boxsets" -> "合集"
        else -> "媒体库"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .tvFocusHighlight(focused, RoundedCornerShape(16.dp), scale = 1.035f, borderWidth = 2.dp)
            .background(LuminaColors.Surface)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = imgUrl,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryTileScrim)
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            Text(
                text = typeLabel,
                color = LuminaColors.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.name,
                color = LuminaColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
