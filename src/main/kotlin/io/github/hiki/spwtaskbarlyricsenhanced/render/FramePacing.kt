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
