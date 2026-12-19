package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell

/**
 * 逐字扫描进度。
 *
 * 来源：`TaskbarLyrics.Core/Services.LyricSyncService.cs` 的
 * `CalculateWordScanProgress`，外加 `Web/Lyrics/style.css` 里那条
 * `.line.word-scan-smoothing { transition: --word-scan-progress 90ms linear }`。
 *
 * 原版的进度是**两层**平滑，缺一层就会退化成「一次亮一个字」：
 *
 * 1. **字内部连续插值**。进度不是「这个字唱完没」这种布尔量，
 *    而是按**字符数**连续推进的浮点比例——一个字唱到一半，进度就走完这个字的一半。
 *    原版自己的测试 `GetDisplayFrameAsyncCalculatesContinuousWordScanProgress...`
 *    就把这条钉死了：8 字符的 `"Hi there"`，第一个 segment（0~1s，`"Hi"`）
 *    唱到 500ms 时进度是 `1/8`，不是 0。
 * 2. **90ms 线性追赶**。即便源头连续，宿主推送进度的时刻也可能很稀疏
 *    （SPW 的 `onPositionUpdated` 每秒才一次，中间靠外推，每次回调都会校正一次跳变）。
 *    原版用 CSS transition 把每次跳变摊到 90ms 内，这里用 [ScanSmoother] 等价实现。
 */
object WordScan {

    /** 原版 `.line.word-scan-smoothing`： `--word-scan-progress 90ms linear`。 */
    const val SMOOTH_MS = 60L

    /**
     * 「连续推进」的速率上限（进度 / 毫秒）。
     *
     * 低于它说明只是正常的逐帧播放推进（2 秒一句 ≈ 0.0005/ms；约 170ms 以上的句子都低于它），此时直接跟随目标，
     * **不**启动 60ms 追赶——否则每帧都从当前值重新起算 60ms，稳态会一直慢 ~43ms
     * （而且帧率越高滞后越大）。只有速率超过它（宿主位置校正的跳变、拖进度条等）才平滑。
     */
    const val MAX_SMOOTH_RATE = 0.006

    /**
     * 原版 `setLineWordScanProgress` 里 `isContinuousProgress` 的上界：
     * 一次**前进**超过这个比例就不做平滑，直接跳。
     * 换行、切歌、拖拽进度条都属于这种情况——平滑它们只会看出「拖泥带水」。
     */
    const val MAX_SMOOTH_STEP = 0.35

    /** 同上，倒退的容差。倒退只可能是换了行或者 seek 回去，同样不该平滑。 */
    const val BACKWARD_TOLERANCE = 0.02

    /**
     * 扫描进度（0~1，相对**整行文本**），没有字级数据时返回 null。
     *
     * 算法逐条照抄原版，包括那几个看起来啰嗦但各有用处的分支：
     * - 按字符数而不是像素宽度计权（英文/数字下两者差别很明显）；
     * - `indexOf` 从 `searchIndex` 之后开始找，找不到就退到 `searchIndex`；
     *   ——这一步决定了 `"Hi there"` 里第二个字的基数是 3 而不是 2（要算上空格）；
     * - 时长为 0 的字（纯标点、拖尾）直接整段计入，不参与插值；
     * - 走完最后一个字之后一律返回 1，避免末尾留下一点永远填不满的残渣。
     *
     * @param displayText 实际显示出来的文本（可能被省略号截断过）
     */
    fun progress(frame: LyricsFrame, displayText: String): Double? =
        progress(frame.cells, displayText, frame.positionMs, frame.lineStartMs)

    /**
     * 同上，但直接给 cells 与时间——罗马音行要按自己的文本和单元格算进度。
     */
    fun progress(
        cells: List<LyricCell>,
        displayText: String,
        positionMs: Long,
        lineStartMs: Long
    ): Double? {
        if (cells.isEmpty()) {
            return null
        }

        val elapsed = positionMs - lineStartMs
        val length = displayText.length
        var scanned = 0.0
        var searchIndex = 0
        var hasUsableCell = false
        var lastUsableEnd = 0L

        for (cell in cells) {
            val text = cell.text
            if (text.isEmpty()) {
                continue
            }
            var cellLength = text.length
            var cellIndex = displayText.indexOf(text, searchIndex)
            if (cellIndex < 0) {
                cellIndex = minOf(searchIndex, length)
            }
            cellLength = minOf(cellLength, length - cellIndex)
            if (cellLength <= 0) {
                continue
            }

            hasUsableCell = true
            val offset = cell.startMs - lineStartMs
            val duration = cell.endMs - cell.startMs
            lastUsableEnd = offset + if (duration > 0) duration else 0

            if (elapsed <= offset) {
                break
            }
            if (duration <= 0) {
                scanned = (cellIndex + cellLength).toDouble()
                searchIndex = cellIndex + cellLength
                continue
            }

            val cellProgress = ((elapsed - offset).toDouble() / duration.toDouble())
                .coerceIn(0.0, 1.0)
            scanned = cellIndex + cellLength * cellProgress
            if (cellProgress < 1.0) {
                break
            }
            searchIndex = cellIndex + cellLength
        }

        if (!hasUsableCell) {
            return null
        }
        if (scanned >= searchIndex && searchIndex > 0 && elapsed >= lastUsableEnd) {
            return 1.0
        }
        return (scanned / maxOf(1, length)).coerceIn(0.0, 1.0)
    }
}

/**
 * 90ms 线性追赶器，等价物是原版的 CSS transition。
 *
 * CSS transition 的语义是：目标值一变，就从**当前 computed value** 起，
 * 用指定时长线性走到新值；中途再变，就从当时的实际值重新起算。
 * 这里是同一套：每次 [retarget] 都以 [level] 的当前值作为新起点，
 * 而不是从上一个目标值——否则连续推进时会一点点累积滞后。
 *
 * 什么时候**不**平滑由 [retarget] 自己判断（见 [WordScan.MAX_SMOOTH_STEP]），
 * 调用方不用操心；但「这一行根本不做扫描」得调用方调 [reset] 告知，
 * 否则下一行的进度会从上一个值追过去，看着像扫描头自己滑了一整行。
 */
class ScanSmoother(private val durationMs: Long = WordScan.SMOOTH_MS) {

    /** -1 表示还没有任何目标，第一次必然是硬切。 */
    private var target = -1.0

    /**
     * 正在追赶一次跳变（宿主位置校正/回退）。
     *
     * 连续推进时 [catchingUp] = false，[level] 直接返回目标（无滞后）；
     * 跳变时用 `target − smoothingError × (1 − t)` 在 [durationMs] 内把偏移衰减到 0，
     * 同时目标仍可继续随播放前进——这样跳变被平滑，但不会重新引入每帧追赶的稳态滞后。
     */
    private var catchingUp = false
    private var smoothingStartNanos = 0L
    private var smoothingError = 0.0

    /** 最近一次 retarget 的时刻（用于估算目标变化速率，判断是不是跳变）。 */
    private var lastRetargetNanos = 0L

    /** 最近一次「进入长音单元」的单元起始时间；变化时直接硬切。 */
    private var lastLongStartMs = Long.MIN_VALUE

    /** 当前应当画出来的进度。 */
    fun level(nowNanos: Long = System.nanoTime()): Double {
        if (!catchingUp) return target
        val t = ((nowNanos - smoothingStartNanos) / 1_000_000.0 /
            durationMs.toDouble()).coerceIn(0.0, 1.0)
        return target - smoothingError * (1.0 - t)
    }

    /**
     * 设新目标。对相同目标幂等。
     *
     * @param nowNanos 当前时刻；渲染循环里一帧只取一次，避免同一帧内算出两个进度
     */
    fun retarget(
        to: Double,
        nowNanos: Long = System.nanoTime(),
        longNoteStartMs: Long? = null
    ) {
        // 进入长音单元：强调层开始发光，此时扫描必须已经在单元边界上。
        if (longNoteStartMs != null && longNoteStartMs != lastLongStartMs) {
            lastLongStartMs = longNoteStartMs
            hardSet(to, nowNanos)
            return
        }
        if (longNoteStartMs == null) {
            lastLongStartMs = Long.MIN_VALUE
        }
        val previous = target
        if (previous >= 0 && kotlin.math.abs(to - previous) < 1e-9) {
            return
        }
        val dtMs = if (lastRetargetNanos == 0L) 0.0 else (nowNanos - lastRetargetNanos) / 1_000_000.0
        lastRetargetNanos = nowNanos
        val current = level(nowNanos)
        val backward = previous >= 0 && to < previous
        // 正常播放的推进速率很慢（一帧只走百分之几），不应被平滑；超过这个速率的是跳变
        val forwardJump = !backward &&
            (dtMs <= 0.0 || (to - previous) / dtMs > WordScan.MAX_SMOOTH_RATE)
        val continuous = previous >= 0 &&
            to >= previous - WordScan.BACKWARD_TOLERANCE - 1e-9 &&
            to - previous <= WordScan.MAX_SMOOTH_STEP

        if (catchingUp) {
            val deadline = smoothingStartNanos + durationMs * 1_000_000L
            if (nowNanos >= deadline || to <= 0.0 || to >= 1.0 || !continuous) {
                // 追赶时间到 / 到了首尾 / 数据源断开：直接对齐
                hardSet(to, nowNanos)
                return
            }
            if (backward || forwardJump) {
                // 追赶期间又出现新的跳变：从当前输出重新起算
                startCatch(to, current, nowNanos)
                return
            }
            // 正常推进：目标前移，保持原来的衰减时间线（不重置，否则永远追不完）
            target = to
            return
        }

        val smooth = continuous && to > 0.0 && to < 1.0 && (backward || forwardJump)
        if (smooth) {
            startCatch(to, current, nowNanos)
        } else {
            hardSet(to, nowNanos)
        }
    }

    private fun startCatch(to: Double, current: Double, nowNanos: Long) {
        target = to
        smoothingError = to - current
        smoothingStartNanos = nowNanos
        catchingUp = true
    }

    private fun hardSet(to: Double, nowNanos: Long) {
        target = to
        catchingUp = false
        smoothingError = 0.0
        smoothingStartNanos = nowNanos
    }

    /** 这一行不做扫描：清掉状态，下次从头硬切。 */
    fun reset() {
        target = -1.0
        catchingUp = false
        smoothingError = 0.0
        smoothingStartNanos = 0L
        lastRetargetNanos = 0L
        lastLongStartMs = Long.MIN_VALUE
    }
}
