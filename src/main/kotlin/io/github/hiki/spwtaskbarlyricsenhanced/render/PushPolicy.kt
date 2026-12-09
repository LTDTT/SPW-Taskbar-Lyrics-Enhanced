package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 推屏状态机的纯决策逻辑。
 *
 * 最近几轮"推屏丢失 / 抽搐 / 直接切歌"的问题都集中在这些判断上，抽成纯函数后
 * 可以用单元测试覆盖时序场景（宿主切歌快/慢、frame 暂空、连续快速切歌）。
 */
internal object PushPolicy {

    /** 甩动等待阶段的下一步。 */
    enum class NudgeStep {
        /** 继续等新歌到达。 */
        WAIT,

        /** 新歌到了，开始推屏。 */
        START_PUSH,

        /** 没必要再等（超时 / 歌曲没变化 / 画面消失）。 */
        ABORT
    }

    /** 是否可以开始一段新的推屏。 */
    fun canStartPush(
        pendingDir: Int,
        idle: Boolean,
        hasFrame: Boolean,
        windowAlpha: Int
    ): Boolean = pendingDir != 0 && idle && hasFrame && windowAlpha > 0

    /**
     * 甩动阶段每拍调用一次。
     *
     * @param oldKey 起点歌曲 key（手势触发时的歌曲）
     * @param newKey 当前 frame 的歌曲 key（frame 为空时为 null）
     * @param elapsedMs 手势触发以来经过的毫秒
     * @param nudgeMs 甩动时长
     * @param waitTimeoutMs 等新歌的最大时长
     * @param windowAlpha 当前整体透明度（0 = 已淡出）
     */
    fun nudgeStep(
        oldKey: String?,
        newKey: String?,
        elapsedMs: Double,
        nudgeMs: Double,
        waitTimeoutMs: Double,
        windowAlpha: Int
    ): NudgeStep {
        if (windowAlpha <= 0) return NudgeStep.ABORT
        if (oldKey != null && newKey != null && newKey != oldKey) {
            // 等甩动回弹到接近 0 再切推屏，避免位置突跳
            return if (elapsedMs >= nudgeMs - 20.0) NudgeStep.START_PUSH else NudgeStep.WAIT
        }
        // 超时，或排队等待后发现歌曲没变（快速来回切又切回来）
        return if (elapsedMs > waitTimeoutMs || (elapsedMs > nudgeMs + 900.0 && newKey == oldKey)) {
            NudgeStep.ABORT
        } else {
            NudgeStep.WAIT
        }
    }

    /** 推屏进度 0..1。 */
    fun progress(nowNanos: Long, startedNanos: Long, durationMs: Double): Double {
        if (durationMs <= 0.0) return 1.0
        return (((nowNanos - startedNanos) / 1_000_000.0) / durationMs).coerceIn(0.0, 1.0)
    }

    /** 水平手势的样式：上推是垂直手势专属。 */
    fun horizontalStyle(configured: SwipeAnimation): SwipeAnimation =
        if (configured == SwipeAnimation.SLIDE_UP) SwipeAnimation.SLIDE else configured
}
