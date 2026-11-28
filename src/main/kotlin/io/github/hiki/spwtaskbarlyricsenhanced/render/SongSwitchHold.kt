package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 切歌「接棒」判定。
 *
 * 换歌时新歌的歌词要几十到几百毫秒才就绪。旧行为是这期间把整块歌词区
 * 淡出、空一拍再淡入——观感是「眨眼」。接棒的做法：加载期间把上一帧
 * **冻结住不淡出**，新内容一到就用行切换滚动接上，整个切歌就是一次
 * 流畅的换行动画。
 *
 * 两条保险：
 * 1. 只在「新歌加载中（PENDING）且手里真有上一帧」时接棒；
 * 2. 最长 [MAX_HOLD_MS]——加载卡住时不无限期霸着旧歌词，到点退回
 *    正常的淡出淡入。
 *
 * 暂停不受影响：显隐判定在接棒之前，暂停照样整块淡出。
 */
internal class SongSwitchHold(
    private val maxHoldMs: Long = MAX_HOLD_MS
) {
    private var sinceMs = 0L

    /**
     * @param loading 新歌还在加载（歌词状态 PENDING）
     * @param hasLastContent 手里有可接棒的上一帧
     * @return true 表示这一帧继续画冻结的上一帧
     */
    fun hold(loading: Boolean, hasLastContent: Boolean, nowMs: Long): Boolean {
        if (!loading || !hasLastContent) {
            sinceMs = 0L
            return false
        }
        if (sinceMs == 0L) {
            sinceMs = nowMs
        }
        return nowMs - sinceMs <= maxHoldMs
    }

    /** 真内容到手 / 退出加载：重新计时。 */
    fun reset() {
        sinceMs = 0L
    }

    companion object {
        /** 接棒上限。正常加载远小于此值；到点说明加载卡住了。 */
        const val MAX_HOLD_MS = 1500L
    }
}