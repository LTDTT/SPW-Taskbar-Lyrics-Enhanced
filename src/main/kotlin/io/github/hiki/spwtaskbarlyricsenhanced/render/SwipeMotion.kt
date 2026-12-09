package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 手势切歌动画的几何参数（纯函数，便于测试）。
 */

/** 甩动反馈：不同样式用不同方向的反馈，只有推屏是水平位移。 */
internal fun swipeFeedbackOffset(
    style: SwipeAnimation,
    pushDir: Int,
    amplitudePx: Double,
    k: Double
): Pair<Double, Double> {
    val a = amplitudePx * k
    return when (style) {
        SwipeAnimation.SLIDE -> pushDir * a to 0.0
        // 下一首（pushDir=-1）内容向上；上一首向下
        SwipeAnimation.SLIDE_UP -> 0.0 to pushDir * a
        // 缩放：不做位移反馈（用缩放脉冲代替，见 applySwipeFeedback）
        SwipeAnimation.ZOOM, SwipeAnimation.FADE -> 0.0 to 0.0
    }
}

/**
 * 水平滑动实际使用的样式：上推是垂直手势专属，旧配置若残留 slide-up，
 * 水平方向退回普通推屏。
 */
internal fun horizontalSwipeStyle(configured: SwipeAnimation): SwipeAnimation =
    if (configured == SwipeAnimation.SLIDE_UP) SwipeAnimation.SLIDE else configured

/** 甩动反馈的缩放脉冲（仅 ZOOM 使用）。 */
internal fun swipeFeedbackScale(style: SwipeAnimation, k: Double): Double =
    if (style == SwipeAnimation.ZOOM) 1.0 - 0.018 * k else 1.0

/**
 * 推屏合成时旧/新两层的位移（相对画布宽高，单位 px）。
 *
 * 上推样式有方向性：切下一首内容向上移出，切上一首向下移出。
 */
internal fun swipeLayerOffsets(
    style: SwipeAnimation,
    pushDir: Int,
    ease: Double,
    width: Double,
    height: Double
): Pair<Pair<Double, Double>, Pair<Double, Double>> {
    return when (style) {
        SwipeAnimation.SLIDE ->
            (pushDir * ease * width to 0.0) to (-pushDir * (1.0 - ease) * width to 0.0)
        SwipeAnimation.SLIDE_UP -> {
            // 下一首（pushDir=-1）：旧层向上滑出、新层从下方进入；上一首相反
            val sign = pushDir.toDouble()
            (0.0 to sign * ease * height) to (0.0 to -sign * (1.0 - ease) * height)
        }
        SwipeAnimation.FADE, SwipeAnimation.ZOOM ->
            (0.0 to 0.0) to (0.0 to 0.0)
    }
}
