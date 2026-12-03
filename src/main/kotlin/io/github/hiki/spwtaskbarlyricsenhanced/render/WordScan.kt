package io.github.hiki.spwtaskbarlyricsenhanced.render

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
    const val SMOOTH_MS = 90L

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
    fun progress(frame: LyricsFrame, displayText: String): Double? {
        val cells = frame.cells
        if (cells.isEmpty()) {
            return null
        }

        val elapsed = frame.positionMs - frame.lineStartMs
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
            val offset = cell.startMs - frame.lineStartMs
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

    /** -1 表示还没有任何目标，第一次必然是硬切（等价于原版 `previousProgress` 为 NaN）。 */
    private var target = -1.0
    private var from = 0.0
    private var startNanos = 0L

    /** 已输出的最大进度（输出端单调的锚）。 */
    private var lastOutput = 0.0

    /** 当前平滑器归属的行（行起点 ms）。换了就硬切。 */
    private var lastLineKey = Long.MIN_VALUE

    /** 当前应当画出来的进度。**输出端也单调**：已画的进度永不回落。 */
    fun level(nowNanos: Long = System.nanoTime()): Double {
        val raw = if (from == target) {
            target
        } else {
            val elapsed = (nowNanos - startNanos) / 1_000_000.0
            val t = (elapsed / durationMs.toDouble()).coerceIn(0.0, 1.0)
            from + (target - from) * t
        }
        // 兜底单调（同一行内）：插值中途改 target、或 from 取了偏低的中间值，
        // 都可能让输出在两帧之间回落——已亮的笔画再暗一下（用户实锤的抽搐形态）。
        // 只允许经 reset()（换行/seek）重新归零。
        if (raw < lastOutput) {
            return lastOutput
        }
        lastOutput = raw
        return raw
    }

    /**
     * 设新目标。对相同目标幂等——不会每帧重启时间线，否则永远追不上。
     *
     * @param nowNanos 当前时刻；渲染循环里一帧只取一次，避免同一帧内算出两个进度
     */
    fun retarget(to: Double, lineKey: Long, nowNanos: Long = System.nanoTime()) {
        // 行身份下沉到平滑器本体：换行必然硬切。
        // 过去的做法是在调用方比对 (起点,文本)，但离场行/提升行不同路径会用
        // 不同帧调用，状态互相污染——离场行的 1.0 会把 lastOutput 顶死，
        // 新行被单调拦截卡在 1.0，整行全亮。key 内置后每行独立、互不干扰。
        if (lineKey != lastLineKey) {
            lastLineKey = lineKey
            reset()
        }
        val previous = target
        if (previous >= 0 && kotlin.math.abs(to - previous) < 1e-9) {
            return
        }
        // ── 逐字扫描**永不倒退**（同一行内）──────────────────────────────
        // 位置回调的亚秒级校正（平滑锚定每次吸收 20% 纠偏）会让瞬时进度小幅
        // 回抽 50~100ms——在长音字上就是扫描头倒退几像素：已唱的字又暗回去
        // 一下、再重新点亮（用户实锤：「先点亮然后快速回溯，字的一部分暗了
        // 一下」）。卡拉OK 语义里已唱部分不该退回去；倒退只经 reset 发生
        // （换行 / seek 走的是硬切路径，不受此约束）。
        if (previous >= 0 && to < previous) {
            if (previous - to < 0.25) {
                return
            }
            // 行内罕见大回落：硬同步到新值，绝不允许永久卡在高位
        }
        val continuous = previous >= 0 &&
            to >= previous - WordScan.BACKWARD_TOLERANCE &&
            to - previous <= WordScan.MAX_SMOOTH_STEP
        // 两端不做平滑：0 是这一行还没开始唱，1 是唱完了，中间没有可插的值
        val smooth = continuous && to > 0.0 && to < 1.0
        from = if (smooth) level(nowNanos) else to
        target = to
        startNanos = nowNanos
    }

    /** 这一行不做扫描：清掉状态，下次从头硬切。 */
    fun reset() {
        target = -1.0
        from = 0.0
        lastOutput = 0.0
        startNanos = System.nanoTime()
    }
}
