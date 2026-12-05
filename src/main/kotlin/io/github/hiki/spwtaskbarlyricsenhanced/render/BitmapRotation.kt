package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 整幅位图旋转 90°（用于纵向任务栏）。
 *
 * 纵向任务栏的厚度只有几十像素、长度却有整屏那么长，横向排版没法直接画进去。
 * 做法是照常按横向画到一块 `长 × 厚` 的画布上，推帧前把它旋转成 `厚 × 长`。
 * 一次旋转约 6 万像素，耗时在 0.1ms 量级，比改一整套纵向排版逻辑便宜得多。
 *
 * 两个方向都能选（对应设置里的「任务栏在侧边时歌词方向」）：
 * - 顺时针：源码的左端转到目标的上端，读完是「从上往下」；
 * - 逆时针：源码的左端转到目标的下端，读完是「从下往上」。
 */
internal object BitmapRotation {

    /**
     * 把 [src]（[width]×[height]，行优先）旋转 90° 写进 [dst]。
     *
     * [dst] 的尺寸必须是 [height]×[width]（行宽 = [height]），长度不足会抛异常。
     */
    fun rotateInto(
        src: IntArray,
        width: Int,
        height: Int,
        dst: IntArray,
        clockwise: Boolean
    ) {
        require(width > 0 && height > 0) { "尺寸必须为正：${width}x$height" }
        require(src.size >= width * height) { "源数组太小：${src.size} < ${width * height}" }
        require(dst.size >= width * height) { "目标数组太小：${dst.size} < ${width * height}" }

        if (clockwise) {
            // 目标 (x', y') ← 源 (x = y', y = height-1-x')；目标行宽 = height
            for (y in 0 until height) {
                val rowBase = y * width
                val xPrime = height - 1 - y
                for (x in 0 until width) {
                    dst[x * height + xPrime] = src[rowBase + x]
                }
            }
        } else {
            // 目标 (x', y') ← 源 (x = width-1-y', y = x')；目标行宽 = height
            for (y in 0 until height) {
                val rowBase = y * width
                val xPrime = y
                for (x in 0 until width) {
                    dst[(width - 1 - x) * height + xPrime] = src[rowBase + x]
                }
            }
        }
    }

    /** 目标画布的宽高（与源互换）。 */
    fun rotatedWidth(width: Int, height: Int): Int = height

    fun rotatedHeight(width: Int, height: Int): Int = width
}
