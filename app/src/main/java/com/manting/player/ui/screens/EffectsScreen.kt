package com.manting.player.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manting.player.dsp.PresetGroup
import com.manting.player.dsp.Presets
import com.manting.player.dsp.SoundPreset
import com.manting.player.player.DspStats
import com.manting.player.ui.MainViewModel
import com.manting.player.ui.components.EqBandSlider
import com.manting.player.ui.components.SectionHeader
import com.manting.player.ui.components.TuneSlider
import com.manting.player.ui.components.percentText
import com.manting.player.ui.components.presetIcon
import com.manting.player.ui.components.signedText
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun EffectsScreen(vm: MainViewModel) {
    val state by vm.effectState.collectAsState()
    val abBypass by vm.abBypass.collectAsState()
    val current = state.current
    val activePreset = if (state.masterEnabled) state.presetId else Presets.ID_FLAT
    val activeSound = Presets.soundById(activePreset)
    val heroTint = when {
        !state.masterEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        activePreset == Presets.ID_CUSTOM -> MaterialTheme.colorScheme.primary
        activeSound != null -> Color(activeSound.tint)
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 30.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("音效", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(4.dp))
                Text("自研 DSP 音效链 · 实时处理，不修改原文件", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        // A/B 一键对比：临时在原声与当前音效之间切换，不改动已保存的设置
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (abBypass) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .clickable { vm.toggleAbBypass() }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (abBypass) "A/B 对比 · 正在听原声" else "A/B 对比 · 点按临时切到原声",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (abBypass) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (abBypass) "点此切回音效" else "原声 ↔ 音效",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        // 当前音效 Hero 卡片
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(heroTint.copy(alpha = 0.26f), MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                )
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "当前音效",
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = heroTint
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !state.masterEnabled -> "原声播放"
                        activePreset == Presets.ID_CUSTOM -> "自定义音效"
                        activeSound != null -> activeSound.name
                        else -> "原声播放"
                    },
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !state.masterEnabled -> "打开右上角开关，或直接点选下方任意音效"
                        activePreset == Presets.ID_CUSTOM -> "按你的听感调校：均衡器 + 低频 + 声场 + 混响"
                        activeSound != null -> activeSound.subtitle
                        else -> "未经任何处理的原声"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            SpectrumMark(tint = heroTint, active = state.masterEnabled)
        }

        // 精选音效
        SectionHeader("精选音效")
        PresetGrid(Presets.soundPresets.filter { it.group == PresetGroup.FEATURED }, activePreset) { vm.selectSoundPreset(it) }

        // 更多风格
        SectionHeader("更多风格")
        PresetGrid(Presets.soundPresets.filter { it.group == PresetGroup.STYLE }, activePreset) { vm.selectSoundPreset(it) }

        // 车机音效
        SectionHeader("车机音效")
        PresetGrid(Presets.soundPresets.filter { it.group == PresetGroup.CAR }, activePreset) { vm.selectSoundPreset(it) }

        Spacer(Modifier.height(10.dp))
        // 自定义卡片
        val customSelected = activePreset == Presets.ID_CUSTOM
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primary.copy(alpha = if (customSelected) 0.22f else 0.08f), MaterialTheme.colorScheme.surfaceContainer)
                    )
                )
                .border(
                    width = 1.2.dp,
                    color = if (customSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = RoundedCornerShape(20.dp)
                )
                .clickable { vm.selectCustomPreset() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("自定义音效", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text("十段均衡器 + 11 项进阶参数，调出只属于你的声音", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                modifier = Modifier.size(20.dp).clip(CircleShape)
                    .background(if (customSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (customSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
                }
            }
        }

        // 均衡器
        SectionHeader(
            title = "均衡器",
            trailing = {
                Text(
                    "重置",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { vm.resetEq() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Presets.eqPresets.forEach { eq ->
                val selectedEq = state.eqPresetId == eq.id
                com.manting.player.ui.components.PillChip(eq.name, selectedEq, { vm.applyEqPreset(eq.id) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 6.dp, vertical = 12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (i in 0 until 10) {
                    EqBandSlider(
                        label = com.manting.player.dsp.EffectParams.EQ_LABELS[i],
                        gain = current.eqGains.getOrElse(i) { 0f },
                        onChange = { vm.setEqBand(i, it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                "点击或拖动滑块调节；0 刻度为平直。调节会切换为「自定义音效」。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        // 自定义调节
        SectionHeader("自定义调节")
        if (!state.masterEnabled) {
            Text(
                "音效当前关闭：调整下方任意参数会自动开启音效并进入「自定义音效」。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            TuneSlider("超重低音", percentText(current.bassBoost), current.bassBoost, 0f..1f, { vm.setBassBoost(it) })
            TuneSlider("人声清晰度", percentText(current.clarity), current.clarity, 0f..1f, { vm.setClarity(it) })
            TuneSlider(
                title = "声场宽度",
                valueText = when {
                    current.width > 0.02f -> "加宽 ${(current.width * 100).toInt()}%"
                    current.width < -0.02f -> "收窄 ${(-current.width * 100).toInt()}%"
                    else -> "原始"
                },
                value = current.width,
                range = -1f..1f,
                onChange = { vm.setWidth(it) }
            )
            TuneSlider("3D 环绕", percentText(current.surround), current.surround, 0f..1f, { vm.setSurround(it) })
            TuneSlider("混响强度", percentText(current.reverb), current.reverb, 0f..1f, { vm.setReverb(it) })
            TuneSlider("混响空间", percentText((current.reverbSize - 0.2f) / 0.75f), current.reverbSize, 0.2f..0.95f, { vm.setReverbSize(it) })
            TuneSlider("混响阻尼", percentText(current.reverbDamp), current.reverbDamp, 0f..1f, { vm.setReverbDamp(it) })
            TuneSlider("动态压缩", percentText(current.compressor), current.compressor, 0f..1f, { vm.setCompressor(it) })
            TuneSlider("等响补偿", percentText(current.loudness), current.loudness, 0f..1f, { vm.setLoudness(it) })
            TuneSlider("复古暖度", percentText(current.warmth), current.warmth, 0f..1f, { vm.setWarmth(it) })
            TuneSlider("输出增益", signedText(current.gainDb, 1) + " dB", current.gainDb, -6f..6f, { vm.setGainDb(it) })
        }

        Spacer(Modifier.height(18.dp))
        DspSelfCheckCard(
            vm = vm,
            presetLabel = if (state.masterEnabled) (Presets.soundById(state.presetId)?.name ?: "原声") else "音效已关闭"
        )

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(14.dp)
        ) {
            Text(
                "信号链（32-bit 浮点处理，音效关闭时无损直通）：10 段参量均衡 → 超重低音（低频搁架 + 谐波激励）→ 清澈人声（含 450Hz~4kHz 中置人声聚焦 + 齿音抑制）→ 复古暖度 → 声场宽度/3D 环绕 → 卷积混响（程序合成立体声厅堂脉冲响应，分块 FFT 卷积）→ 动态等响补偿（跟随系统音量与信号电平）→ 三频动态压缩 → 输出增益 → 软限幅。混响为早期反射 + 指数衰减尾音生成的立体声厅堂 IR 做分块卷积，压缩按 180Hz / 4kHz 分频做三段独立压限，滤波器系数采用 RBJ Audio EQ Cookbook 公式，全部代码开源可查。",
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PresetGrid(presets: List<SoundPreset>, activeId: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p ->
                    PresetCard(
                        preset = p,
                        selected = activeId == p.id,
                        onClick = { onSelect(p.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PresetCard(preset: SoundPreset, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = Color(preset.tint)
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .height(128.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        tint.copy(alpha = if (selected) 0.22f else 0.10f),
                        MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            )
            .border(1.2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(presetIcon(preset.icon), contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.weight(1f))
            if (selected) {
                Box(
                    modifier = Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(preset.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(
            preset.subtitle,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 装饰性的频谱柱，随音效开关变化高度。 */
@Composable
private fun SpectrumMark(tint: Color, active: Boolean) {
    val weights = listOf(0.35f, 0.62f, 0.9f, 0.55f, 0.78f, 0.42f)
    Row(
        modifier = Modifier.height(52.dp).width(74.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)
    ) {
        weights.forEachIndexed { i, w ->
            val target = if (active) w else 0.12f + 0.04f * (i % 2)
            val h by animateFloatAsState(targetValue = target, label = "bar$i")
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height((52f * h).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(tint.copy(alpha = if (active) 0.95f else 0.4f))
            )
        }
    }
}

/** 实时自检：播放时这里会显示当前真实的采样率/位深与已处理帧数，用来确认音效确实在跑。 */
@Composable
private fun DspSelfCheckCard(vm: MainViewModel, presetLabel: String) {
    var tick by remember { mutableStateOf(0L) }
    var rate by remember { mutableStateOf(0L) }
    var events by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        var lastFrames = DspStats.frames
        while (true) {
            delay(500)
            tick = DspStats.frames
            rate = ((DspStats.frames - lastFrames) * 2).coerceAtLeast(0L)
            lastFrames = DspStats.frames
            events = DspStats.timeline()
        }
    }
    val err by vm.lastPlaybackError.collectAsState()
    val playing by vm.nowPlaying.collectAsState()
    val running = DspStats.frames > 0 && tick > 0
    val ok = running && DspStats.effectOn
    val head = when {
        ok -> "音效运行中"
        running -> "音效未生效（引擎为主干）"
        else -> "等待播放"
    }
    val color = when {
        ok -> MaterialTheme.colorScheme.primary
        running -> Color(0xFFFFB020)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(head, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
            Spacer(Modifier.weight(1f))
            Text("引擎预设：${DspStats.presetId.ifBlank { "—" }}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "界面选择：$presetLabel · ${DspStats.rateLabel()} · ${DspStats.channelLabel()} · ${DspStats.encodingLabel()} · 已处理 ${DspStats.frames} 帧" +
                if (DspStats.note.isNotBlank()) " · ${DspStats.note}" else "",
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "调用 ${DspStats.calls} 次 · 收入 ${DspStats.bytes / 1024} KB · 当前速率 ${rate} 帧/秒" +
                " · 配置 ${DspStats.configureCalls} 次",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
        )
        if (events.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface).padding(8.dp)
            ) {
                Column {
                    Text("时间线", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    events.takeLast(8).forEach { e ->
                        Text(e, fontSize = 9.sp, lineHeight = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                    }
                }
            }
        }
        if (playing != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                "当前曲目：${playing!!.title} · ${hostOf(playing!!.uri)}",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "重新挂载音效",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable { vm.forceReapplyEffects() }
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
        if (err != null) {
            Spacer(Modifier.height(4.dp))
            Text("最近播放错误：$err", fontSize = 10.sp, color = Color(0xFFFF8A5B), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun hostOf(uri: String): String {
    if (uri.isBlank()) return "等待解析"
    return try {
        val u = java.net.URI(uri)
        val path = u.path ?: ""
        val ext = path.substringAfterLast('.', "")
        val h = u.host ?: uri.take(40)
        if (ext.isNotBlank() && ext.length <= 5) "$h .$ext" else h
    } catch (_: Exception) {
        uri.take(40)
    }
}
