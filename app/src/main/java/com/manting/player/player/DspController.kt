package com.manting.player.player

import com.manting.player.dsp.DspEngine
import com.manting.player.dsp.EffectParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 进程级单例：UI 线程与 Media3 音频线程共享同一个 [DspEngine]。
 * UI 通过 [update] 写入不可变参数对象，音频线程在下一帧处理前自动生效。
 */
object DspController {
    val engine = DspEngine()

    private val _params = MutableStateFlow(EffectParams())
    val params: StateFlow<EffectParams> = _params

    fun update(p: EffectParams) {
        _params.value = p
        engine.setParams(p)
        // 双保险：强制音频线程下一次处理时重新应用参数（防止极端情况下引用比较漏掉切换）
        engine.requestReapply()
    }

    fun setSystemVolume(v: Float) = engine.setSystemVolume(v)

    fun setOutputProfile(profile: Int) = engine.setOutputProfile(profile)
}