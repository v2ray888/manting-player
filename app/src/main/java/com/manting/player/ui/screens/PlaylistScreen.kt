package com.manting.player.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.Artwork
import com.manting.player.ui.components.TrackRow
import com.manting.player.ui.components.pageSwipe

/** 自建歌单详情：播放全部 / 随机，重命名、删除、移出单曲。 */
@Composable
fun PlaylistScreen(vm: MainViewModel, onClose: () -> Unit) {
    val playlists by vm.playlists.collectAsState()
    val openId by vm.openPlaylistId.collectAsState()
    val nowPlaying by vm.nowPlaying.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState()
    val pl = playlists.find { it.id == openId } ?: return

    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf(pl.name) }

    BackHandler { onClose() }

    var slideX by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .graphicsLayer { translationX = slideX }
            .pageSwipe(
                onRight = { onClose() },
                onDrag = { dx, _ -> slideX = dx.coerceAtLeast(0f) * 0.5f },
                onSettle = { handled ->
                    if (!handled) slideX = 0f else if (slideX > 0f) slideX = 0f
                }
            )
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
            }
            Text(
                "歌单",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { nameInput = pl.name; renaming = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = "重命名")
            }
            IconButton(onClick = { deleting = true }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除歌单", tint = MaterialTheme.colorScheme.error)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    pl.name,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${pl.tracks.size} 首",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionPill("播放全部", Icons.Rounded.PlayArrow) { vm.playPlaylist(pl.id, false) }
                ActionPill("随机", Icons.Rounded.Shuffle) { vm.playPlaylist(pl.id, true) }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (pl.tracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "歌单还是空的\n在歌曲的「更多」里选「加入歌单」",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp)
            ) {
                itemsIndexed(pl.tracks, key = { _, t -> t.id }) { index, track ->
                    TrackRow(
                        track = track,
                        active = nowPlaying?.id == track.id,
                        favorite = favoriteIds.contains(track.id),
                        onClick = { vm.playFromList(pl.tracks, index) },
                        onAddNext = { vm.addNext(track) },
                        onAddQueue = { vm.addToQueue(track) },
                        onToggleFavorite = { vm.toggleFavorite(track) },
                        onRemoveFromPlaylist = { vm.removeFromPlaylist(pl.id, track.id) }
                    )
                }
            }
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("重命名歌单") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("歌单名") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.renamePlaylist(pl.id, nameInput)
                    renaming = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("取消") } }
        )
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("删除歌单") },
            text = { Text("「${pl.name}」将被删除，里面的歌曲记录会一并清掉（不会删除歌曲本身）。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePlaylist(pl.id)
                    deleting = false
                    onClose()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun ActionPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** 加入歌单弹窗：选已有歌单，或直接新建一个歌单并放入这首。 */
@Composable
fun PlaylistPickerDialog(vm: MainViewModel) {
    val track by vm.playlistPickerTrack.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val t = track ?: return
    var newName by remember(t.id) { mutableStateOf("") }
    var creating by remember(t.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { vm.dismissPlaylistPicker() },
        title = { Text(if (creating) "新建歌单" else "加入歌单") },
        text = {
            Column {
                Text(
                    t.title,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                if (creating) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("歌单名") }
                    )
                } else {
                    if (playlists.isEmpty()) {
                        Text("还没有歌单，先新建一个", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(Modifier.heightIn(max = 260.dp)) {
                            playlists.forEach { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            vm.addToPlaylist(pl.id, t)
                                            vm.dismissPlaylistPicker()
                                        }
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Artwork(
                                        pl.tracks.firstOrNull() ?: t,
                                        Modifier.size(36.dp),
                                        10.dp,
                                        18.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(pl.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${pl.tracks.size} 首",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = {
                    vm.createPlaylist(newName, t)
                    vm.dismissPlaylistPicker()
                }) { Text("创建并加入") }
            } else {
                TextButton(onClick = { creating = true }) { Text("新建歌单") }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (creating) creating = false else vm.dismissPlaylistPicker()
            }) { Text(if (creating) "返回" else "取消") }
        }
    )
}