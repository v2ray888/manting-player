package com.manting.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.SportsMotorsports
import androidx.compose.material.icons.rounded.ElectricCar
import androidx.compose.material.icons.rounded.Garage
import androidx.compose.material.icons.rounded.AirlineSeatReclineExtra
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.manting.player.data.ArtworkLoader
import com.manting.player.data.Track
import com.manting.player.ui.MainViewModel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

fun formatTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/** 封面：本地用 MediaStore/内嵌封面，在线用 Coil 加载；失败时显示音符占位。 */
@Composable
fun Artwork(track: Track?, modifier: Modifier = Modifier, corner: Dp = 12.dp, iconSize: Dp = 22.dp) {
    val context = LocalContext.current
    var localBmp by remember(track?.id) {
        mutableStateOf(track?.takeIf { !it.isOnline }?.let { ArtworkLoader.cached(it) })
    }
    LaunchedEffect(track?.id) {
        val t = track
        if (t != null && !t.isOnline && localBmp == null) {
            localBmp = ArtworkLoader.load(context, t)
        }
    }
    val bg = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(iconSize)
        )
        val online = track?.isOnline == true && !track.cover.isNullOrBlank()
        if (online) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(track!!.cover).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            val bmp: ImageBitmap? = localBmp
            if (bmp != null) {
                Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            }
        }
    }
}

/** 圆角胶囊按钮。 */
@Composable
fun PillChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** 通用曲目行：封面 + 标题/副标题 + 时长 + 更多菜单。 */
@Composable
fun TrackRow(
    track: Track,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit,
    onAddNext: (() -> Unit)? = null,
    onAddQueue: (() -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    favorite: Boolean = false,
    trailing: String? = null
) {
    var menu by remember { mutableStateOf(false) }
    val subtitle = track.displayArtist + if (track.album.isNotBlank()) " · ${track.album}" else ""
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(track, Modifier.size(48.dp), 12.dp, 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 8.dp)
            )
        } else if (track.durationMs > 0) {
            Text(
                text = formatTime(track.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        if (onAddNext != null || onAddQueue != null || onToggleFavorite != null || onAddToPlaylist != null || onRemoveFromPlaylist != null) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (onAddNext != null) DropdownMenuItem(
                        text = { Text("下一首播放") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null) },
                        onClick = { menu = false; onAddNext() }
                    )
                    if (onAddQueue != null) DropdownMenuItem(
                        text = { Text("加入播放队列") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null) },
                        onClick = { menu = false; onAddQueue() }
                    )
                    if (onToggleFavorite != null) DropdownMenuItem(
                        text = { Text(if (favorite) "取消收藏" else "收藏") },
                        onClick = { menu = false; onToggleFavorite() }
                    )
                    if (onAddToPlaylist != null) DropdownMenuItem(
                        text = { Text("加入歌单") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                        onClick = { menu = false; onAddToPlaylist() }
                    )
                    if (onRemoveFromPlaylist != null) DropdownMenuItem(
                        text = { Text("从歌单移除") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; onRemoveFromPlaylist() }
                    )
                }
            }
        }
    }
}

/** 空状态提示卡片。 */
@Composable
fun EmptyHint(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 18.sp
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 9.dp)
            ) {
                Text(actionText, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

/** 迷你播放条：位于底部导航栏上方。 */
@Composable
fun MiniPlayer(vm: MainViewModel, onClick: () -> Unit) {
    val track = vm.nowPlaying.collectAsStateValue() ?: return
    val playing = vm.isPlaying.collectAsStateValue()
    val buffering = vm.isBuffering.collectAsStateValue()
    val pos = vm.positionMs.collectAsStateValue()
    val dur = vm.durationMs.collectAsStateValue()
    val fraction = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(track, Modifier.size(44.dp), 10.dp, 18.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    track.displayArtist + if (track.isOnline) " · ${track.sourceName}" else "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (buffering) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
            }
            IconButton(onClick = { vm.togglePlayPause() }, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "暂停" else "播放",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp)
                )
            }
            IconButton(onClick = { vm.next() }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = "下一首",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateValue(): T =
    this.collectAsState().value

/** 汽水风格音效图标映射。 */
fun presetIcon(name: String): ImageVector = when (name) {
    "auto" -> Icons.Rounded.AutoAwesome
    "surround" -> Icons.Rounded.SurroundSound
    "bass" -> Icons.Rounded.Speaker
    "vocal" -> Icons.Rounded.RecordVoiceOver
    "spatial" -> Icons.Rounded.SpatialAudio
    "soda" -> Icons.Rounded.WaterDrop
    "soda_deep" -> Icons.Rounded.BubbleChart
    "live" -> Icons.Rounded.Album
    "edm" -> Icons.Rounded.Bolt
    "rock" -> Icons.Rounded.GraphicEq
    "retro" -> Icons.Rounded.Radio
    "folk" -> Icons.Rounded.MusicNote
    "cinema" -> Icons.Rounded.Theaters
    "night" -> Icons.Rounded.Nightlight
    "car_speed" -> Icons.Rounded.Speed
    "car_luxury" -> Icons.Rounded.DirectionsCar
    "car_beast" -> Icons.Rounded.SportsMotorsports
    "car_precise" -> Icons.Rounded.ElectricCar
    "car_comfort" -> Icons.Rounded.Garage
    "car_quiet" -> Icons.Rounded.AirlineSeatReclineExtra
    "car_warm" -> Icons.Rounded.Weekend
    "car_sharp" -> Icons.Rounded.FlashOn
    "car_ev" -> Icons.Rounded.EvStation
    else -> Icons.Rounded.GraphicEq
}

/** 纵向均衡器滑杆（-10..10 dB），支持点按与拖动。 */
@Composable
fun EqBandSlider(
    label: String,
    gain: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = -10f..10f,
    height: Dp = 148.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    fun yToValue(y: Float): Float {
        val h = boxSize.height.coerceAtLeast(1).toFloat()
        val f = (1f - (y / h)).coerceIn(0f, 1f)
        return range.start + f * (range.endInclusive - range.start)
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(32.dp)
                .height(height)
                .onSizeChanged { boxSize = it }
                .pointerInput(range) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        onChange(yToValue(down.position.y))
                        down.consume()
                        drag(down.id) { change ->
                            onChange(yToValue(change.position.y))
                            change.consume()
                        }
                    }
                }
        ) {
            Canvas(Modifier.size(32.dp, height)) {
                val cx = size.width / 2f
                val top = 9.dp.toPx()
                val bottom = size.height - 9.dp.toPx()
                val h = bottom - top
                val trackW = 4.dp.toPx()
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(cx - trackW / 2f, top),
                    size = Size(trackW, h),
                    cornerRadius = CornerRadius(trackW / 2f)
                )
                val zeroY = top + h / 2f
                val f = ((gain - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                val y = top + h * (1f - f)
                if (abs(y - zeroY) > 0.5f) {
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(cx - trackW / 2f, minOf(zeroY, y)),
                        size = Size(trackW, abs(y - zeroY)),
                        cornerRadius = CornerRadius(trackW / 2f)
                    )
                }
                drawLine(
                    color = variant.copy(alpha = 0.45f),
                    start = Offset(cx - 7.dp.toPx(), zeroY),
                    end = Offset(cx + 7.dp.toPx(), zeroY),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(color = primary, radius = 8.dp.toPx(), center = Offset(cx, y))
                drawCircle(color = Color(0x33000000), radius = 2.6.dp.toPx(), center = Offset(cx, y))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 10.sp, color = variant)
        Text(
            text = if (abs(gain) < 0.05f) "0" else (if (gain > 0) "+" else "") + gain.roundToInt(),
            fontSize = 10.sp,
            color = if (abs(gain) >= 0.05f) primary else variant,
            fontWeight = FontWeight.Medium
        )
    }
}

/** 横向参数滑杆（带标题与右侧数值）。 */
@Composable
fun TuneSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            )
        )
    }
}

fun percentText(v: Float): String = "${(v.coerceIn(0f, 1f) * 100).roundToInt()}%"

fun signedText(v: Float, digits: Int = 1): String {
    val s = if (digits == 0) abs(v).roundToInt().toString() else String.format(Locale.US, "%.${digits}f", abs(v))
    return (if (v > 0) "+" else if (v < 0) "-" else "") + s
}