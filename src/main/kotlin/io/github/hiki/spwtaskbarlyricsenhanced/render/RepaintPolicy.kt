package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 静止帧跳过判断（从帧循环抽出的纯逻辑）。
 *
 * 暂停/静止时整帧重绘 + `UpdateLayeredWindow` 是纯浪费；但「设置变化」「过渡强制帧」
 * 「显隐淡出位移」等任一条件成立时都不能跳过，否则画面会停在半路。
 */
internal object RepaintPolicy {

    fun canSkipFrame(
        forceFullNext: Boolean,
        settingsChanged: Boolean,
        animating: Boolean,
        surfaceAnimating: Boolean,
        fullyHidden: Boolean,
        updateKey: String?,
        lastPushedKey: String?,
        windowAlpha: Int,
        lastPushedAlpha: Int,
        fadeDy: Double,
        lastPushedDy: Double
    ): Boolean =
        !forceFullNext &&
            !settingsChanged &&
            !animating &&
            !surfaceAnimating &&
            !fullyHidden &&
            updateKey != null &&
            updateKey == lastPushedKey &&
            windowAlpha == lastPushedAlpha &&
            kotlin.math.abs(fadeDy - lastPushedDy) < 0.01
}
