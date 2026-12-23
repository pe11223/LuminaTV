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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LibraryGridViewModel : ViewModel() {
    var items by mutableStateOf<List<EmbyItem>>(emptyList())
    var total by mutableIntStateOf(0)
    var loading by mutableStateOf(true)
    var sortMode by mutableStateOf("DateCreated") // DateCreated, SortName, ProductionYear
    var loadedKey: String? = null
    var lastClickedItemId by mutableStateOf<String?>(null)
    var pendingFocusRestore by mutableStateOf(false)
    var savedScrollIndex by mutableIntStateOf(0)
    var savedScrollOffset by mutableIntStateOf(0)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LibraryGridScreen(
    libraryId: String,
    libraryName: String,
    session: ServerSession,
    embyApi: EmbyApiClient,
    onOpenDetail: (EmbyItem) -> Unit,
    onBack: () -> Unit,
    vm: LibraryGridViewModel = viewModel()
) {
    val scope = rememberCoroutineScope()
    val restoreFocus = remember { FocusRequester() }
    var restoredFocused by remember(vm.lastClickedItemId, vm.pendingFocusRestore) { mutableStateOf(false) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = vm.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = vm.savedScrollOffset
    )

    fun load(reset: Boolean = true) {
        val targetKey = "$libraryId:${vm.sortMode}"
        scope.launch {
            vm.loading = true
            val start = if (reset) 0 else vm.items.size
            val order = if (vm.sortMode == "SortName") "Ascending" else "Descending"
            runCatching {
                embyApi.getLibraryItems(
                    session = session,
                    parentId = libraryId,
                    startIndex = start,
                    limit = 50,
                    sortBy = "${vm.sortMode},SortName",
                    sortOrder = order
                )
            }.onSuccess { resp ->
                vm.total = resp.totalRecordCount
                vm.items = if (reset) resp.items else vm.items + resp.items
                vm.loadedKey = targetKey
            }
            vm.loading = false
        }
    }

    fun selectSort(mode: String) {
        if (vm.sortMode == mode) return
        vm.sortMode = mode
        vm.lastClickedItemId = null
        vm.pendingFocusRestore = false
        vm.savedScrollIndex = 0
        vm.savedScrollOffset = 0
        scope.launch { gridState.scrollToItem(0) }
    }

    LaunchedEffect(libraryId, vm.sortMode) {
        val key = "$libraryId:${vm.sortMode}"
        if (vm.loadedKey != key) {
            load(reset = true)
        }
    }

    LaunchedEffect(vm.pendingFocusRestore, vm.items.size) {
        if (!vm.pendingFocusRestore) return@LaunchedEffect
        val targetId = vm.lastClickedItemId ?: run {
            vm.pendingFocusRestore = false
            return@LaunchedEffect
        }
        val idx = vm.items.indexOfFirst { it.id == targetId }
        if (idx < 0) return@LaunchedEffect

        delay(50)
        if (gridState.layoutInfo.visibleItemsInfo.none { it.key == targetId }) {
            gridState.scrollToItem(idx)
            delay(40)
        }
        repeat(12) {
            if (restoredFocused) {
                vm.pendingFocusRestore = false
                return@LaunchedEffect
            }
            runCatching { restoreFocus.requestFocus() }
            delay(40)
        }
        vm.pendingFocusRestore = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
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
                        text = "共 ${vm.total} 项",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LuminaButton("最近添加", primary = vm.sortMode == "DateCreated", onClick = { selectSort("DateCreated") })
                LuminaButton("名称", primary = vm.sortMode == "SortName", onClick = { selectSort("SortName") })
                LuminaButton("年份", primary = vm.sortMode == "ProductionYear", onClick = { selectSort("ProductionYear") })
            }
        }

        Spacer(Modifier.height(18.dp))

        if (vm.loading && vm.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在加载媒体库…", color = LuminaColors.TextSecondary)
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 148.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.items, key = { it.id }) { item ->
                    PosterCard(
                        item = item,
                        serverUrl = session.serverUrl,
                        serverType = session.serverType,
                        focusRequester = if (item.id == vm.lastClickedItemId) restoreFocus else null,
                        onFocused = {
                            if (item.id == vm.lastClickedItemId) restoredFocused = true
                        },
                        onClick = {
                            vm.lastClickedItemId = item.id
                            vm.pendingFocusRestore = true
                            vm.savedScrollIndex = gridState.firstVisibleItemIndex
                            vm.savedScrollOffset = gridState.firstVisibleItemScrollOffset
                            onOpenDetail(item)
                        }
                    )
                }
                if (vm.items.size < vm.total) {
                    item {
                        LuminaButton(
                            text = if (vm.loading) "加载中…" else "加载更多",
                            onClick = { if (!vm.loading) load(reset = false) }
                        )
                    }
                }
            }
        }
    }
}
