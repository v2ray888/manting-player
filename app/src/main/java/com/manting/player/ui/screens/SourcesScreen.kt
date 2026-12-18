package com.manting.player.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.online.LxSearch
import com.manting.player.online.OnlineSource
import com.manting.player.ui.MainViewModel

private enum class SourceDialog { NONE, PASTE, URL, PLAYLIST, DIRECT, JS_URL, JS_PASTE }

@Composable
fun SourcesScreen(vm: MainViewModel) {
    val sources by vm.sources.collectAsState()
    val activeSourceId by vm.onlineSourceId.collectAsState()
    var dialog by remember { mutableStateOf(SourceDialog.NONE) }
    var showFormat by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSourcesFromUri(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp)
    ) {
        item {
            Text("在线音源", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("导入 JSON 音源模板、洛雪音乐 .js 自定义源、M3U 播放列表或音频直链，在「搜索」页在线搜索并播放", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
        }

        // 操作入口
        item {
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(Icons.Rounded.FolderOpen, "导入 JSON 文件", "从手机文件选择", Modifier.weight(1f)) {
                        try { filePicker.launch(arrayOf("*/*")) } catch (e: Exception) {
                            Toast.makeText(context, "无法打开文件选择器", Toast.LENGTH_SHORT).show()
                        }
                    }
                    ActionTile(Icons.Rounded.ContentPaste, "粘贴配置", "粘贴 JSON 文本", Modifier.weight(1f)) { dialog = SourceDialog.PASTE }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(Icons.Rounded.Link, "从链接导入", "远程 JSON 配置", Modifier.weight(1f)) { dialog = SourceDialog.URL }
                    ActionTile(Icons.Rounded.PlaylistPlay, "播放列表链接", "M3U / PLS / JSON", Modifier.weight(1f)) { dialog = SourceDialog.PLAYLIST }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(Icons.Rounded.Code, "JS 音源链接", "洛雪 .js 自定义源", Modifier.weight(1f)) { dialog = SourceDialog.JS_URL }
                    ActionTile(Icons.Rounded.DataObject, "粘贴 JS 脚本", "洛雪自定义源代码", Modifier.weight(1f)) { dialog = SourceDialog.JS_PASTE }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(Icons.Rounded.Add, "音频直链", "http(s) 单曲地址", Modifier.weight(1f)) { dialog = SourceDialog.DIRECT }
                    ActionTile(Icons.Rounded.Refresh, "恢复示例音源", "Audius / iTunes", Modifier.weight(1f)) { vm.restoreBuiltinSources() }
                }
            }
        }

        // 已导入音源
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("已导入音源", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text("${sources.size} 个 · 已启用 ${sources.count { it.enabled }} 个", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (sources.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.CloudQueue, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("还没有音源", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("点击上方「恢复示例音源」即可加入 Audius 与 iTunes 两个公开示例。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(sources, key = { it.id }) { src ->
                SourceCard(
                    source = src,
                    active = activeSourceId == src.id,
                    onSelect = { vm.selectOnlineSource(src.id) },
                    onToggle = { vm.setSourceEnabled(src.id, it) },
                    onQuality = { vm.setSourceQuality(src.id, it) },
                    onDelete = { vm.deleteSource(src.id) }
                )
            }
        }

        // 格式说明
        item {
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showFormat = !showFormat }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("音源格式说明（JSON / JS）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                        Text("声明式模板：search / detail / lyric", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (showFormat) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showFormat) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        Text(
                            "洛雪 JS 音源：支持洛雪音乐（LX Music）自定义源 .js 脚本（lx.on / lx.send / lx.request 协议）。脚本在应用内隔离的 JS 沙箱中运行，网络请求走 lx.request → 原生 HTTP；搜索由慢听适配脚本声明且受支持的平台（kw 酷我 / kg 酷狗 / tx QQ音乐 / wy 网易云 / mg 咪咕），播放地址由脚本的 musicUrl 动作给出，音质可选 128k / 320k / flac。可执行任意 JS 的脚本本身不受沙箱内容审查，请只导入你信任的来源。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "占位符：{keyword} → URL 编码后的关键词，{keywordRaw} → 原始关键词，{page} → 页码，{id} → 歌曲 ID。\n" +
                                "路径：用点号逐层取值，如 data.list、results、artwork.480x480，数组下标写作 list[0].name。\n" +
                                "search.fields 可用键：id / title / artist / album / cover / durationMs / durationSec / url / lyric / lyricUrl。\n" +
                                "search 返回了 url 就直接播放；否则会请求 detail.url，再按 detail.fields.url 取值。\n" +
                                "lyric 返回纯 LRC 文本则 path 留空；返回 JSON 则 path 写歌词所在路径。\n" +
                                "transforms 写法：\"旧值=>新值\"，多条用 ;; 分隔。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            OnlineSource.FORMAT_SAMPLE,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallButton("复制示例") {
                                clipboard.setText(AnnotatedString(OnlineSource.FORMAT_SAMPLE))
                                Toast.makeText(context, "已复制音源模板", Toast.LENGTH_SHORT).show()
                            }
                            SmallButton("粘贴并导入") {
                                val text = clipboard.getText()?.text.orEmpty()
                                if (text.isBlank()) {
                                    Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                                } else {
                                    val r = vm.addSourcesFromText(text)
                                    if (r.error != null) Toast.makeText(context, "导入失败：${r.error}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
            }
        }

        // 免责声明
        item {
            Spacer(Modifier.height(14.dp))
            Text(
                "说明：慢听不内置任何受版权保护的曲库。内置的 Audius 开放曲库、iTunes 试听、ccMixter 自由音乐与网络电台均来自对应平台的公开合法接口，仅用于演示；导入第三方 JSON 音源或洛雪 JS 脚本前请确认你有权使用其接口与内容，相关责任由导入者自行承担。",
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    when (dialog) {
        SourceDialog.NONE -> Unit
        SourceDialog.PASTE -> TextInputDialog(
            title = "粘贴音源配置",
            description = "把音源 JSON 粘贴到这里（支持单个对象、数组或 {\"sources\":[...]} 合集）。",
            placeholder = "",
            hint = "在此粘贴 JSON…",
            multiline = true,
            confirmText = "导入",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                val r = vm.addSourcesFromText(text)
                if (r.error != null) r.error else null
            }
        )
        SourceDialog.URL -> TextInputDialog(
            title = "从链接导入音源",
            description = "输入一个可直接访问的音源 JSON 地址。",
            placeholder = "https://example.com/manting-source.json",
            confirmText = "导入",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                vm.importSourceFromUrl(text)
                null
            }
        )
        SourceDialog.PLAYLIST -> TextInputDialog(
            title = "导入播放列表链接",
            description = "支持 M3U / M3U8 / PLS / JSON 列表的 http(s) 地址，导入后会生成一个「列表」类型音源（在搜索页按关键词过滤）。",
            placeholder = "https://example.com/playlist.m3u",
            confirmText = "导入",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                vm.importPlaylistFromUrl(text)
                null
            }
        )
        SourceDialog.JS_PASTE -> TextInputDialog(
            title = "粘贴 JS 音源脚本",
            description = "粘贴洛雪音乐（LX Music）自定义源 .js 源码。脚本会在应用内的隔离 JS 沙箱中初始化并读取其声明的平台，请只导入可信来源。",
            placeholder = "",
            hint = "在此粘贴 .js 脚本…",
            multiline = true,
            confirmText = "导入",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                vm.importJsSourceFromText(text)
                null
            }
        )
        SourceDialog.JS_URL -> TextInputDialog(
            title = "导入 JS 音源链接",
            description = "输入洛雪音乐（LX Music）自定义源 .js 脚本的直链地址（如 GitHub raw 链接），下载后自动在 JS 沙箱中初始化并读取支持的平台。",
            placeholder = "https://example.com/latest.js",
            confirmText = "导入",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                vm.importJsSourceFromUrl(text)
                null
            }
        )
        SourceDialog.DIRECT -> TextInputDialog(
            title = "添加音频直链",
            description = "输入一条 http(s) 音频地址（mp3 / aac / flac / m4a 等），会生成仅含这一首的直链音源。",
            placeholder = "https://example.com/song.mp3",
            confirmText = "添加",
            onDismiss = { dialog = SourceDialog.NONE },
            onConfirm = { text ->
                vm.importDirectUrl(text)
                null
            }
        )
    }
}

@Composable
private fun ActionTile(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SmallButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SourceCard(
    source: OnlineSource,
    active: Boolean,
    onSelect: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onQuality: (String) -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer
            )
            .clickable(onClick = onSelect)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        source.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (active) Tag("正在使用")
                    Tag(if (source.builtIn) "内置" else "自定义")
                    Tag(
                        when (source.type) {
                            OnlineSource.TYPE_TEMPLATE -> "API 模板"
                            OnlineSource.TYPE_JS -> "JS 脚本"
                            else -> "列表 ${source.tracks.size} 首"
                        }
                    )
                }
                if (source.description.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        source.description,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (source.author.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text("来源：${source.author}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                }
                if (source.type == OnlineSource.TYPE_JS) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("请求音质", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        for (q in OnlineSource.JS_QUALITIES) {
                            val selected = source.quality == q
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        else MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                                    .clickable { onQuality(q) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    q,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (source.jsPlatforms.isNotEmpty()) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "搜索平台：" + source.jsPlatforms.joinToString(" / ") { LxSearch.platformLabel(it) },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }
            Switch(
                checked = source.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除音源", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun Tag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 通用输入弹窗。onConfirm 返回 null 表示成功并关闭，返回字符串则作为错误提示留在弹窗内。
 */
@Composable
private fun TextInputDialog(
    title: String,
    description: String,
    placeholder: String,
    confirmText: String,
    multiline: Boolean = false,
    hint: String = "在此粘贴 JSON…",
    onDismiss: () -> Unit,
    onConfirm: (String) -> String?
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(description, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; if (error != null) error = null },
                    placeholder = {
                        Text(
                            if (multiline) hint else placeholder,
                            fontSize = if (multiline) 12.sp else 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    },
                    singleLine = !multiline,
                    minLines = if (multiline) 8 else 1,
                    maxLines = if (multiline) 12 else 1,
                    textStyle = if (multiline) androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                    else androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("⚠ $error", fontSize = 12.sp, color = MaterialTheme.colorScheme.error, lineHeight = 17.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val err = onConfirm(text.trim())
                    if (err == null) onDismiss() else error = err
                },
                enabled = text.isNotBlank()
            ) {
                Text(confirmText, color = if (text.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    )
}