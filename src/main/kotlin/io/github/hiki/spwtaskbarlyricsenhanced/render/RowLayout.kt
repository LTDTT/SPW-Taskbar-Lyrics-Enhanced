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
     * 罗马音三排布局里主行右边界正是这么算的，表现为「明明还有很大空间，歌词却被省略」。
     *
     * 加 1e-6 的容差消除这种浮点噪声；真实不足 1px 的情况仍按放不下处理。
     */
    fun maxTextWidth(textLeft: Double, textRight: Double): Int =
        floor(textRight - textLeft + 1e-6).toInt()
}

/**
 * 罗马音三排布局的列宽规划（纯函数）。
 *
 * 左侧「罗马音 / 原文」上下双排、右侧译文单独一排。译文宽度上限是可用宽度的
 * 一半（但要给左侧至少 24px 的空间）；主行块宽还要容下整行罗马音，否则在没有
 * 字级单元的纯 LRC 场景里，罗马音行会被主行宽度截断。
 */
internal object RomajiColumns {

    data class Plan(
        /** 主行（及左侧块）宽度，px。 */
        val mainBlockWidth: Double,
        /** 译文左边界相对 textLeft 的偏移，px；null = 不显示译文。 */
        val translationLeft: Double?
    )

    fun plan(
        avail: Double,
        gap: Double,
        mainWidth: Double,
        romajiRowWidth: Double,
        translationWidth: Double?
    ): Plan {
        if (translationWidth == null) return Plan(avail, null)
        val leftWidth = maxOf(mainWidth, romajiRowWidth)
        val safeGap = gap.coerceIn(0.0, avail * 0.3)
        val sideW = (translationWidth + 2.0).coerceAtMost(avail * 0.5).coerceAtLeast(24.0)
        val maxBlock = (avail - sideW - safeGap).coerceAtLeast(24.0)
        val blockW = leftWidth.coerceAtMost(maxBlock).coerceAtLeast(24.0)
        return Plan(blockW, blockW + safeGap)
    }
}
