package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.math.roundToInt

/**
 * 帧循环里的「这一拍画什么」决策（纯函数）。
 *
 * 完全透明且上一拍已推过全透明时直接跳过；否则按是否有当前帧决定
 * 「画当前帧 / 重画最后一帧 / 清空画布」。
 */
internal object VisibilityPolicy {

    enum class PaintMode {
        /** 什么都不用做（全透明且已推过）。 */
        SKIP,

        /** 画当前帧。 */
        FRAME,

        /** 没有当前帧：重画最后一帧内容（淡出期间）。 */
        TAIL,

        /** 没有当前帧也没有 tail：清空画布。 */
        CLEAR
    }

    fun paintMode(
        hasFrame: Boolean,
        fullyHidden: Boolean,
        hiddenPushed: Boolean
    ): PaintMode = when {
        fullyHidden && hiddenPushed -> PaintMode.SKIP
        hasFrame -> PaintMode.FRAME
        else -> PaintMode.TAIL
    }

    /** 整体透明度（0..255）。 */
    fun windowAlpha(level: Double): Int =
        (level * 255.0).roundToInt().coerceIn(0, 255)

    /** 这一拍是否已经完全不可见。 */
    fun fullyHidden(surfaceHidden: Boolean, windowAlpha: Int): Boolean =
        surfaceHidden && windowAlpha == 0
}
