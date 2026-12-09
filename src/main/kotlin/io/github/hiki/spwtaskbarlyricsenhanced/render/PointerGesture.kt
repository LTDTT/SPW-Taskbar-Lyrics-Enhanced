package io.github.hiki.spwtaskbarlyricsenhanced.render

/** 一次指针操作的结果。 */
internal sealed interface PointerEvent {
    /** 原地点击（区域为按下时命中的区域）。 */
    data class Click(val region: HitRegion) : PointerEvent

    /** 水平滑动：[direction] +1 = 向右，-1 = 向左。 */
    data class Swipe(val direction: Int) : PointerEvent

    /** 垂直滑动：[direction] +1 = 向下，-1 = 向上。 */
    data class VerticalSwipe(val direction: Int) : PointerEvent
}

/**
 * 鼠标点击 / 滑动手势的状态机（纯逻辑，便于测试）。
 *
 * 一次**点击**必须满足：按下与松开在同一命中区域、按住 ≤ [maxClickHoldMs]、
 * 期间没有明显位移。一次**滑动**必须满足：水平位移 ≥ [swipeThresholdPx]、
 * **按下的位置在歌词区域内**、水平明显大于垂直（1.5 倍）、按住 ≤ [maxSwipeMs]。
 * 滑动一旦成立就不再算点击，
 * 且同一次按下只触发一次。
 *
 * 输入是轮询采样（10ms），所以状态机只看每次采样时的坐标与区域。
 */
internal class PointerGesture(
    private val swipeThresholdPx: Int = 60,
    private val maxClickHoldMs: Long = 1200L,
    private val maxSwipeMs: Long = 900L,
    /**
     * 垂直手势的触发距离。
     *
     * 歌词窗口只有几十像素高，垂直方向用和水平一样的 60px 会显得很迟钝；
     * 调用方按水平阈值的约 45% 传入（夹在 16..48px）。
     */
    private val verticalThresholdPx: Int = swipeThresholdPx
) {
    private var pressed = false
    private var originX = 0
    private var originY = 0
    private var downRegion: HitRegion? = null
    private var downAtMs = 0L
    private var swiped = false
    private var movedTooFar = false

    /** 启动时先对齐按键状态：已经按住的话，这次按下不可信。 */
    fun prime(downNow: Boolean, x: Int = 0, y: Int = 0) {
        pressed = downNow
        originX = x
        originY = y
        downRegion = null
        downAtMs = 0L
        swiped = false
        movedTooFar = false
    }

    fun reset() {
        pressed = false
        downRegion = null
        swiped = false
        movedTooFar = false
    }

    /**
     * 是否已从歌词区域按下并仍在拖动/按住。
     *
     * 垂直拖动时鼠标很快会移出只有几十像素高的歌词窗口；只要手势是从区域里
     * 开始的，就应继续跟踪，不能因为"指针离开窗口"把整个手势复位。
     */
    fun tracking(): Boolean = pressed && downRegion != null

    fun onPoll(
        nowMs: Long,
        down: Boolean,
        x: Int,
        y: Int,
        regionNow: HitRegion?,
        allowClick: Boolean,
        allowSwipe: Boolean
    ): PointerEvent? {
        if (down && !pressed) {
            pressed = true
            originX = x
            originY = y
            downAtMs = nowMs
            downRegion = regionNow
            swiped = false
            movedTooFar = false
            return null
        }
        if (!down) {
            if (!pressed) return null
            pressed = false
            val region = downRegion
            downRegion = null
            val click = if (allowClick && !swiped && !movedTooFar && region != null &&
                region == regionNow && nowMs - downAtMs <= maxClickHoldMs
            ) {
                PointerEvent.Click(region)
            } else {
                null
            }
            swiped = false
            movedTooFar = false
            return click
        }
        // 按住中
        val dx = x - originX
        val dy = y - originY
        if (kotlin.math.abs(dx) > swipeThresholdPx || kotlin.math.abs(dy) > swipeThresholdPx) {
            movedTooFar = true
        }
        if (allowSwipe && !swiped && downRegion != null &&
            nowMs - downAtMs <= maxSwipeMs
        ) {
            val adx = kotlin.math.abs(dx)
            val ady = kotlin.math.abs(dy)
            if (adx >= swipeThresholdPx && adx > ady * 1.5) {
                swiped = true
                return PointerEvent.Swipe(if (dx > 0) 1 else -1)
            }
            if (ady >= verticalThresholdPx && ady > adx * 1.5) {
                // 垂直拖动：向上滑 = 下一首（上推），向下滑 = 上一首
                swiped = true
                return PointerEvent.VerticalSwipe(if (dy > 0) 1 else -1)
            }
        }
        return null
    }
}
