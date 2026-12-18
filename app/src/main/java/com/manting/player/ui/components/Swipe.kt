package com.manting.player.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/**
 * 整页滑动识别：手指落在页面任意位置都能识别，但**不抢子控件的手势**。
 *
 * - 子控件（进度条、歌词列表、横向胶囊列表）已经消费的事件，这里直接放弃，交给子控件；
 * - 方向未定时先看谁占优：水平占优 → 左右滑；垂直向下占优 → 下拉收起（可选）。
 *   一旦判定就把事件吃掉并回调跟手位移，避免同时触发两个动作。
 *
 * @param onLeft 向左滑（下一首 / 下一个 tab）
 * @param onRight 向右滑（上一首 / 上一个 tab）
 * @param onDown 向下滑（收起播放页），allowDown=false 时不识别
 * @param onDrag 跟手位移回调 (dx, dy)，单位 px，未启用的方向恒为 0
 * @param onSettle 手势结束回调，参数表示这次是否被本手势接管（用于决定回弹动画）
 */
fun Modifier.pageSwipe(
    enabled: Boolean = true,
    allowDown: Boolean = false,
    onLeft: () -> Unit = {},
    onRight: () -> Unit = {},
    onDown: () -> Unit = {},
    onDrag: (Float, Float) -> Unit = { _, _ -> },
    onSettle: (Boolean) -> Unit = {}
): Modifier = this.pointerInput(enabled, allowDown) {
    if (!enabled) return@pointerInput
    val slop = viewConfiguration.touchSlop
    val threshold = size.width * 0.20f
    val downThreshold = size.height * 0.12f

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
        var dx = 0f
        var dy = 0f
        var mode = 0 // 0 未定 / 1 水平 / 2 下拉 / 3 放弃
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (change.isConsumed && mode == 0) mode = 3
            val d = change.positionChange()
            dx += d.x
            dy += d.y
            if (mode == 0) {
                when {
                    abs(dx) > slop && abs(dx) > abs(dy) * 1.1f -> mode = 1
                    allowDown && dy > slop && abs(dy) > abs(dx) * 1.1f -> mode = 2
                    abs(dy) > slop && abs(dy) > abs(dx) * 1.1f -> mode = 3
                }
            }
            if (mode == 1 || mode == 2) {
                change.consume()
                onDrag(if (mode == 1) dx else 0f, if (mode == 2) dy else 0f)
            } else if (mode == 3 && change.isConsumed) {
                // 子控件在滚，彻底退出这次识别
                break
            }
            if (!change.pressed) break
        }

        when {
            mode == 1 && dx <= -threshold -> onLeft()
            mode == 1 && dx >= threshold -> onRight()
            mode == 2 && dy >= downThreshold -> onDown()
        }
        onSettle(mode == 1 || mode == 2)
    }
}

/** 把跟手位移平滑地动画到目标值（用于回弹 / 滑出）。 */
suspend fun animateOffset(
    from: Float,
    to: Float,
    durationMs: Int = 190,
    onUpdate: (Float) -> Unit
) {
    animate(
        initialValue = from,
        targetValue = to,
        animationSpec = tween(durationMs)
    ) { value, _ -> onUpdate(value) }
}