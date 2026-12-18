package com.manting.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.online.OnlineSource
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.EmptyHint
import com.manting.player.ui.components.PillChip
import com.manting.player.ui.components.TrackRow

@Composable
fun SearchScreen(vm: MainViewModel, onOpenSources: () -> Unit) {
    val sources by vm.sources.collectAsState()
    val enabledSources = sources.filter { it.enabled }
    val onlineSourceId by vm.onlineSourceId.collectAsState()
    val searchState by vm.onlineSearch.collectAsState()
    val styleRequest by vm.styleRequest.collectAsState()
    val preparing by vm.preparingOnline.collectAsState()
    val library by vm.library.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState()
    val nowPlaying by vm.nowPlaying.collectAsState()

    var mode by rememberSaveable { mutableIntStateOf(if (vm.sources.value.any { it.enabled }) 0 else 1) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    // 首页「风格频道」点击后：自动填入关键词并切到在线音源模式（搜索结果由 ViewModel 负责拉取）
    LaunchedEffect(styleRequest) {
        if (styleRequest.keyword.isNotBlank()) {
            query = styleRequest.keyword
            mode = 0
            focusManager.clearFocus()
        }
    }

    val keyword = query.trim()
    val localResults = remember(keyword, library) {
        if (keyword.isEmpty()) library
        else library.filter {
            it.title.contains(keyword, ignoreCase = true) ||
                it.artist.contains(keyword, ignoreCase = true) ||
                it.album.contains(keyword, ignoreCase = true)
        }
    }

    fun triggerSearch() {
        focusManager.clearFocus()
        if (mode == 0 && keyword.isNotEmpty()) vm.searchOnline(keyword)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp)
    ) {
        item {
            Text("搜索", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("本地曲库秒搜；在线音乐来自你导入的音源", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // 搜索框
        item {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        if (mode == 0) { if (keyword.isNotEmpty()) vm.searchOnline(keyword) }
                    }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text("搜索歌曲、歌手、专辑…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                            }
                            inner()
                        }
                    }
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 模式切换 + 搜索按钮
        item {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillChip("在线音源", mode == 0, { mode = 0 })
                Spacer(Modifier.width(8.dp))
                PillChip("本地音乐", mode == 1, { mode = 1 })
                Spacer(Modifier.weight(1f))
                if (mode == 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (keyword.isEmpty()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primary)
                            .clickable(enabled = keyword.isNotEmpty()) { triggerSearch() }
                            .padding(horizontal = 18.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "搜索",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (keyword.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }

        if (mode == 0) {
            // ---------- 在线 ----------
            if (enabledSources.isEmpty()) {
                item {
                    Spacer(Modifier.height(18.dp))
                    EmptyHint(
                        icon = Icons.Rounded.CloudQueue,
                        title = "还没有可用的在线音源",
                        message = "到「音源」页粘贴或导入 JSON 音源模板，也可以导入 M3U 播放列表链接，或恢复内置的 Audius / iTunes 示例。",
                        actionText = "去导入音源",
                        onAction = onOpenSources
                    )
                }
            } else {
                item {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        enabledSources.forEach { src ->
                            PillChip(
                                text = src.name,
                                selected = onlineSourceId == src.id,
                                onClick = { vm.selectOnlineSource(src.id) }
                            )
                        }
                    }
                }

                if (preparing) {
                    item {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(Modifier.width(10.dp))
                            Text("正在解析在线音源，马上开始播放…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }

                when {
                    searchState.loading -> item {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("正在搜索「${searchState.keyword}」…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                    searchState.error != null -> item {
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("搜索失败", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(searchState.error ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            PillChip("重试", true, { vm.searchOnline(searchState.keyword.ifBlank { keyword }) })
                        }
                    }
                    searchState.results.isNotEmpty() -> {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "找到 ${searchState.results.size} 首 · ${searchState.keyword}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                PillChip(
                                    "播放全部",
                                    true,
                                    { vm.playOnlineResults(searchState.results, 0, searchState.sourceId.ifBlank { onlineSourceId }) }
                                )
                            }
                        }
                        itemsIndexed(searchState.results, key = { i, t -> "${t.id}#$i" }) { index, track ->
                            TrackRow(
                                track = track,
                                active = nowPlaying?.id == track.id,
                                favorite = favoriteIds.contains(track.id),
                                onClick = {
                                    vm.playOnlineResults(
                                        searchState.results, index,
                                        searchState.sourceId.ifBlank { onlineSourceId.ifBlank { track.sourceId } }
                                    )
                                },
                                onAddNext = { vm.addNext(track) },
                                onAddQueue = { vm.addToQueue(track) },
                                onToggleFavorite = { vm.toggleFavorite(track) }
                            )
                        }
                    }
                    searchState.keyword.isNotBlank() -> item {
                        Spacer(Modifier.height(18.dp))
                        EmptyHint(
                            icon = Icons.Rounded.Search,
                            title = "没有找到「${searchState.keyword}」",
                            message = "换个关键词试试，或切换其他在线音源。",
                            actionText = null,
                            onAction = null
                        )
                    }
                    else -> item {
                        Spacer(Modifier.height(18.dp))
                        EmptyHint(
                            icon = Icons.Rounded.Search,
                            title = "搜点什么吧",
                            message = "当前音源：${enabledSources.firstOrNull { it.id == onlineSourceId }?.name ?: enabledSources.first().name}。输入歌名或歌手后点击「搜索」。",
                            actionText = null,
                            onAction = null
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "提示：内置的 Audius、iTunes、ccMixter 与网络电台均为公开合法接口，仅用于演示在线音源能力；如需接入自己的接口，请在「音源」页导入 JSON 模板。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }
        } else {
            // ---------- 本地 ----------
            item {
                Spacer(Modifier.height(14.dp))
                Text(
                    if (keyword.isEmpty()) "全部歌曲 ${library.size} 首" else "找到 ${localResults.size} 首",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
            }
            if (localResults.isEmpty()) {
                item {
                    EmptyHint(
                        icon = Icons.Rounded.Search,
                        title = if (library.isEmpty()) "本地音乐库是空的" else "没有匹配的本地歌曲",
                        message = if (library.isEmpty()) "请先在「音乐库」授权读取本地音频。" else "换个关键词试试。",
                        actionText = null,
                        onAction = null
                    )
                }
            } else {
                itemsIndexed(localResults, key = { i, t -> "${t.id}#$i" }) { index, track ->
                    TrackRow(
                        track = track,
                        active = nowPlaying?.id == track.id,
                        favorite = favoriteIds.contains(track.id),
                        onClick = { vm.playFromList(localResults, index) },
                        onAddNext = { vm.addNext(track) },
                        onAddQueue = { vm.addToQueue(track) },
                        onToggleFavorite = { vm.toggleFavorite(track) }
                    )
                }
            }
        }
    }
}