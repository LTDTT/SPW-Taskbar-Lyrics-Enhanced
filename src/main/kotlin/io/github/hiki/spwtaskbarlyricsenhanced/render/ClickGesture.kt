package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 点击手势状态机（纯逻辑，便于测试）。
 *
 * 一次有效点击必须同时满足：
 * - 按下与松开都落在**同一个**命中区域（拖出去再松手不算）；
 * - 按住时间不超过 [maxHoldMs]（长按多半是拖拽/误触，不当作点击）；
 * - 线程启动前就已经按住的键不算（按下可能发生在窗口显示之前）。
 *
 * 输入是轮询采样，所以状态机只看「按下/松开」两个状态 + 每次采样时的命中区域。
 */
internal class ClickGesture(private val maxHoldMs: Long = 1200L) {

    private var pressed = false
    private var downRegion: HitRegion? = null
    private var downAtMs = 0L

    /** 启动时先对齐一次按键状态：已经按住就当成本次按下不可信。 */
    fun prime(downNow: Boolean) {
        pressed = downNow
        downRegion = null
        downAtMs = 0L
    }

    fun reset() {
        pressed = false
        downRegion = null
        downAtMs = 0L
    }

    /**
     * 喂一次采样，返回本次松开是否构成有效点击（以及落在哪个区域）。
     *
     * @param regionNow 本次采样光标所在的区域（不在任何区域内为 null）
     */
    fun onPoll(nowMs: Long, down: Boolean, regionNow: HitRegion?): HitRegion? {
        if (down && !pressed) {
            pressed = true
            downRegion = regionNow
            downAtMs = nowMs
            return null
        }
        if (!down) {
            val wasPressed = pressed
            pressed = false
            val hit = downRegion
            downRegion = null
            if (!wasPressed || hit == null) return null
            if (hit != regionNow) return null
            if (nowMs - downAtMs > maxHoldMs) return null
            return hit
        }
        return null
    }
}
