package io.github.hiki.spwtaskbarlyricsenhanced.render

/** 一次手势解析出的动作与切歌动画参数。 */
internal data class GestureAction(
    val action: ClickAction,
    /** 推屏方向：-1 = 内容左移（下一首），+1 = 内容右移（上一首），0 = 不动画。 */
    val pushDir: Int,
    /** 指定的动画样式；null = 用设置里的左右滑样式。 */
    val style: SwipeAnimation?
)

/**
 * 手势 → 动作映射（纯函数，便于测试）。
 *
 * 水平手势用设置的左右动作与左右滑动画样式；垂直手势固定上推动画。
 * 动作为「不响应」时返回 null，不派发、也不触发推屏。
 */
internal object GestureActionResolver {

    fun horizontal(direction: Int, s: RenderSettings): GestureAction? {
        val action = if (direction > 0) s.swipeRight else s.swipeLeft
        if (action == ClickAction.NONE) return null
        return GestureAction(action, slideDirection(action), null)
    }

    fun vertical(up: Boolean, s: RenderSettings): GestureAction? {
        val action = if (up) s.swipeUp else s.swipeDown
        if (action == ClickAction.NONE) return null
        return GestureAction(action, slideDirection(action), SwipeAnimation.SLIDE_UP)
    }

    fun slideDirection(action: ClickAction): Int = when (action) {
        ClickAction.NEXT -> -1
        ClickAction.PREVIOUS -> 1
        else -> 0
    }
}
