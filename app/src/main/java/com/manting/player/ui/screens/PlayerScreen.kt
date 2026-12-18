package com.manting.player.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.manting.player.data.ArtworkLoader
import com.manting.player.data.Lrc
import com.manting.player.data.LrcLine
import com.manting.player.data.Track
import com.manting.player.dsp.Presets
import com.manting.player.player.DspStats
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.Artwork
import com.manting.player.ui.components.animateOffset
import com.manting.player.ui.components.pageSwipe
import kotlinx.coroutines.launch
import com.manting.player.ui.components.formatTime
import com.manting.player.ui.components.presetIcon
import kotlinx.coroutines.launch

@Composable
fun NowPlayingScreen(vm: MainViewModel, onClose: () -> Unit, onOpenEffects: () -> Unit) {
    val track = vm.nowPlaying.collectAsState().value
    if (track == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val playing by vm.isPlaying.collectAsState()
    val buffering by vm.isBuffering.collectAsState()
    val pos by vm.positionMs.collectAsState()
    val dur by vm.durationMs.collectAsState()
    val shuffle by vm.shuffle.collectAsState()
    val repeat by vm.repeatMode.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState()
    val effectState by vm.effectState.collectAsState()
    val lyrics by vm.lyrics.collectAsState()
    val plainLyrics by vm.plainLyrics.collectAsState()
    val lyricLoading by vm.lyricLoading.collectAsState()
    val lyricNote by vm.lyricNote.collectAsState()
    val lyricOffset by vm.lyricOffsetMs.collectAsState()
    var importingLyric by remember { mutableStateOf(false) }

    // 整页滑动：左右切歌、下滑收起
    val scope = rememberCoroutineScope()
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val pageWidthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    var swipeTriggered by remember { mutableStateOf(false) }

    fun swipeToNext() {
        scope.launch {
            animateOffset(dragX, -pageWidthPx, 170) { dragX = it }
            vm.next()
            dragX = 0f
        }
    }

    fun swipeToPrevious() {
        scope.launch {
            animateOffset(dragX, pageWidthPx, 170) { dragX = it }
            vm.previous()
            dragX = 0f
        }
    }

    val queue by vm.queue.collectAsState()

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showQuickEffects by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf<Float?>(null) }

    BackHandler(onBack = onClose)

    val durationSec = (dur / 1000f).coerceAtLeast(1f)
    val sliderValue = (dragValue ?: (pos / 1000f)).coerceIn(0f, durationSec)
    val effectLabel = if (!effectState.masterEnabled) "音效" else "音效 · " + when (effectState.presetId) {
        Presets.ID_CUSTOM -> "自定义"
        Presets.ID_FLAT -> "原声"
        else -> Presets.soundById(effectState.presetId)?.name ?: "原声"
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Backdrop(track)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = dragX
                    translationY = dragY
                    val shrink = (dragY / pageWidthPx).coerceIn(0f, 0.08f)
                    scaleX = 1f - shrink
                    scaleY = 1f - shrink
                    alpha = 1f - (kotlin.math.abs(dragX) / pageWidthPx).coerceIn(0f, 1f) * 0.34f
                }
                .pageSwipe(
                    allowDown = true,
                    onLeft = { swipeTriggered = true; swipeToNext() },
                    onRight = { swipeTriggered = true; swipeToPrevious() },
                    onDown = {
                        swipeTriggered = true
                        scope.launch {
                            animateOffset(dragY, 380f, 170) { dragY = it }
                            onClose()
                            dragY = 0f
                            swipeTriggered = false
                        }
                    },
                    onDrag = { dx, dy -> dragX = dx; dragY = dy },
                    onSettle = { handled ->
                        if (!handled) {
                            dragX = 0f
                            dragY = 0f
                            swipeTriggered = false
                        } else if (!swipeTriggered) {
                            scope.launch {
                                animateOffset(dragX, 0f, 220) { dragX = it }
                                animateOffset(dragY, 0f, 220) { dragY = it }
                            }
                        }
                    }
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
        ) {
            // 顶部栏
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "收起", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("正在播放", fontSize = 11.sp, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (track.isOnline) track.sourceName.ifBlank { "在线音源" } else "本地音乐",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.size(48.dp))
            }

            // 封面 / 歌词
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (showLyrics) {
                    Column(Modifier.fillMaxSize()) {
                        LyricToolbar(
                            note = lyricNote,
                            offsetMs = lyricOffset,
                            onRetry = { vm.retryLyrics() },
                            onEarlier = { vm.nudgeLyricOffset(-500) },
                            onLater = { vm.nudgeLyricOffset(500) },
                            onReset = { vm.resetLyricOffset() },
                            onImport = { importingLyric = true }
                        )
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            LyricsPanel(lyrics, plainLyrics, pos + lyricOffset, lyricLoading) { vm.seekTo(it) }
                        }
                    }
                } else {
                    Artwork(
                        track = track,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                            .aspectRatio(1f)
                            .shadow(26.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black, spotColor = Color.Black),
                        corner = 28.dp,
                        iconSize = 64.dp
                    )
                }
            }

            // 标题 / 歌手 / 收藏
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val qualityTag = vm.qualityLabel(track)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            track.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                qualityTag,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        track.displayArtist + if (track.album.isNotBlank()) " · ${track.album}" else "",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    DspLiveChip(vm)
                }
                val fav = favoriteIds.contains(track.id)
                IconButton(onClick = { vm.toggleFavorite(track) }) {
                    Icon(
                        if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (fav) "取消收藏" else "收藏",
                        tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Slider(
                value = sliderValue,
                onValueChange = { dragValue = it },
                onValueChangeFinished = {
                    val v = dragValue
                    dragValue = null
                    if (v != null) vm.seekTo((v * 1000f).toLong())
                },
                valueRange = 0f..durationSec,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent
                )
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text(formatTime((sliderValue * 1000f).toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(formatTime(dur), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))
            // 播放控制
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.toggleShuffle() }, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "随机播放",
                        tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(onClick = { vm.previous() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(38.dp))
                }
                Box(modifier = Modifier.weight(1.25f), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { vm.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (buffering) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp)
                        } else {
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playing) "暂停" else "播放",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.next() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一首", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = { vm.cycleRepeat() }, modifier = Modifier.weight(1f)) {
                    Icon(
                        if (repeat == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "循环模式",
                        tint = if (repeat != androidx.media3.common.Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            // 底部工具栏
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                BottomTool(Icons.Rounded.Tune, effectLabel, active = effectState.masterEnabled) { showQuickEffects = true }
                BottomTool(Icons.Rounded.QueueMusic, "队列 ${queue.size}", active = false) { showQueue = true }
                BottomTool(Icons.Rounded.Subtitles, if (showLyrics) "封面" else "歌词", active = showLyrics) { showLyrics = !showLyrics }
            }
        }
    }

    if (showQueue) {
        QueueSheet(vm, onDismiss = { showQueue = false })
    }
    if (showQuickEffects) {
        QuickEffectsSheet(vm, onDismiss = { showQuickEffects = false }, onMore = {
            showQuickEffects = false
            onClose()
            onOpenEffects()
        })
    }

    if (importingLyric) {
        var lyricInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { importingLyric = false },
            title = { Text("粘贴歌词") },
            text = {
                Column {
                    Text(
                        "支持带时间轴的 LRC（[00:12.30]歌词），也支持纯文本。粘贴后会自动记住，下次不用再贴。",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = lyricInput,
                        onValueChange = { lyricInput = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
                        placeholder = { Text("[00:12.30]第一句歌词", fontSize = 12.sp) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.importLyricText(lyricInput)
                    importingLyric = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { importingLyric = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun BottomTool(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = tint, maxLines = 1)
    }
}

/** 根据当前封面生成的模糊氛围背景（Android 12+ 使用 RenderEffect 模糊，低版本自动降级为半透明底图）。 */
@Composable
private fun Backdrop(track: Track) {
    val context = LocalContext.current
    var bmp by remember(track.id) {
        mutableStateOf(track.takeIf { !it.isOnline }?.let { ArtworkLoader.cached(it) })
    }
    LaunchedEffect(track.id) {
        if (!track.isOnline && bmp == null) bmp = ArtworkLoader.load(context, track)
    }
    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(Modifier.fillMaxSize()) {
        val layer = Modifier
            .fillMaxSize()
            .blur(64.dp)
            .graphicsLayer {
                scaleX = 1.3f
                scaleY = 1.3f
                alpha = if (supportsBlur) 0.62f else 0.26f
            }
        if (track.isOnline && track.cover.isNotBlank()) {
            AsyncImage(model = track.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = layer)
        } else {
            val b: ImageBitmap? = bmp
            if (b != null) {
                Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = layer)
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.58f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.80f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
        )
    }
}

@Composable
private fun LyricToolbar(
    note: String,
    offsetMs: Long,
    onRetry: () -> Unit,
    onEarlier: () -> Unit,
    onLater: () -> Unit,
    onReset: () -> Unit,
    onImport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            note.ifBlank { "歌词" },
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TinyChip(if (offsetMs == 0L) "对齐" else "${if (offsetMs > 0) "+" else ""}${offsetMs / 1000.0}s", onReset)
        Spacer(Modifier.width(6.dp))
        TinyChip("－0.5", onEarlier)
        Spacer(Modifier.width(4.dp))
        TinyChip("＋0.5", onLater)
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.Rounded.Refresh,
            contentDescription = "重试",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).clickable { onRetry() }
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.Rounded.Subtitles,
            contentDescription = "粘贴歌词",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).clickable { onImport() }
        )
    }
}

@Composable
private fun TinyChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LyricsPanel(lyrics: List<LrcLine>, plain: List<String>, posMs: Long, loading: Boolean, onSeek: (Long) -> Unit) {
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        lyrics.isNotEmpty() -> {
            val currentIdx = Lrc.indexAt(lyrics, posMs)
            val listState = rememberLazyListState()
            LaunchedEffect(currentIdx) {
                if (currentIdx >= 0) listState.animateScrollToItem((currentIdx - 3).coerceAtLeast(0))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 110.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                itemsIndexed(lyrics) { i, line ->
                    val isCur = i == currentIdx
                    Text(
                        text = line.text,
                        color = if (isCur) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                        fontSize = if (isCur) 20.sp else 15.sp,
                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        lineHeight = 26.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSeek(line.timeMs) }
                            .padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                }
            }
        }
        plain.isNotEmpty() -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(plain) { line ->
                Text(
                    line,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 26.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 8.dp)
                )
            }
        }
        else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text("暂无歌词", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(
                "本地歌曲：把同名 .lrc 文件放在歌曲所在目录即可自动加载。\n在线歌曲：点上方「重试」重新取一次，或直接粘贴歌词。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val queue by vm.queue.collectAsState()
    val idx by vm.queueIndex.collectAsState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("播放队列", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text("${queue.size} 首", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                itemsIndexed(queue, key = { i, t -> "${t.id}#$i" }) { i, t ->
                    val active = i == idx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
                            .clickable {
                                vm.jumpToQueue(i)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (active) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Text(
                                "${i + 1}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Artwork(t, Modifier.size(40.dp), 10.dp, 16.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(t.displayArtist, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { vm.removeFromQueue(i) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "移出队列", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickEffectsSheet(vm: MainViewModel, onDismiss: () -> Unit, onMore: () -> Unit) {
    val state by vm.effectState.collectAsState()
    val active = if (state.masterEnabled) state.presetId else Presets.ID_FLAT
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("音效", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text("点选立即生效，更多参数在「音效」页调节", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = state.masterEnabled,
                    onCheckedChange = { vm.setMasterEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(Presets.soundPresets, key = { it.id }) { p ->
                    val sel = active == p.id
                    Column(
                        modifier = Modifier
                            .width(116.dp)
                            .height(112.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable { vm.selectSoundPreset(p.id) }
                            .padding(12.dp)
                    ) {
                        Icon(presetIcon(p.icon), contentDescription = null, tint = Color(p.tint), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            p.subtitle,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable {
                        onDismiss()
                        onMore()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("打开完整音效面板", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 播放页的音效实时指示：确认这首歌的音频确实经过了音效处理链（含格式）。 */
@Composable
private fun DspLiveChip(vm: com.manting.player.ui.MainViewModel) {
    // 由 ViewModel 定时推进的脉冲驱动重组，避免界面自己起协程在某些机型上不刷新
    val pulse by vm.dspPulse.collectAsState()
    val frames = remember(pulse) { DspStats.frames }
    val on = remember(pulse) { DspStats.effectOn }
    val preset = remember(pulse) { DspStats.presetId }
    val note = remember(pulse) { DspStats.note }
    val configured = remember(pulse) { DspStats.sampleRate > 0 }
    val info = remember(pulse) {
        "${DspStats.rateLabel()}·${DspStats.encodingLabel()}·${DspStats.channelLabel()}" +
            " · 配置${DspStats.configureCalls} 块${DspStats.buffers} 帧${DspStats.frames}"
    }
    val raw = remember(pulse) {
        "S${DspStats.serviceTicks} PID${DspStats.playerPid}/${android.os.Process.myPid()}" +
            " C${DspStats.configureCalls} B${DspStats.buffers} F${DspStats.frames}"
    }
    val running = frames > 0
    val text = when {
        running && on -> "音效运行中 $preset · $info"
        running -> "音效未生效 · $info"
        configured -> "未收到音频块 · $info${if (note.isNotBlank()) " · $note" else ""}"
        else -> "音效待机 · 开始播放后显示"
    }
    val color = when {
        running && on -> MaterialTheme.colorScheme.primary
        running || configured -> Color(0xFFFFB020)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable {
            val msg = "配置${DspStats.configureCalls} 块${DspStats.buffers} 帧${DspStats.frames} · " +
                "调用${DspStats.calls} 收入${DspStats.bytes / 1024}KB · " +
                "轨道${DspStats.serviceSessionId} 播放${if (DspStats.serviceIsPlaying) 1 else 0} " +
                "系统有声${if (DspStats.systemMusicActive) 1 else 0} · " +
                DspStats.timeline().takeLast(4).joinToString(" | ") + " · " +
                "${DspStats.rateLabel()}/${DspStats.encodingLabel()}/${DspStats.channelLabel()}" +
                if (DspStats.note.isBlank()) "" else " · ${DspStats.note}"
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(text, fontSize = 10.sp, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(raw, fontSize = 9.sp, color = color.copy(alpha = 0.55f), maxLines = 1)
        }
    }
}
