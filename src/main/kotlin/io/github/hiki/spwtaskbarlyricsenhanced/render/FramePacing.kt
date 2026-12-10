package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 这一帧是否用 DWM vblank 做节拍（而不是定时器）。
 *
 * 动画统一走 vblank：换句滚动、淡入淡出、手势推屏都跟着合成器拍子走，避免
 * 定时器与 60Hz 刷新拍频。低性能模式要遵守 30fps 封顶、没有 dwmapi 的环境
 * （老系统 / 部分远程桌面）都退回定时器。
 */
internal fun usesVblankPacing(
    animating: Boolean,
    lowPerformance: Boolean,
    dwmAvailable: Boolean
): Boolean = animating && !lowPerformance && dwmAvailable

/** 完全隐藏时的休眠间隔（10Hz 足够发现恢复播放）。 */
internal const val HIDDEN_FRAME_NANOS = 1_000_000_000L / 10

/** 静止但可见时的空闲间隔（30Hz 足够及时响应设置/歌词变化）。 */
internal const val IDLE_FRAME_NANOS = 1_000_000_000L / 30

/**
 * 这一帧到下一帧的等待预算。
 *
 * vblank 节拍下不额外等定时器；动画中按帧率档位；隐藏/静止用长间隔。
 */
internal fun frameBudgetNanos(
    useVblank: Boolean,
    animating: Boolean,
    frameRate: Int,
    hidden: Boolean
): Long = when {
    useVblank -> 0L
    animating -> 1_000_000_000L / frameRate.coerceAtLeast(1)
    hidden -> HIDDEN_FRAME_NANOS
    else -> IDLE_FRAME_NANOS
}
