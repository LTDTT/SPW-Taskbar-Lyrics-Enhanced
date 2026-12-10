package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 帧循环里的「是否在动」判断（纯函数）。
 *
 * 任何一个元素在动都不能走静止帧跳过：换句过渡、显隐过渡、推屏、逐字扫描、
 * 频谱、罗马音卡拉 OK 点、painter 内部收敛动画。
 */
internal object AnimationPolicy {

    fun isAnimating(
        transitionActive: Boolean,
        surfaceAnimating: Boolean,
        pushMoving: Boolean,
        wordScanning: Boolean,
        vizEnabled: Boolean,
        romajiOn: Boolean,
        playing: Boolean,
        painterPending: Boolean
    ): Boolean =
        transitionActive ||
            surfaceAnimating ||
            pushMoving ||
            (wordScanning && playing) ||
            (vizEnabled && playing) ||
            (romajiOn && playing) ||
            painterPending
}
