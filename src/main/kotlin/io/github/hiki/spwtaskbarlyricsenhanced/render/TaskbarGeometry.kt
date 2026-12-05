package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 任务栏的方向与厚度判定。
 *
 * 这个插件的整条几何模型是按**水平任务栏**写的：宽度沿 x、高度就是任务栏厚度、
 * 空闲区按图标从左往右扫。把任务栏拖到屏幕左侧或右侧时，原来的实现会算出
 * `缩放 = 高度/48`，而"高度"此时是整块屏幕的高度（比如 1080 → 22.5 倍），
 * 于是创建一个和任务栏一样长、放大 22 倍的窗口——比不显示糟得多。
 *
 * 所以这里先做两个判断：
 * 1. 任务栏是不是水平的；
 * 2. 厚度是否落在合理区间（自动隐藏时可能拿到 0 或异常值）。
 *
 * 纵向任务栏暂时只做"识别 + 明确不画"，不做旋转排版——那套要重写布局、
 * 槽位扫描和推帧旋转，没有真机验证之前不动。
 */
internal enum class TaskbarOrientation {
    HORIZONTAL,
    VERTICAL
}

internal object TaskbarGeometry {

    /** 任务栏厚度低于这个值：多半是自动隐藏后留在屏幕外的残影，不画。 */
    const val MIN_THICKNESS_PX = 8

    /** 厚度高于这个值：不是任务栏（拿错窗口了），不画。 */
    const val MAX_THICKNESS_PX = 256

    /** Win11 任务栏的标准厚度（逻辑像素）：缩放比以它为 1.0。 */
    const val REFERENCE_THICKNESS_PX = 48.0

    fun orientation(widthPx: Int, heightPx: Int): TaskbarOrientation =
        if (widthPx >= heightPx) TaskbarOrientation.HORIZONTAL else TaskbarOrientation.VERTICAL

    /** 厚度 = 短边。水平任务栏是高度，纵向任务栏是宽度。 */
    fun thicknessPx(widthPx: Int, heightPx: Int): Int = minOf(widthPx, heightPx)

    /**
     * 缩放比：按**厚度**算，而不是按高度。
     *
     * 水平任务栏上两者等价；纵向任务栏上按高度算会得到 20 倍以上的荒谬值。
     */
    fun scale(widthPx: Int, heightPx: Int): Double =
        (thicknessPx(widthPx, heightPx) / REFERENCE_THICKNESS_PX).coerceAtLeast(0.5)

    fun isUsableThickness(widthPx: Int, heightPx: Int): Boolean =
        thicknessPx(widthPx, heightPx) in MIN_THICKNESS_PX..MAX_THICKNESS_PX

    /**
     * 当前实现能不能在这块任务栏上画。
     *
     * 纵向任务栏从 v1.4.0 起支持（整幅旋转 90°），所以这里只检查厚度是否合理。
     */
    fun isSupported(widthPx: Int, heightPx: Int): Boolean =
        isUsableThickness(widthPx, heightPx)

    /** 纵向排版时是否顺时针旋转（决定阅读方向）。 */
    fun clockwiseFor(direction: VerticalTextDirection): Boolean =
        direction == VerticalTextDirection.TOP_TO_BOTTOM
}
