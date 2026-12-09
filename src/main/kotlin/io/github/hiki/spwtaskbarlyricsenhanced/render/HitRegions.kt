package io.github.hiki.spwtaskbarlyricsenhanced.render

/** 窗口内的矩形（画布像素坐标，含左上、不含右下）。 */
internal data class HitRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun contains(x: Int, y: Int): Boolean =
        x >= left && x < right && y >= top && y < bottom

    fun width(): Int = (right - left).coerceAtLeast(0)

    fun height(): Int = (bottom - top).coerceAtLeast(0)

    fun pad(px: Int): HitRect = HitRect(left - px, top - px, right + px, bottom + px)

    fun intersects(other: HitRect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    /** 两个矩形的并集；任一为 null 时返回另一个。 */
    fun union(other: HitRect?): HitRect = if (other == null) {
        this
    } else {
        HitRect(
            minOf(left, other.left), minOf(top, other.top),
            maxOf(right, other.right), maxOf(bottom, other.bottom)
        )
    }
}

/** 点击命中的区域。 */
internal enum class HitRegion { COVER, VIZ, TEXT }

/**
 * 上一帧各区域的位置，供窗口点击回调做命中判定。
 *
 * 只有当帧里真的画了封面/频谱时对应的矩形才存在；顺序即优先级：
 * 封面 > 频谱 > 歌词（区域不重叠，顺序只影响边界像素）。
 */
/** 命中区域 → 用户配置的动作（区域外返回 NONE，不拦截点击）。 */
internal fun clickActionAt(
    regions: HitRegions?,
    x: Int,
    y: Int,
    cover: ClickAction,
    text: ClickAction,
    viz: ClickAction
): ClickAction = when (regions?.regionAt(x, y)) {
    HitRegion.COVER -> cover
    HitRegion.VIZ -> viz
    HitRegion.TEXT -> text
    null -> ClickAction.NONE
}

internal class HitRegions(
    val cover: HitRect?,
    val viz: HitRect?,
    val text: HitRect?
) {
    fun regionAt(x: Int, y: Int): HitRegion? = when {
        cover?.contains(x, y) == true -> HitRegion.COVER
        viz?.contains(x, y) == true -> HitRegion.VIZ
        text?.contains(x, y) == true -> HitRegion.TEXT
        else -> null
    }
}
