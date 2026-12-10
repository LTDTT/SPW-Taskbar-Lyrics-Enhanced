package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 稳定帧脏区计算（从渲染循环里抽出的纯逻辑）。
 *
 * 文字列按**整列画布高度**取脏区：字形上缘、阴影、强调抬升都可能超出歌词框；
 * 有封面时左侧少留，避免和封面相交导致每帧重画封面。
 */
internal object DirtyRegion {

    fun compute(
        textRect: HitRect?,
        coverRect: HitRect?,
        vizRect: HitRect?,
        textDynamic: Boolean,
        vizDynamic: Boolean,
        canvasWidth: Int,
        canvasHeight: Int,
        layout: Double
    ): HitRect? {
        val rects = ArrayList<HitRect>(2)
        val padX = maxOf(10, (14.0 * layout).toInt())
        if (textDynamic) {
            textRect?.let {
                val leftPad = if (coverRect != null) 4 else padX
                rects += HitRect(it.left - leftPad, 0, it.right + padX, canvasHeight)
            }
        }
        if (vizDynamic) {
            vizRect?.let {
                rects += HitRect(it.left - 6, 0, it.right + 6, canvasHeight)
            }
        }
        if (rects.isEmpty()) return null
        var r = rects[0]
        for (i in 1 until rects.size) r = r.union(rects[i])
        return HitRect(
            r.left.coerceAtLeast(0),
            r.top.coerceAtLeast(0),
            r.right.coerceAtMost(canvasWidth),
            r.bottom.coerceAtMost(canvasHeight)
        )
    }
}
