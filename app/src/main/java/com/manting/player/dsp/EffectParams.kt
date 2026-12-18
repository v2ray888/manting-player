package com.manting.player.dsp

/**
 * 整套音效链的参数快照。全部为相对量，0 表示不处理。
 * 该对象不可变，DspEngine 通过 @Volatile 引用切换实现无锁更新。
 */
data class EffectParams(
    val enabled: Boolean = false,
    val presetId: String = "flat",
    // 10 段均衡器（31/62/125/250/500/1k/2k/4k/8k/16k Hz），单位 dB，范围 -12..12
    val eqGains: List<Float> = ZERO_EQ,
    // 以下均为 0..1 的强度（gainDb 与 width 除外）
    val bassBoost: Float = 0f,   // 超重低音：低频搁架 + 谐波激励
    val clarity: Float = 0f,     // 清澈人声：中高频凸起 + 去浑浊
    val width: Float = 0f,       // 声场宽度：-1（收窄）.. 0（原始）.. 1（更宽）
    val surround: Float = 0f,    // 3D 环绕：对侧延时串音 + 早期反射
    val reverb: Float = 0f,      // 混响湿声比例 0..1
    val reverbSize: Float = 0.6f,
    val reverbDamp: Float = 0.45f,
    val compressor: Float = 0f,  // 动态压缩 / 响度
    val loudness: Float = 0f,    // 动态等响补偿（小音量时自动补偿低频与高频）
    val warmth: Float = 0f,      // 复古染色：软饱和
    val gainDb: Float = 0f       // 输出增益 -12..12 dB
) {
    companion object {
        val ZERO_EQ: List<Float> = List(EQ_BAND_COUNT) { 0f }
        const val EQ_BAND_COUNT = 10
        val EQ_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        val EQ_LABELS = arrayOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")
    }
}