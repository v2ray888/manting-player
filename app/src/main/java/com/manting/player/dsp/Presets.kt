package com.manting.player.dsp

/** 均衡器预设（10 段，单位 dB）。 */
data class EqPreset(
    val id: String,
    val name: String,
    val gains: List<Float>
)

enum class PresetGroup(val label: String) { FEATURED("精选"), STYLE("风格"), CAR("车机") }

/**
 * 汽水音乐风格的一键音效。参数全部由慢听自研 DSP 链实现，不依赖任何闭源音效 SDK。
 * [icon] 为 UI 侧的图形标识；[tint] 为卡片强调色（ARGB）。
 *
 * 调音原则：以“听不出处理痕迹”为底线——混响只做轻微空气感，环绕只做少量对侧串音，
 * 低音靠搁架而不是失真激励，所有提升量都给限幅器留出余量，长时间听不累。
 */
data class SoundPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val group: PresetGroup,
    val icon: String,
    val tint: Long,
    val params: EffectParams
)

object Presets {

    const val ID_FLAT = "flat"
    const val ID_CUSTOM = "custom"

    private fun eq(
        a: Float, b: Float, c: Float, d: Float, e: Float,
        f: Float, g: Float, h: Float, i: Float, j: Float
    ): List<Float> = listOf(a, b, c, d, e, f, g, h, i, j)

    val eqPresets: List<EqPreset> = listOf(
        EqPreset("flat", "平直", eq(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("pop", "流行", eq(-1f, 1f, 2f, 2f, 1f, 0f, -0.5f, 0f, 1f, 1.5f)),
        EqPreset("rock", "摇滚", eq(2.5f, 2.5f, 1.5f, 0.5f, -0.5f, -0.5f, 1f, 2f, 2.5f, 2f)),
        EqPreset("folk", "民谣", eq(0.5f, 1f, 0.5f, 0f, 0.5f, 1f, 1.5f, 1.5f, 1f, 0.5f)),
        EqPreset("jazz", "爵士", eq(1.5f, 1.5f, 1f, 1f, -0.5f, -0.5f, 0.5f, 1f, 1.5f, 1.5f)),
        EqPreset("classical", "古典", eq(1.5f, 1.5f, 1f, 0.5f, -0.5f, 0f, 0f, 1f, 1.5f, 2f)),
        EqPreset("electronic", "电子", eq(3f, 2.5f, 1.5f, 0f, -1f, -0.5f, 0.5f, 1.5f, 2.5f, 2.5f)),
        EqPreset("hiphop", "嘻哈", eq(3.5f, 3f, 1.5f, 0.5f, -0.5f, -0.5f, 0.5f, 1f, 1f, 1.5f)),
        EqPreset("vocal", "人声", eq(-1.5f, -1f, -0.5f, 0f, 0.5f, 1f, 2f, 2f, 1f, 0.5f)),
        EqPreset("bass", "重低音", eq(4f, 3.5f, 2f, 0.5f, 0f, 0f, 0f, 0.5f, 0.5f, 1f)),
        EqPreset("treble", "高音增强", eq(-0.5f, 0f, 0f, 0f, 0.5f, 1f, 1.5f, 2.5f, 3f, 3.5f)),
        EqPreset("night", "夜间", eq(-1.5f, -1f, 0f, 0.5f, 1f, 1f, 0.5f, 0.5f, 0f, -0.5f))
    )

    val soundPresets: List<SoundPreset> = listOf(
        SoundPreset(
            id = "smart",
            name = "智能音效",
            subtitle = "轻提明亮度与弹性低频，几乎听不出处理痕迹",
            group = PresetGroup.FEATURED,
            icon = "auto",
            tint = 0xFFC8F560,
            params = EffectParams(
                enabled = true, presetId = "smart",
                eqGains = eq(0.5f, 1f, 0.5f, 0f, 0f, 0f, 0.5f, 1f, 1f, 0.5f),
                bassBoost = 0.18f, clarity = 0.20f, width = 0.08f,
                compressor = 0.22f, loudness = 0.30f
            )
        ),
        SoundPreset(
            id = "soda",
            name = "汽水空间",
            subtitle = "挖掉中频的浑与刺，乐器退向两侧，人声退到远场——那种“高级但不清楚”的听感",
            group = PresetGroup.FEATURED,
            icon = "soda",
            tint = 0xFF6EE7C8,
            params = EffectParams(
                enabled = true, presetId = "soda",
                // 31 收超低频泥 / 62 鼓心 / 250-500 去浑浊 / 4k-8k 去刺 / 16k 留空气
                eqGains = eq(-2.5f, 1.5f, 0.5f, -2.0f, -1.0f, 0f, 1.5f, -1.0f, -1.5f, 0.5f),
                bassBoost = 0.22f, clarity = 0.15f, width = 0.45f, surround = 0.25f,
                reverb = 0.12f, reverbSize = 0.42f, reverbDamp = 0.60f,
                compressor = 0.42f, loudness = 0.12f, warmth = 0.10f, gainDb = 3.8f
            )
        ),
        SoundPreset(
            id = "soda_deep",
            name = "汽水·深度",
            subtitle = "中频再挖深一层、混响推得更远，夜里听很贵——代价是歌词基本听不清",
            group = PresetGroup.FEATURED,
            icon = "soda_deep",
            tint = 0xFF2FA98F,
            params = EffectParams(
                enabled = true, presetId = "soda_deep",
                eqGains = eq(-3.5f, 2f, 0f, -4f, -2.5f, -0.5f, 0f, -2f, -2f, 0f),
                bassBoost = 0.26f, clarity = 0.0f, width = 0.58f, surround = 0.35f,
                reverb = 0.26f, reverbSize = 0.68f, reverbDamp = 0.72f,
                compressor = 0.46f, loudness = 0.10f, warmth = 0.12f, gainDb = 3.4f
            )
        ),
        SoundPreset(
            id = "surround360",
            name = "360环绕",
            subtitle = "声场向两侧自然展开，像坐在乐队中间",
            group = PresetGroup.FEATURED,
            icon = "surround",
            tint = 0xFF7AD7FF,
            params = EffectParams(
                enabled = true, presetId = "surround360",
                eqGains = eq(0.5f, 0.5f, 0f, 0f, 0f, 0.5f, 1f, 1f, 0.5f, 0.5f),
                bassBoost = 0.10f, clarity = 0.06f, width = 0.80f, surround = 0.85f,
                reverb = 0.02f, reverbSize = 0.40f, reverbDamp = 0.50f,
                compressor = 0.06f, loudness = 0.08f
            )
        ),
        SoundPreset(
            id = "superbass",
            name = "超重低音",
            subtitle = "厚实有弹性的下潜，鼓点更有分量",
            group = PresetGroup.FEATURED,
            icon = "bass",
            tint = 0xFFFF8A5B,
            params = EffectParams(
                enabled = true, presetId = "superbass",
                eqGains = eq(4.5f, 5f, 3.5f, 1.5f, 0f, -1f, -0.5f, 0f, 0.5f, 0f),
                bassBoost = 1.0f, clarity = 0.0f, width = -0.05f, surround = 0.0f,
                reverb = 0.0f, compressor = 0.45f, loudness = 0.12f,
                warmth = 0.12f, gainDb = -2f
            )
        ),
        SoundPreset(
            id = "clearvocal",
            name = "清澈人声",
            subtitle = "人声更靠前、更干净，像在耳边轻唱",
            group = PresetGroup.FEATURED,
            icon = "vocal",
            tint = 0xFFFFD36E,
            params = EffectParams(
                enabled = true, presetId = "clearvocal",
                eqGains = eq(-3f, -2.5f, -1.5f, -0.5f, 1f, 2f, 3f, 2.5f, 1f, 0f),
                bassBoost = 0.0f, clarity = 0.95f, width = -0.35f, surround = 0.0f,
                reverb = 0.02f, reverbSize = 0.35f, reverbDamp = 0.55f,
                compressor = 0.22f, loudness = 0.15f, gainDb = -0.5f
            )
        ),
        SoundPreset(
            id = "spatial3d",
            name = "3D音效",
            subtitle = "适度的空间包围与残响，现场感更立体",
            group = PresetGroup.FEATURED,
            icon = "spatial",
            tint = 0xFFB79CFF,
            params = EffectParams(
                enabled = true, presetId = "spatial3d",
                eqGains = eq(1f, 1f, 0.5f, 0f, 0f, 0f, 0.5f, 1.5f, 2f, 1.5f),
                bassBoost = 0.12f, clarity = 0.12f, width = 0.45f, surround = 0.55f,
                reverb = 0.26f, reverbSize = 0.78f, reverbDamp = 0.35f,
                compressor = 0.08f, loudness = 0.08f
            )
        ),
        SoundPreset(
            id = "hifilive",
            name = "HiFi现场",
            subtitle = "轻微厅堂残响与通透高频，耐听不刺耳",
            group = PresetGroup.FEATURED,
            icon = "live",
            tint = 0xFF8FE3C0,
            params = EffectParams(
                enabled = true, presetId = "hifilive",
                eqGains = eq(0.5f, 0.5f, 0f, 0f, 0f, 0f, 0.5f, 1f, 1.5f, 1.5f),
                bassBoost = 0.12f, clarity = 0.22f, width = 0.20f, surround = 0.12f,
                reverb = 0.12f, reverbSize = 0.60f, reverbDamp = 0.50f,
                compressor = 0.15f, loudness = 0.12f
            )
        ),
        SoundPreset(
            id = "edm",
            name = "动感电音",
            subtitle = "强化节奏与律动，低频更有冲击力",
            group = PresetGroup.STYLE,
            icon = "edm",
            tint = 0xFF6EE7F5,
            params = EffectParams(
                enabled = true, presetId = "edm",
                eqGains = eq(3.5f, 3.5f, 1.5f, -0.5f, -1f, -0.5f, 1f, 2.5f, 3f, 3f),
                bassBoost = 0.65f, clarity = 0.12f, width = 0.15f, surround = 0.15f,
                reverb = 0.05f, reverbSize = 0.40f, reverbDamp = 0.45f,
                compressor = 0.55f, loudness = 0.15f, gainDb = -1.2f
            )
        ),
        SoundPreset(
            id = "rocklive",
            name = "摇滚现场",
            subtitle = "吉他更抓耳、鼓组更有冲击，像站在舞台前",
            group = PresetGroup.STYLE,
            icon = "rock",
            tint = 0xFFFF7D7D,
            params = EffectParams(
                enabled = true, presetId = "rocklive",
                eqGains = eq(2.5f, 2f, 1.5f, 1f, 0.5f, 0f, 1.5f, 2.5f, 3f, 2f),
                bassBoost = 0.28f, clarity = 0.25f, width = 0.12f, surround = 0.12f,
                reverb = 0.10f, reverbSize = 0.55f, reverbDamp = 0.42f,
                compressor = 0.42f, warmth = 0.22f, gainDb = -1.2f
            )
        ),
        SoundPreset(
            id = "prado",
            name = "老霸道 CD",
            subtitle = "洪厚低音在前，人声退后半步、温暖不抢耳，像老款霸道里放 CD",
            group = PresetGroup.STYLE,
            icon = "retro",
            tint = 0xFFD9A96B,
            params = EffectParams(
                enabled = true, presetId = "prado",
                eqGains = eq(4.5f, 5.5f, 4.5f, 2.5f, -2.5f, -5f, -5.5f, -4.5f, -1.5f, -0.5f),
                bassBoost = 0.90f, clarity = 0f, width = 0.10f, surround = 0.15f,
                reverb = 0.06f, reverbSize = 0.34f, reverbDamp = 0.68f,
                compressor = 0.30f, loudness = 0.65f, warmth = 0.45f, gainDb = -1.8f
            )
        ),
        SoundPreset(
            id = "prado_thick",
            name = "霸道·厚声",
            subtitle = "中频更厚更实，人声靠木质箱体的暖，不比谁亮",
            group = PresetGroup.STYLE,
            icon = "retro",
            tint = 0xFFCBA36A,
            params = EffectParams(
                enabled = true, presetId = "prado_thick",
                eqGains = eq(4.5f, 5.5f, 4.5f, 3.5f, 2f, -1f, -3.5f, -5f, -3.5f, -2.5f),
                bassBoost = 0.90f, clarity = 0.0f, width = 0.10f, surround = 0.15f,
                reverb = 0.05f, reverbSize = 0.32f, reverbDamp = 0.72f,
                compressor = 0.32f, loudness = 0.65f, warmth = 0.32f, gainDb = -1.8f
            )
        ),
        SoundPreset(
            id = "prado_sweet",
            name = "霸道·暗甜",
            subtitle = "高频一路滚降，人声糊在低音里，像隔着老喇叭听",
            group = PresetGroup.STYLE,
            icon = "retro",
            tint = 0xFFB9925E,
            params = EffectParams(
                enabled = true, presetId = "prado_sweet",
                eqGains = eq(4f, 5f, 4.5f, 3f, 1.5f, -2f, -4f, -5.5f, -5.5f, -6f),
                bassBoost = 0.88f, clarity = 0.0f, width = 0.12f, surround = 0.15f,
                reverb = 0.07f, reverbSize = 0.35f, reverbDamp = 0.75f,
                compressor = 0.30f, loudness = 0.68f, warmth = 0.45f, gainDb = -1.6f
            )
        ),
        SoundPreset(
            id = "retro",
            name = "复古唱片",
            subtitle = "温暖的中频与柔和滚降，像午后的一杯茶",
            group = PresetGroup.STYLE,
            icon = "retro",
            tint = 0xFFE0B084,
            params = EffectParams(
                enabled = true, presetId = "retro",
                eqGains = eq(1.5f, 2.5f, 2f, 1.5f, 0.5f, 0f, -2f, -4f, -6f, -7f),
                bassBoost = 0.25f, clarity = 0.0f, warmth = 0.85f,
                reverb = 0.04f, reverbSize = 0.30f, reverbDamp = 0.80f,
                compressor = 0.35f, loudness = 0.10f, gainDb = -0.5f
            )
        ),
        SoundPreset(
            id = "folk",
            name = "民谣原声",
            subtitle = "温暖自然，突出木吉他与细腻嗓音",
            group = PresetGroup.STYLE,
            icon = "folk",
            tint = 0xFFD8C38A,
            params = EffectParams(
                enabled = true, presetId = "folk",
                eqGains = eq(0f, 0.5f, 0.5f, 0f, 0.5f, 1f, 1.5f, 1.5f, 1f, 0.5f),
                bassBoost = 0.05f, clarity = 0.42f, warmth = 0.18f, width = -0.05f,
                reverb = 0.04f, reverbSize = 0.28f, reverbDamp = 0.72f,
                compressor = 0.05f, loudness = 0.10f
            )
        ),
        SoundPreset(
            id = "cinema",
            name = "影院环绕",
            subtitle = "宽阔声场与厚重低频，像坐在影院后排",
            group = PresetGroup.STYLE,
            icon = "cinema",
            tint = 0xFF9FB4FF,
            params = EffectParams(
                enabled = true, presetId = "cinema",
                eqGains = eq(3f, 3.5f, 2f, 0.5f, 0f, 0.5f, 1f, 0.5f, 0f, -1.5f),
                bassBoost = 0.60f, clarity = 0.08f, width = 0.60f, surround = 0.60f,
                reverb = 0.30f, reverbSize = 0.90f, reverbDamp = 0.38f,
                compressor = 0.45f, loudness = 0.10f, gainDb = -2.2f
            )
        ),
        SoundPreset(
            id = "night",
            name = "夜间聆听",
            subtitle = "压低动态、柔化高频，小音量也清晰不吵",
            group = PresetGroup.STYLE,
            icon = "night",
            tint = 0xFF92A8C8,
            params = EffectParams(
                enabled = true, presetId = "night",
                eqGains = eq(-2f, -1.5f, 0f, 0.5f, 0.5f, 0.5f, 0f, -1f, -2f, -3f),
                bassBoost = 0.08f, clarity = 0.05f, warmth = 0.12f, width = 0.0f,
                reverb = 0.03f, reverbSize = 0.35f, reverbDamp = 0.70f,
                compressor = 0.75f, loudness = 0.85f, gainDb = -1f
            )
        ),
        SoundPreset(
            id = "ferrari",
            name = "法拉利音效",
            subtitle = "V12 般的明亮爆发力，中高频锐利、鼓点干脆利落",
            group = PresetGroup.CAR,
            icon = "car_speed",
            tint = 0xFFFF5A4E,
            params = EffectParams(
                enabled = true, presetId = "ferrari",
                eqGains = eq(2f, 2.5f, 1.5f, 0.5f, 0f, 1f, 2f, 3f, 3.5f, 3f),
                bassBoost = 0.35f, clarity = 0.38f, width = 0.28f, surround = 0.18f,
                reverb = 0.05f, reverbSize = 0.35f, reverbDamp = 0.45f,
                compressor = 0.50f, loudness = 0.15f, warmth = 0.08f, gainDb = -1.4f
            )
        ),
        SoundPreset(
            id = "rollsroyce",
            name = "劳斯莱斯音效",
            subtitle = "极致顺滑安静，低频深而干净，高频丝滑不刺",
            group = PresetGroup.CAR,
            icon = "car_luxury",
            tint = 0xFFD9CBB3,
            params = EffectParams(
                enabled = true, presetId = "rollsroyce",
                eqGains = eq(1.5f, 2.5f, 2f, 1f, 0f, 0f, 0.5f, 0.5f, 0.5f, 0.5f),
                bassBoost = 0.38f, clarity = 0.16f, width = 0.32f, surround = 0.12f,
                reverb = 0.08f, reverbSize = 0.46f, reverbDamp = 0.55f,
                compressor = 0.12f, loudness = 0.22f, warmth = 0.26f, gainDb = -0.8f
            )
        ),
        SoundPreset(
            id = "lamborghini",
            name = "兰博基尼音效",
            subtitle = "硬朗凶猛，超低频轰鸣、中频凹陷，攻击性十足",
            group = PresetGroup.CAR,
            icon = "car_beast",
            tint = 0xFFFFC24B,
            params = EffectParams(
                enabled = true, presetId = "lamborghini",
                eqGains = eq(4f, 4.5f, 3f, 0.5f, -1.5f, -1f, 0.5f, 1.5f, 2f, 1.5f),
                bassBoost = 0.70f, clarity = 0.10f, width = 0.35f, surround = 0.25f,
                reverb = 0.06f, reverbSize = 0.40f, reverbDamp = 0.45f,
                compressor = 0.45f, loudness = 0.15f, warmth = 0.15f, gainDb = -1.8f
            )
        ),
        SoundPreset(
            id = "porsche",
            name = "保时捷音效",
            subtitle = "精准中性偏亮，低频紧致收放快，细节分明",
            group = PresetGroup.CAR,
            icon = "car_precise",
            tint = 0xFF9FD3FF,
            params = EffectParams(
                enabled = true, presetId = "porsche",
                eqGains = eq(1.5f, 2f, 1f, 0f, -0.5f, 0f, 1f, 2f, 2.5f, 2f),
                bassBoost = 0.30f, clarity = 0.30f, width = 0.18f, surround = 0.10f,
                reverb = 0.04f, reverbSize = 0.35f, reverbDamp = 0.55f,
                compressor = 0.30f, loudness = 0.15f, warmth = 0.05f, gainDb = -1f
            )
        ),
        SoundPreset(
            id = "benz",
            name = "奔驰音效",
            subtitle = "均衡豪华，暖中频、厚而不轰的低频，长途耐听",
            group = PresetGroup.CAR,
            icon = "car_comfort",
            tint = 0xFFA8B6C8,
            params = EffectParams(
                enabled = true, presetId = "benz",
                eqGains = eq(2f, 3f, 2.5f, 1.5f, 0.5f, 0f, 0.5f, 0.5f, 0.5f, 0f),
                bassBoost = 0.45f, clarity = 0.15f, width = 0.22f, surround = 0.12f,
                reverb = 0.06f, reverbSize = 0.42f, reverbDamp = 0.60f,
                compressor = 0.22f, loudness = 0.30f, warmth = 0.30f, gainDb = -1.2f
            )
        ),
        SoundPreset(
            id = "maybach",
            name = "迈巴赫音效",
            subtitle = "极静深海感，低频深而松弛、高频被压得极顺，像坐在后排",
            group = PresetGroup.CAR,
            icon = "car_quiet",
            tint = 0xFFB8C4D6,
            params = EffectParams(
                enabled = true, presetId = "maybach",
                eqGains = eq(3.5f, 4f, 2.5f, 0.5f, -0.5f, -0.5f, 0f, 0.5f, 0.5f, 0f),
                bassBoost = 0.55f, clarity = 0.10f, width = 0.26f, surround = 0.14f,
                reverb = 0.14f, reverbSize = 0.58f, reverbDamp = 0.62f,
                compressor = 0.10f, loudness = 0.35f, warmth = 0.30f, gainDb = -1.6f
            )
        ),
        SoundPreset(
            id = "bentley",
            name = "宾利音效",
            subtitle = "暖厚人声，中频饱满靠前，低频松软不压嗓",
            group = PresetGroup.CAR,
            icon = "car_warm",
            tint = 0xFFC7A98B,
            params = EffectParams(
                enabled = true, presetId = "bentley",
                eqGains = eq(2f, 2.5f, 3f, 3f, 2f, 0.5f, 0f, 0.5f, 1f, 1f),
                bassBoost = 0.40f, clarity = 0.22f, width = 0.20f, surround = 0.10f,
                reverb = 0.07f, reverbSize = 0.44f, reverbDamp = 0.58f,
                compressor = 0.25f, loudness = 0.25f, warmth = 0.35f, gainDb = -1f
            )
        ),
        SoundPreset(
            id = "bmwm",
            name = "宝马M音效",
            subtitle = "紧致凌厉，中高频刀片般锋利、低频短促有力",
            group = PresetGroup.CAR,
            icon = "car_sharp",
            tint = 0xFF6FB4FF,
            params = EffectParams(
                enabled = true, presetId = "bmwm",
                eqGains = eq(2.5f, 3f, 2f, 0.5f, -0.5f, 0f, 1.5f, 2.5f, 3f, 2.5f),
                bassBoost = 0.45f, clarity = 0.40f, width = 0.15f, surround = 0.08f,
                reverb = 0.03f, reverbSize = 0.34f, reverbDamp = 0.55f,
                compressor = 0.55f, loudness = 0.12f, warmth = 0.05f, gainDb = -1.4f
            )
        ),
        SoundPreset(
            id = "tesla",
            name = "特斯拉音效",
            subtitle = "干净冷调电子感，低频干净利落、声场开阔无染色",
            group = PresetGroup.CAR,
            icon = "car_ev",
            tint = 0xFF7FE3D0,
            params = EffectParams(
                enabled = true, presetId = "tesla",
                eqGains = eq(1f, 1.5f, 0.5f, 0f, -1f, -1f, 0f, 1.5f, 2.5f, 2f),
                bassBoost = 0.25f, clarity = 0.45f, width = 0.30f, surround = 0.22f,
                reverb = 0.05f, reverbSize = 0.38f, reverbDamp = 0.65f,
                compressor = 0.35f, loudness = 0.10f, warmth = 0f, gainDb = -1f
            )
        )
    )

    private val soundMap = soundPresets.associateBy { it.id }
    private val eqMap = eqPresets.associateBy { it.id }

    fun soundById(id: String): SoundPreset? = soundMap[id]

    fun eqById(id: String): EqPreset? = eqMap[id]

    const val DEFAULT_PRESET_ID = "spatial3d"

    data class SavedEffectResolution(
        val masterEnabled: Boolean,
        val presetId: String,
        val eqPresetId: String,
        val current: EffectParams,
        val custom: EffectParams,
        val changed: Boolean
    )

    private fun eqIdFor(gains: List<Float>): String =
        eqPresets.firstOrNull { p -> p.gains.size == gains.size && p.gains.zip(gains).all { (a, b) -> kotlin.math.abs(a - b) < 0.06f } }?.id ?: ID_CUSTOM

    /**
     * 启动自检：修正旧版本/降级/损坏存档导致的音效失效。
     * - 全新安装（从没存过音效状态）：默认开启「3D 音效」；
     * - 已保存预设：一律按当前安装版本的预设参数重建 current，避免跨版本残留旧参数或 enabled 不一致；
     * - 预设 id 无效，或总开关开着却停在原声：回退到「3D 音效」并开启；
     * - 用户主动关掉总开关：尊重关闭状态，但预设参数同样按当前版本校正。
     */
    fun resolveSavedEffect(
        hasSaved: Boolean,
        masterEnabled: Boolean,
        presetId: String,
        eqPresetId: String,
        custom: EffectParams,
        storedCurrent: EffectParams
    ): SavedEffectResolution {
        val fallback = soundById(DEFAULT_PRESET_ID)!!
        if (!hasSaved) {
            val p = fallback.params.copy(enabled = true, presetId = fallback.id)
            return SavedEffectResolution(true, fallback.id, eqIdFor(p.eqGains), p, custom, true)
        }
        val validSound = soundById(presetId)
        if (masterEnabled) {
            val resolvedPreset: String
            val canonical: EffectParams
            when {
                validSound != null -> { resolvedPreset = validSound.id; canonical = validSound.params.copy(enabled = true, presetId = validSound.id) }
                presetId == ID_CUSTOM -> { resolvedPreset = ID_CUSTOM; canonical = custom.copy(enabled = true, presetId = ID_CUSTOM) }
                else -> { resolvedPreset = fallback.id; canonical = fallback.params.copy(enabled = true, presetId = fallback.id) }
            }
            return SavedEffectResolution(
                true, resolvedPreset, eqIdFor(canonical.eqGains), canonical, custom,
                changed = storedCurrent != canonical || presetId != resolvedPreset || eqPresetId != eqIdFor(canonical.eqGains)
            )
        }
        val resolvedPreset: String
        val canonical: EffectParams
        when {
            validSound != null -> { resolvedPreset = validSound.id; canonical = validSound.params.copy(enabled = false, presetId = validSound.id) }
            presetId == ID_CUSTOM -> { resolvedPreset = ID_CUSTOM; canonical = custom.copy(enabled = false, presetId = ID_CUSTOM) }
            presetId == ID_FLAT -> { resolvedPreset = ID_FLAT; canonical = storedCurrent.copy(enabled = false, presetId = ID_FLAT) }
            else -> { resolvedPreset = fallback.id; canonical = fallback.params.copy(enabled = false, presetId = fallback.id) }
        }
        return SavedEffectResolution(
            false, resolvedPreset, eqIdFor(canonical.eqGains), canonical, custom,
            changed = storedCurrent != canonical || presetId != resolvedPreset
        )
    }

    val customDefaultParams: EffectParams = EffectParams(
        enabled = true,
        presetId = ID_CUSTOM,
        eqGains = EffectParams.ZERO_EQ,
        bassBoost = 0.20f,
        clarity = 0.20f,
        width = 0.10f,
        surround = 0.05f,
        reverb = 0.03f,
        reverbSize = 0.50f,
        reverbDamp = 0.55f,
        compressor = 0.15f,
        loudness = 0.15f,
        warmth = 0f,
        gainDb = 0f
    )
}
