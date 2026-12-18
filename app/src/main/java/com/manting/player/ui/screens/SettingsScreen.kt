package com.manting.player.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.PillChip
import com.manting.player.ui.components.SectionHeader
import com.manting.player.ui.components.TrackRow

@Composable
fun SettingsScreen(vm: MainViewModel, onClose: () -> Unit) {
    val themeMode by vm.themeMode.collectAsState()
    val library by vm.library.collectAsState()
    val sources by vm.sources.collectAsState()
    val effectState by vm.effectState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭设置", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text("设置", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        }

        SectionHeader("外观")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system" to "跟随系统", "dark" to "深色", "light" to "浅色").forEach { (mode, label) ->
                PillChip(label, themeMode == mode, onClick = { vm.setTheme(mode) })
            }
        }

        SectionHeader("本地音乐")
        SettingRow(
            title = "重新扫描本地音乐",
            subtitle = if (vm.hasAudioPermission.collectAsState().value) "当前曲库 ${library.size} 首，已扫描本机音频文件" else "尚未获得音频读取权限，请先在上方授权",
            actionText = "扫描"
        ) {
            vm.refreshLibrary()
            Toast.makeText(context, "正在重新扫描本地音乐…", Toast.LENGTH_SHORT).show()
        }

        SectionHeader("音效")
        SettingRow(
            title = "重置音效",
            subtitle = "当前：${if (effectState.masterEnabled) vm.currentEffectLabel() else "音效已关闭"}。重置会关闭音效并恢复全部默认参数",
            actionText = "重置"
        ) {
            vm.resetEffects()
            Toast.makeText(context, "音效已重置为默认", Toast.LENGTH_SHORT).show()
        }

        SectionHeader("关于慢听")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("慢听", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(8.dp))
                Text("ManTing · ${com.manting.player.BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "现代简约的本地 / 在线音乐播放器。内置 12 款一键音效、10 段参量均衡器与 11 项进阶 DSP 参数，全部音效由应用自研的纯 Kotlin 音频处理链实时计算，不需要额外插件或服务。",
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text("开源组件与算法致谢", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            CreditLine("Kotlin · Jetpack Compose · Media3 (ExoPlayer) · Coil · Kotlin Coroutines", "Apache License 2.0 / 各自开源许可")
            CreditLine("Freeverb 混响", "Jezar at Dreampoint 公开发表的公有领域算法设计，本项目以其为蓝本用 Kotlin 重新实现立体声多组合梳状/全通滤波器结构")
            CreditLine("RBJ Audio EQ Cookbook", "Robert Bristow-Johnson 公开的双二阶（Biquad）滤波器系数公式，用于均衡器与搁架/峰值滤波")
            CreditLine("AutoEq", "MIT License。参考其“按耳机/听感目标曲线做参量均衡”的思路设计预设，未内置其测量数据")
            CreditLine("Audius API · iTunes Search API", "内置演示音源所调用的官方公开接口，仅用于展示在线音源能力")
            Spacer(Modifier.height(10.dp))

            HorizontalDivider(Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text("版权说明", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                "本应用不提供、不内置任何受版权保护的音乐下载或盗版曲库；本地播放仅读取你设备上的音频文件，在线播放与搜索内容均来自你自行导入的公开接口或直链。请支持正版音乐。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "当前共 ${library.size} 首本地歌曲 · ${sources.size} 个在线音源",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, actionText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(actionText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun CreditLine(name: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(name, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, fontSize = 11.5.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}