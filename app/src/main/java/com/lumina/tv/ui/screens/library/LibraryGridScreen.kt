package com.lumina.tv.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.theme.LuminaColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LibraryGridScreen(
    libraryId: String,
    libraryName: String,
    session: ServerSession,
    embyApi: EmbyApiClient,
    onOpenDetail: (EmbyItem) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var sortMode by remember { mutableStateOf("DateCreated") } // DateCreated, SortName, ProductionYear

    fun load(reset: Boolean = true) {
        scope.launch {
            loading = true
            val start = if (reset) 0 else items.size
            val order = if (sortMode == "SortName") "Ascending" else "Descending"
            runCatching {
                embyApi.getLibraryItems(
                    session = session,
                    parentId = libraryId,
                    startIndex = start,
                    limit = 50,
                    sortBy = "$sortMode,SortName",
                    sortOrder = order
                )
            }.onSuccess { resp ->
                total = resp.totalRecordCount
                items = if (reset) resp.items else items + resp.items
            }
            loading = false
        }
    }

    LaunchedEffect(libraryId, sortMode) {
        load(reset = true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuminaColors.Bg)
            .padding(horizontal = 44.dp, vertical = 22.dp)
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
                        text = libraryName,
                        color = LuminaColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "共 $total 项",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LuminaButton("最近添加", primary = sortMode == "DateCreated", onClick = { sortMode = "DateCreated" })
                LuminaButton("名称", primary = sortMode == "SortName", onClick = { sortMode = "SortName" })
                LuminaButton("年份", primary = sortMode == "ProductionYear", onClick = { sortMode = "ProductionYear" })
            }
        }

        Spacer(Modifier.height(18.dp))

        if (loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在加载媒体库…", color = LuminaColors.TextSecondary)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { item ->
                    PosterCard(
                        item = item,
                        serverUrl = session.serverUrl,
                        onClick = { onOpenDetail(item) }
                    )
                }
                if (items.size < total) {
                    item {
                        LuminaButton(
                            text = if (loading) "加载中…" else "加载更多",
                            onClick = { if (!loading) load(reset = false) }
                        )
                    }
                }
            }
        }
    }
}
