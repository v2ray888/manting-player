package com.manting.player.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.data.Track
import com.manting.player.ui.ChartSpec
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.Artwork
import com.manting.player.ui.components.EmptyHint
import com.manting.player.ui.components.PillChip
import com.manting.player.ui.components.TrackRow

@Composable
fun LibraryScreen(
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenStyle: (String) -> Unit
) {
    val library by vm.library.collectAsState()
    val loaded by vm.libraryLoaded.collectAsState()
    val hasPerm by vm.hasAudioPermission.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState()
    val recent by vm.recent.collectAsState()
    val recentTimes by vm.recentTimes.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val nowPlaying by vm.nowPlaying.collectAsState()
    var filter by rememberSaveable { mutableIntStateOf(0) }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        vm.onPermissionResult(res.values.any { it })
    }

    val shown: List<Track> = when (filter) {
        1 -> favorites
        2 -> recent
        else -> library
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "慢听 · MANTING",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.6.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "音乐库",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "设置", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
                }
            }
        }

        // 歌单排行榜
        item {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "歌单排行榜",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "固定音源实时检索",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vm.chartSpecs) { spec ->
                    ChartCard(spec) { vm.openChart(spec) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // 风格频道
        item {
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "风格频道",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "点一个，直接找歌",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "DJ、电音、摇滚、民谣、AI…按风格开播",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
        }
        items(HomeStyles.chunked(2)) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { style ->
                    StyleCard(style, { onOpenStyle(style.keyword) }, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        // 继续聆听
        if (recent.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                val t = recent.first()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceContainerHigh)
                            )
                        )
                        .clickable { vm.playFromList(recent, 0) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Artwork(t, Modifier.size(64.dp), 16.dp, 22.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("继续聆听", fontSize = 11.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            t.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            t.displayArtist,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                        )
                    }
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "播放", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }

        // 搜索入口
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("搜索本地歌曲，或在线音乐", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }

        // 我的收藏 / 最近播放 入口
        if (favorites.isNotEmpty() || recent.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EntryCard(
                        title = "我的收藏",
                        count = favorites.size,
                        icon = Icons.Rounded.Favorite,
                        accent = Color(0xFFFF6B81),
                        modifier = Modifier.weight(1f)
                    ) { filter = 1 }
                    EntryCard(
                        title = "最近播放",
                        count = recent.size,
                        icon = Icons.Rounded.History,
                        accent = Color(0xFF7FD1AE),
                        modifier = Modifier.weight(1f)
                    ) { filter = 2 }
                }
            }
        }

        // 我的歌单
        item {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "我的歌单",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Text("${playlists.size} 个", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    "＋ 新建",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { vm.createPlaylist("我的歌单 ${playlists.size + 1}") }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            if (playlists.isEmpty()) {
                Text(
                    "把喜欢的歌收进歌单：歌曲右侧「更多」→「加入歌单」",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    playlists.forEach { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { vm.openPlaylist(pl.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Artwork(pl.tracks.firstOrNull(), Modifier.size(44.dp), 12.dp, 18.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    pl.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "${pl.tracks.size} 首",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "播放",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { vm.playPlaylist(pl.id, false) }
                            )
                        }
                    }
                }
            }
        }

        // 过滤胶囊
        item {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillChip("全部 ${library.size}", filter == 0, { filter = 0 })
                PillChip("收藏 ${favorites.size}", filter == 1, { filter = 1 })
                PillChip("最近 ${recent.size}", filter == 2, { filter = 2 })
            }
        }

        // 收藏 / 最近的列表级操作
        if (filter != 0 && shown.isNotEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ListAction("播放全部", Icons.Rounded.PlayArrow) { vm.playAll(shown, false) }
                    ListAction("随机播放", Icons.Rounded.Shuffle) { vm.playAll(shown, true) }
                    if (filter == 2) {
                        ListAction("清空记录", Icons.Rounded.DeleteOutline) { vm.clearRecent() }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${shown.size} 首",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!hasPerm) {
            item {
                Spacer(Modifier.height(18.dp))
                EmptyHint(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "允许访问本地音乐",
                    message = "授权后会扫描手机里的音频文件。若未弹出授权窗口，请到系统设置 → 应用 → 慢听 → 权限中开启「音乐和音频」。也可以先到「搜索」页使用在线音源。",
                    actionText = "授权访问",
                    onAction = { launcher.launch(arrayOf(permission)) }
                )
            }
        } else if (loaded && shown.isEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                EmptyHint(
                    icon = Icons.Rounded.LibraryMusic,
                    title = if (filter == 1) "还没有收藏歌曲" else if (filter == 2) "还没有播放记录" else "没有找到本地音乐",
                    message = if (filter == 0) "把音频文件放到手机存储后，再到设置里重新扫描；或者去「搜索」页导入在线音源。" else "在歌曲右侧的「更多」菜单里即可收藏或设为下一首播放。",
                    actionText = if (filter == 0) "重新扫描" else null,
                    onAction = if (filter == 0) {
                        { vm.refreshLibrary() }
                    } else {
                        null
                    }
                )
            }
        } else {
            item { Spacer(Modifier.height(8.dp)) }
            itemsIndexed(shown, key = { _, t -> t.id }) { index, track ->
                TrackRow(
                    track = track,
                    active = nowPlaying?.id == track.id,
                    favorite = favoriteIds.contains(track.id),
                    onClick = { vm.playFromList(shown, index) },
                    onAddNext = { vm.addNext(track) },
                    onAddQueue = { vm.addToQueue(track) },
                    onToggleFavorite = { vm.toggleFavorite(track) },
                    onAddToPlaylist = { vm.askAddToPlaylist(track) },
                    trailing = if (filter == 2) relativeTime(recentTimes[track.id]) else null
                )
            }
        }
    }
}

private data class MusicStyle(
    val label: String,
    val keyword: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
)

private val HomeStyles = listOf(
    MusicStyle("DJ", "DJ", "夜店打碟 · 重低音", Icons.Rounded.Headphones, Color(0xFFFF7A45)),
    MusicStyle("电音", "电音", "EDM · 舞曲 · 合成器", Icons.Rounded.Bolt, Color(0xFFA78BFA)),
    MusicStyle("摇滚", "摇滚", "乐队 · 吉他 · 现场", Icons.Rounded.Whatshot, Color(0xFFFF5252)),
    MusicStyle("民谣", "民谣", "木吉他 · 故事与远方", Icons.Rounded.Landscape, Color(0xFF4ADE80)),
    MusicStyle("AI", "AI", "AI 创作 · 虚拟歌手", Icons.Rounded.AutoAwesome, Color(0xFF38BDF8)),
    MusicStyle("流行", "流行", "热歌 · 流行金曲", Icons.Rounded.Star, Color(0xFFF472B6)),
    MusicStyle("说唱", "说唱", "Rap · Hip-Hop", Icons.Rounded.Mic, Color(0xFFFBBF24)),
    MusicStyle("古风", "古风", "国风 · 戏腔 · 古筝", Icons.Rounded.Park, Color(0xFF2DD4BF))
)

@Composable
private fun StyleCard(style: MusicStyle, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        style.accent.copy(alpha = 0.32f),
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(style.accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(style.icon, contentDescription = null, tint = style.accent, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "播放${style.label}", tint = style.accent, modifier = Modifier.size(17.dp))
                }
            }
            Column {
                Text(
                    style.label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    style.subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ChartCard(spec: ChartSpec, onClick: () -> Unit) {
    val tint = Color(spec.tint)
    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(tint.copy(alpha = 0.26f), MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            )
            .clickable(onClick = onClick)
            .padding(13.dp)
    ) {
        Box(
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Leaderboard, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            spec.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            spec.subtitle,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}


/** 首页的两个入口卡片：我的收藏 / 最近播放 */
@Composable
private fun EntryCard(
    title: String,
    count: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text("$count 首", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 最近播放的相对时间：刚刚 / 12 分钟前 / 3 小时前 / 昨天 21:40 / 12-15 */
private fun relativeTime(ms: Long?): String? {
    if (ms == null || ms <= 0L) return null
    val now = System.currentTimeMillis()
    val diff = now - ms
    if (diff < 60_000L) return "刚刚"
    if (diff < 3_600_000L) return "${diff / 60_000L} 分钟前"
    val cal = java.util.Calendar.getInstance()
    val todayStart = cal.clone() as java.util.Calendar
    todayStart.set(java.util.Calendar.HOUR_OF_DAY, 0)
    todayStart.set(java.util.Calendar.MINUTE, 0)
    todayStart.set(java.util.Calendar.SECOND, 0)
    todayStart.set(java.util.Calendar.MILLISECOND, 0)
    val startOfToday = todayStart.timeInMillis
    val t = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val hh = t.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
    val mm = t.get(java.util.Calendar.MINUTE).toString().padStart(2, '0')
    return when {
        ms >= startOfToday -> "$hh:$mm"
        ms >= startOfToday - 86_400_000L -> "昨天 $hh:$mm"
        else -> String.format("%02d-%02d", t.get(java.util.Calendar.MONTH) + 1, t.get(java.util.Calendar.DAY_OF_MONTH))
    }
}

/** 列表级操作小按钮（播放全部 / 随机 / 清空） */
@Composable
private fun ListAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
