package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.math.floor

/** 行宽适配的纯函数（从渲染循环里独立出来，便于回归测试）。 */
internal object RowFit {

    /**
     * 一行可用的像素宽度。
     *
     * 右边界常常是 `textLeft + blockW` 这样由浮点坐标算出来的值：即使本意是
     * 「刚好等于 stringWidth」，相减后也可能是 379.99999999999994；直接 `toInt()`
     * 会变成 379，于是宽度 380 的整行被判成放不下、平白多出一个省略号。
     *
     * 加 1e-6 的容差消除这种浮点噪声；真实不足 1px 的情况仍按放不下处理。
     */
    fun maxTextWidth(textLeft: Double, textRight: Double): Int =
        floor(textRight - textLeft + 1e-6).toInt()
}

/** 一行罗马音三排布局在文字区里的横向坐标（绝对坐标，px）。 */
internal data class RomajiLineBounds(
    val mainLeft: Double,
    val mainRight: Double,
    val translationLeft: Double?,
    val translationRight: Double?
)

/**
 * 罗马音三排布局的列宽与对齐规划（纯函数）。
 *
 * 左侧「罗马音 / 原文」上下双排、右侧译文单独一排。**把「左侧块 + 间距 + 译文」
 * 当作一个整体按 [TextAlign] 在文字区里对齐**——这样切换文本对齐时原歌词和译文
 * 会一起移动。此前主行块宽恒等于原文宽度，居中/右对齐在主行上退化成了左对齐，
 * 只有右侧译文有可见变化。
 *
 * 一行放不下（左块 + 间距 + 译文 > 可用宽度）时按需截断：译文宽度上限为可用宽度的
 * 一半（但要给左侧至少 24px 空间），主行块宽取 `max(原文, 整行罗马音)` 与剩余宽度的较小者。
 */
internal object RomajiColumns {

    fun layout(
        textLeft: Double,
        textRight: Double,
        gap: Double,
        mainWidth: Double,
        romajiRowWidth: Double,
        translationWidth: Double?,
        align: TextAlign
    ): RomajiLineBounds {
        val avail = textRight - textLeft
        val leftWidth = maxOf(mainWidth, romajiRowWidth)
        val safeGap = gap.coerceIn(0.0, avail * 0.3)

        if (translationWidth == null) {
            val start = alignOffset(avail, leftWidth, align)
            return RomajiLineBounds(
                mainLeft = textLeft + start,
                mainRight = textLeft + start + leftWidth,
                translationLeft = null,
                translationRight = null
            )
        }

        val total = leftWidth + safeGap + translationWidth
        if (total <= avail) {
            // 放得下：整组对齐
            val start = alignOffset(avail, total, align)
            val mainLeft = textLeft + start
            val tLeft = mainLeft + leftWidth + safeGap
            return RomajiLineBounds(
                mainLeft = mainLeft,
                mainRight = mainLeft + leftWidth,
                translationLeft = tLeft,
                translationRight = tLeft + translationWidth
            )
        }

        // 放不下：左侧块先保证，译文占余下宽度并允许省略
        val sideW = (translationWidth + 2.0).coerceAtMost(avail * 0.5).coerceAtLeast(24.0)
        val maxBlock = (avail - sideW - safeGap).coerceAtLeast(24.0)
        val blockW = leftWidth.coerceAtMost(maxBlock).coerceAtLeast(24.0)
        return RomajiLineBounds(
            mainLeft = textLeft,
            mainRight = textLeft + blockW,
            translationLeft = textLeft + blockW + safeGap,
            translationRight = textRight
        )
    }

    private fun alignOffset(avail: Double, content: Double, align: TextAlign): Double =
        when (align) {
            TextAlign.LEFT -> 0.0
            TextAlign.CENTER -> ((avail - content) / 2.0).coerceAtLeast(0.0)
            TextAlign.RIGHT -> (avail - content).coerceAtLeast(0.0)
        }
}
