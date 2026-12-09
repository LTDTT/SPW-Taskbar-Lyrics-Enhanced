package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.Diag
import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.CoverArt
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricSong
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsState
import io.github.hiki.spwtaskbarlyricsenhanced.actions.ClickActions
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.SongOffsets
import com.sun.jna.Pointer
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.roundToInt

/** `buildFrame` 的结果：这一帧的内容 + 它的身份（用来判断要不要起过渡）。 */
private data class FrameUpdate(val frame: LyricsFrame?, val key: String?)

/**
 * 任务栏歌词渲染器：**全部在插件进程内完成，不依赖任何外部程序**。
 *
 * 结构：
 * ```
 * 渲染线程（唯一线程，所有 Win32 调用都在它上面）
 *   ├─ 找任务栏 → 算子窗口求空闲横条 → 决定窗口几何
 *   ├─ 创建分层窗口（嵌进任务栏 / 独立置顶）
 *   └─ 循环：处理消息 → 取一帧歌词 → Java2D 绘制 → 推送到窗口
 * ```
 *
 * Win32 要求窗口的消息循环必须在创建它的线程上跑，所以这里用一个专用线程，
 * 也顺带把绘制与宿主线程隔开，避免拖慢播放器。
 *
 * 几何相关的设置一旦变化（锚点、宽度、缩放、偏移、任务栏换了）就重建窗口；
 * 只改颜色字号这类不影响窗口大小的设置，下一帧就会自然生效。
 */
private class TaskbarPane(
    private val settingsProvider: () -> RenderSettings,
    private val slotIndex: Int
) {

    /** 是否是副屏窗格（1..3 号）；0 号负责主任务栏。 */
    private val isSecondaryPane = slotIndex > 0

    /**
     * 本窗格的**有效设置**。
     *
     * 副屏窗格按「副屏」组覆盖显示位置与微调（见 [RenderSettings.forSecondaryPane]），
     * 主屏窗格原样使用。整条渲染管线只认这里的快照，改副屏开关/位置不需要动绘制代码。
     */
    private fun effective(base: RenderSettings): RenderSettings =
        if (isSecondaryPane) base.forSecondaryPane() else base

    // ── 手势推屏状态 ──────────────────────────────────────────────
    private enum class PushPhase { IDLE, NUDGE, PUSH }

    /** 监听线程设置：滑动方向（-1 内容左移=下一首 / +1 内容右移=上一首）。 */
    @Volatile
    private var pendingPushDir = 0

    /** 手势触发时播放的歌曲 key（推屏起点）；点击线程写、渲染线程读。 */
    @Volatile
    private var pendingPushOldKey: String? = null

    /** 本次手势指定的动画样式（垂直拖动固定上推）；null = 用设置里的样式。 */
    @Volatile
    private var pendingPushStyle: SwipeAnimation? = null

    /** 当前这段推屏实际使用的样式。 */
    private var activePushStyle: SwipeAnimation = SwipeAnimation.SLIDE

    private var pushPhase = PushPhase.IDLE
    private var pushDir = 0
    private var pushStartedNanos = 0L
    private var pushOldSongKey: String? = null

    /** 推屏开始时冻结的新歌帧：动画 420ms 内歌词/扫描不再变化，避免中途换句抽搐。 */
    private var pushNewFrame: io.github.hiki.spwtaskbarlyricsenhanced.render.LyricsFrame? = null

    /** 上一次推屏结束后画布上停留的歌曲 key：连续快速切歌时作为下一次推屏的起点。 */
    private var nextPushOldKey: String? = null

    /** 推屏期间冻结内容画好的离屏图：只画一次，动画各帧复用。 */
    private var pushFrozenImage: java.awt.image.BufferedImage? = null
    private var pushOldImage: BufferedImage? = null
    private var pushScratch: BufferedImage? = null
    private var pushTemp: BufferedImage? = null

    @Volatile
    private var running = false

    /**
     * 每次 [start] 自增。旧线程发现自己的 generation 过期就立刻退出。
     *
     * 只靠 `running` 不够：`stop()` 等 join 有 2.5 秒上限，超时后 [restart]
     * 会把 `running` 重新置真；旧线程若正卡在封面解码/JNA 调用里，醒来会
     * 看到 `running == true` 并继续跑，于是两条渲染线程、两个窗口。
     */
    @Volatile
    private var generation = 0

    private var thread: Thread? = null

    /** `timeBeginPeriod(1)` 是否已生效。只有渲染线程读写，不需要同步。 */
    private var hiResTimer = false

    @Volatile
    private var statusText: String = ""

    @Volatile
    private var lastError: String? = null

    /** 上一次「显示中」的帧与它的身份。渲染线程专用，不需要同步。 */
    private var displayedFrame: LyricsFrame? = null
    private var displayedKey: String? = null

    /** 正在进行的行切换过渡。 */
    private var transition: LineTransition? = null

    /** 窗口刚建成、还没经历过第一次「有内容」的帧。见帧循环里的出处。 */
    private var introPending = false

    /**
     * 整块歌词区的显隐过渡（暂停淡出 / 播放淡入）。见 [SurfaceFade]。
     *
     * 它必须横跨「没有内容」的期间继续存在：**隐藏的那 300ms 里画布上还得有东西**，
     * 否则淡出第一帧就已经是全透明了，等于没过渡。
     *
     * 窗口「整块出现 / 整块消失」也走同一条曲线：暂停时 window 还活着，
     * 只是内容不见了；退出时连 window 本身都要退场。
     */
    private val surfaceFade = SurfaceFade()

    /** 切歌接棒：加载期间冻结上一帧代替淡出，见 [SongSwitchHold]。 */
    private val switchHold = SongSwitchHold()

    /** 上一次真正显示出来的内容，淡出期间靠它把最后一帧画完。 */
    private var lastContent: LyricsFrame? = null

    /** 诊断用：这一轮「接棒冻结」的起始时刻，0 = 当前没有冻结。 */
    private var diagHeldAt = 0L

    /** 上一帧推进去的画面是否已经是全透明；用于完全隐藏时跳过多余的重画与推图。 */
    private var hiddenPushed = false

    /** 帧耗时统计（诊断与回归用）。 */
    private val frameStats = FrameStats()
    private var lastStatsAtMs = 0L

    /** 上一帧推上去的内容标识：相同且无动画时跳过整帧重绘。 */
    private var lastPushedKey: String? = null
    private var lastPushedAlpha = -1
    private var lastPushedDy = 0.0



    /**
     * 帧节拍：用条件变量而不是 `Thread.sleep`，这样歌词一变就能立刻醒过来画一帧，
     * 不用干等当前这一拍走完。
     *
     * 换行动画的**起始延迟**全靠它：原来最坏要等 33ms 才检测到新行，
     * 动画看起来就是「先顿一下再动」。
     */
    private val tickLock = ReentrantLock()
    private val tick: Condition = tickLock.newCondition()

    /**
     * 唤醒计数。用计数而不是布尔标志：布尔标志在「画完一帧」到「进入 waitUntil」
     * 之间到达的唤醒会被清掉，等于白丢一次；计数只要变了就不会丢。
     */
    private var wakeCounter = 0L

    @Synchronized
    fun start() {
        if (running) {
            return
        }
        // 不在调用线程上碰 Win32：它的静态初始化要解压并加载 JNA 原生库
        // （本机实测冷启动 196ms），而 start() 可能是宿主的 UI 线程调用的。
        // 检查挪到 loop() 的第一行，也就是渲染线程自己身上。
        running = true
        lastError = null
        val gen = ++generation
        thread = Thread({ loop(gen) }, "spw-taskbar-lyrics-render-$slotIndex").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop(joinBudgetMs: Long = STOP_TIMEOUT_MS) {
        running = false
        // 让旧线程的 generation 立即过期：即使之后 start() 又把 running 置真，
        // 旧线程也不会跟着一起复活。
        generation++
        // 叫醒可能正卡在 awaitNanos 上的渲染线程，别让它干等当前这一拍
        tickLock.withLock { tick.signalAll() }
        val t = thread
        thread = null
        if (t != null && t != Thread.currentThread()) {
            try {
                // 这个 join 有可能发生在宿主 UI 线程上（停用插件），所以
                // 任何"重启"类的入口都不能在 UI 线程上直接调它——
                // 见 PluginRuntime.restart()。超时值本身要保持够长：
                // 它得容得下退出淡出，见 STOP_TIMEOUT_MS 的说明。
                t.join(joinBudgetMs.coerceAtLeast(0L))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    /**
     * 系统时钟粒度（`timeBeginPeriod(1)`）的开关。
     *
     * 这是个**整机**设置：一旦生效，全系统的定时器粒度从默认 15.6ms 变成 1ms，
     * 功耗上去、别的程序的 sleep 也变密。所以只在画面上真有东西动时持有，
     * 一旦完全隐藏（比如刚启动还没开始播放）就立刻还回去。
     */
    private fun setHiResTimer(on: Boolean) {
        if (on == hiResTimer) {
            return
        }
        hiResTimer = on
        // 整机资源：所有窗格共享一份引用计数，最后一个窗格放手才真正归还
        if (on) {
            HiResTimer.acquire()
        } else {
            HiResTimer.release()
        }
    }

    fun restart() {
        stop()
        start()
    }

    fun status(): String = statusText

    fun error(): String? = lastError

    /**
     * 歌词或播放状态刚变过，让渲染线程立刻画一帧。
     *
     * 只提前唤醒，**不**改变帧预算，所以不会把帧率拉上去。
     * 由播放扩展点在 `onLyricsLineUpdated` / `onSeekTo` / 播放状态变化时调用。
     */
    fun wake() {
        tickLock.withLock {
            wakeCounter++
            tick.signalAll()
        }
    }

    // ── 渲染线程 ────────────────────────────────────────────────────────

    private fun loop(gen: Int) {
        // ── 原生接口检查 ─────────────────────────────────────────────────
        // JNA 原生库在这里（渲染线程）才第一次加载，见 start() 的说明。
        if (!Win32.isAvailable()) {
            lastError = "原生接口不可用：${Win32.loadError()}"
            statusText = lastError!!
            return
        }

        // ── 启动让路 ─────────────────────────────────────────────────────
        // 宿主刚打开那几秒正在忙着加载类、读曲库、建界面。我们这边的预热
        // （字体子系统 + 首次 Java2D 绘制，本机实测 636ms）会跟它抢同一个
        // JIT 编译线程池和 CPU，表现就是"每次打开 SFW 都卡一阵，过一会才好"。
        // 两件事缓解它：
        //   1) 先让出一小段时间，等宿主把首屏交出来再干活；
        //   2) 预热期间把自己降到最低优先级，宿主有活干时我们让路。
        // 代价：歌词比之前晚约 INIT_GRACE_MS 出现。想更早看到就调小这个常量。
        Thread.currentThread().priority = Thread.MIN_PRIORITY
        var yielding = INIT_GRACE_MS
        while (active(gen) && yielding > 0L) {
            // 分小片睡：stop() 只需要等最多 50ms，而不是整段宽限期
            Thread.sleep(minOf(50L, yielding))
            yielding -= 50L
        }
        if (!active(gen)) {
            return
        }

        val painter = LyricsPainter()

        // 把字体冷启动那几百毫秒（本机实测 636ms）在建窗**之前**付掉。
        // 落在建窗之后的话它正好卡在第一帧与第二帧中间，淡入会被整段吞掉——
        // 见 LyricsPainter.preload。
        synchronized(PRELOAD_LOCK) { LyricsPainter.preload(settingsProvider()) }
        // 预热付完了，恢复正常优先级：后面每一帧都要跟动画的时间线对齐，不能再让路
        Thread.currentThread().priority = Thread.NORM_PRIORITY
        var window: TaskbarLayerWindow? = null
        var image: BufferedImage? = null
        // 几何相关的设置快照。变了才去动窗口；像字号、颜色这类下一帧自然生效。
        var geometryKey = ""
        // 上一次扫描任务栏的时刻：任务栏改动不必逐帧去查，但也不能不查
        var lastScanAt = 0L

        // 上一轮窗口用过的 dpi 缩放。收尾淡出时可能还没拿到新的任务栏信息，
        // 但旧画布是按旧 dpi 画的，必须用旧值
        var lastDpiScale = 1.0
        // 系统时钟粒度不在这里压——它是整机生效的，只在画面上真有东西动时才持有，
        // 见 setHiResTimer 与帧循环里的调用点。
        // 刷新率只查一次：换显示器/改刷新率要重启插件才生效，不值得每帧去问
        val refreshHz = Win32.displayRefreshHz()
        try {
            while (active(gen)) {
                val settings = effective(settingsProvider())

                if (!settings.enabled) {
                    val stale = window
                    if (stale != null) {
                        // 在设置里把插件关掉：画面本来是看得见的，一样要淡出去，
                        // 不能因为它走的是这条分支就差别对待
                        dismissWindow(
                            stale, image, painter, lastDpiScale, settings, refreshHz,
                            animate = stale.isAlive()
                        )
                        window = null
                    }
                    statusText = I18n.t(Str.STATUS_DISABLED)
                    sleep(500, gen)
                    continue
                }

                if (isSecondaryPane && !settings.secondaryEnabled) {
                    val stale = window
                    if (stale != null) {
                        // 刚关掉副屏开关：画面还看得见，同样要淡出收掉，不能硬拆
                        dismissWindow(
                            stale, image, painter, lastDpiScale, settings, refreshHz,
                            animate = stale.isAlive()
                        )
                        window = null
                    }
                    statusText = ""
                    sleep(500, gen)
                    continue
                }

                val taskbars = Win32.findTaskbars()
                if (taskbars.isEmpty()) {
                    statusText = if (slotIndex == 0) I18n.t(Str.STATUS_NO_TASKBAR) else ""
                    sleep(1000, gen)
                    continue
                }
                // 每个窗格认领一条任务栏：0 号管主屏，1..3 号按枚举顺序认领副屏。
                // 没轮到自己的任务栏就安静等待，热插拔后自动各就各位。
                val taskbar = pickMyTaskbar(taskbars)
                if (taskbar == null) {
                    statusText = if (slotIndex == 0) I18n.t(Str.STATUS_NO_TASKBAR) else ""
                    sleep(if (slotIndex == 0) 1000L else 2000L, gen)
                    continue
                }
                val handle = Pointer.nativeValue(taskbar.hwnd)
                val taskbarHeight = taskbar.height()
                val dpiScale = taskbar.dpi / 96.0
                lastDpiScale = dpiScale

                // 任务栏在屏幕左侧或右侧（纵向）时，整条布局模型不适用：
                // 宽度沿 x、槽位按图标横排、缩放按高度算——纵向时"高度"是整屏高度，
                // 以前会建出一个和屏幕一样高、字号放大二十倍的窗口。
                // 这里直接拦掉并给出明确状态，比画出一屏乱码好。
                if (!TaskbarGeometry.isSupported(taskbar.width(), taskbar.height())) {
                    val sideways =
                        TaskbarGeometry.orientation(taskbar.width(), taskbar.height()) ==
                            TaskbarOrientation.VERTICAL
                    statusText = if (sideways) {
                        I18n.t(Str.STATUS_SIDEWAYS_TASKBAR)
                    } else {
                        I18n.t(Str.STATUS_NO_SLOT, MIN_SLOT_WIDTH)
                    }
                    // 用户可能刚把任务栏从底部拖到侧边：把已经建好的窗口收掉。
                    val stale = window
                    if (stale != null) {
                        dismissWindow(
                            stale, image, painter, dpiScale, settings, refreshHz,
                            animate = false
                        )
                        window = null
                        image = null
                    }
                    sleep(2000, gen)
                    continue
                }

                // 回到外层说明刚换过任务栏（Explorer 重启之类），
                // 上一轮占住的那块空闲区未必还在，重新评估一次。
                slotChooser.reset()

                val initial = Geometry.of(taskbar, settings, slotChooser)
                if (initial == null) {
                    statusText = I18n.t(Str.STATUS_NO_SLOT, MIN_SLOT_WIDTH)
                    sleep(1000, gen)
                    continue
                }

                // 唯一需要真正重建窗口的情况：父窗口变了（嵌入 ↔ 浮动条）。
                // 父窗口是 CreateWindowEx 时定死的，改不了。
                val existing = window
                if (existing == null || existing.embed() != settings.embed) {
                    if (existing != null) {
                        dismissWindow(
                            existing, image, painter, dpiScale, settings, refreshHz,
                            animate = Win32.isAlive(taskbar.hwnd) && existing.isAlive()
                        )
                    }
                    window = null
                    val created = try {
                        TaskbarLayerWindow(
                            taskbar.hwnd, initial.x, initial.y,
                            initial.width, initial.height, settings.embed
                        )
                    } catch (t: Throwable) {
                        statusText = I18n.t(Str.STATUS_CREATE_FAILED) + t.message
                        lastError = t.toString()
                        null
                    }
                    if (created == null) {
                        sleep(1500, gen)
                        continue
                    }
                    window = created
                    pushPhase = PushPhase.IDLE
                    pendingPushDir = 0
                    pendingPushStyle = null
                    pushNewFrame = null
                    pushFrozenImage = null
                    startClickWatcher(created, painter, gen)
                    image = null
                    // 新窗口从「完全隐藏」起步：内容一出现，第一帧就从 0 开始用同一条
                    // 300ms 曲线淡进来。少了这一步，首帧就是满亮度——窗口啪一下弹出来。
                    surfaceFade.beginHidden()
                    introPending = true
                    // 旧画面不能沿用：这是另一个窗口，它自己还没显示过任何东西
                    lastContent = null
                }

                // 走到这里窗口一定已经在上面建好了（创建失败会 continue）
                val win = requireNotNull(window)
                val sized = ensureCanvas(image, initial.width, initial.height)
                if (sized == null) {
                    continue
                }
                image = sized
                // 显式写类型：局部变量后面会被非空的值重新赋值多次
                var canvas: BufferedImage = sized
                win.setBounds(initial.x, initial.y, initial.width, initial.height)
                // 新建窗口/画布是空白的：必须作废上一窗口的「已推帧」标识，
                // 否则静止帧跳过会认为画面没变，把空白留在屏上。
                lastPushedKey = null
                lastPushedAlpha = -1
                lastPushedDy = 0.0

                geometryKey = settings.geometryKey(handle, taskbar.dpi, taskbarHeight)
                lastScanAt = System.currentTimeMillis()
                statusText = paneLabel() + describeState(taskbar, initial, settings)

                // 上一帧实际使用的设置快照：设置一变就必须重画，不能让
                // 「静止帧跳过」把改变吞掉（改封面圆角/字号等不改变歌词身份，
                // 以前会被判定为"画面没变"而跳过，表现为设置不生效/生效很慢）
                var lastFrameSettings: RenderSettings? = null
                // 诊断：记录封面圆角是否真的被插件读到（设置不生效时用来区分
                // 「宿主没写盘」和「插件没重画」）
                var lastCoverRadiusSeen = -1

                // 帧时间线：记录**下一帧应该在什么时候画**，而不是"画完再睡多久"。
                // 后者会把每帧的绘制耗时累加进去，560ms 的动画实际会被拖成 700ms
                // 并且越拖越慢。0 表示"下一次立刻画"。
                var nextFrameAt = 0L
                // 画布上是否有完整的一帧内容（脏矩形重绘的前提）
                var canvasFull = false
                // 换句过渡结束后的第一帧必须整帧重画：最后一帧转场画布里还留着
                // 离场行的一小截，如果这一帧被静止帧跳过，残留会一直挂到下次重绘。
                var forceFullNext = false
                // 上一帧真正画过的封面对象：封面是异步解码的，到位那一帧 key 不变
                // （歌词没换句），若走脏区重绘会漏画封面——必须靠它触发整帧重绘。
                var lastPaintedCover: java.awt.image.BufferedImage? = null
                // 上一帧是否用 DWM vblank 做节拍：是的话这一帧开始先等下一拍再取时间/绘制
                var vblankPaced = false

                while (active(gen) && win.isAlive() && Win32.isAlive(taskbar.hwnd)) {
                    // 动画统一对齐合成器：等 vblank 后再绘制/合成/推帧，
                    // 否则定时器与 60Hz 刷新会拍频，动画看起来一顿一顿。
                    // 失败（老系统/远程桌面没有 dwmapi）就退回定时器节拍。
                    if (vblankPaced && !Win32.dwmFlush()) {
                        vblankPaced = false
                    }
                    val current = effective(settingsProvider())
                    val settingsChanged = current != lastFrameSettings
                    lastFrameSettings = current
                    if (settingsChanged) {
                        Diag.count("frame.settings")
                        if (current.coverRadiusPercent != lastCoverRadiusSeen) {
                            Diag.mark(
                                "coverR",
                                "$lastCoverRadiusSeen -> ${current.coverRadiusPercent}"
                            )
                            lastCoverRadiusSeen = current.coverRadiusPercent
                        }
                    }
                    if (!current.enabled) {
                        break
                    }
                    // 副屏开关关掉：退出内环，外环负责把窗口淡出收掉
                    if (isSecondaryPane && !current.secondaryEnabled) {
                        break
                    }
                    // 父子关系变了，只能回去重建
                    if (current.embed != win.embed()) {
                        break
                    }

                    win.pumpMessages()


                    // 几何：设置一变就立刻重算（这里只是 Move/Resize，画面不中断），
                    // 另外每 SCAN_INTERVAL_MS 重扫一次任务栏——图标增减会改变空闲区。
                    val nowMs = System.currentTimeMillis()
                    val due = nowMs - lastScanAt >= SCAN_INTERVAL_MS
                    val key = current.geometryKey(handle, taskbar.dpi, taskbarHeight)
                    if (key != geometryKey || due) {
                        lastScanAt = nowMs
                        geometryKey = key
                        // 任务栏被拖到屏幕侧边时，手里这份 Taskbar 的矩形已经过时，
                        // 再算下去会得到畸形窗口。回外层重新挑任务栏并给出状态。
                        val fresh = Win32.rectOf(taskbar.hwnd)
                        if (fresh != null &&
                            !TaskbarGeometry.isSupported(fresh.width(), fresh.height())
                        ) {
                            break
                        }
                        val g = Geometry.of(taskbar, current, slotChooser)
                        if (g == null) {
                            // 暂时没有空闲区：画面保持原样，等下次重扫就好，
                            // 绝不能把窗口拆了——那样一有通知弹出来歌词就闪一下
                            statusText = I18n.t(Str.STATUS_NO_SLOT, MIN_SLOT_WIDTH)
                        } else {
                            val resized = ensureCanvas(image, g.width, g.height)
                            if (resized == null) {
                                break
                            }
                            image = resized
                            canvas = resized
                        canvasFull = false
                            win.setBounds(g.x, g.y, g.width, g.height)
                            // 尺寸变了 DIB 是新的，里面是空白：下一帧必须推上去
                            hiddenPushed = false
                            lastPushedKey = null
                            lastPushedAlpha = -1
                            statusText = paneLabel() + describeState(taskbar, g, current)
                        }
                    }

                    // ── 显隐过渡 ──────────────────────────────────────────
                    // 暂停（或这首歌没有歌词）时画面不是「咔」地一下消失。
                    // 照原版 `.lyrics-layer` 的做法：淡到透明并上移 2px，300ms；
                    // 恢复播放时从当前程度原路淡回来——关键是**内容要先还在画布上**，
                    // 否则淡出的第一帧就已经是全透明，等于没有过渡。
                    val nowNanos = System.nanoTime()
                    val update = buildFrame(current, dpiScale, taskbarHeight)
                    val frame = update.frame
                    surfaceFade.retarget(frame != null, nowNanos)
                    if (!current.animateAutoHide) {
                        surfaceFade.snapTo(frame != null)
                    }
                    val level = surfaceFade.level(nowNanos)
                    val surfaceAnimating = surfaceFade.animating(nowNanos)
                    val windowAlpha = (level * 255.0).roundToInt().coerceIn(0, 255)
                    val layoutScale = LyricsLayout.scale(dpiScale, current)
                    val fadeDy = if (level >= 1.0) 0.0 else SurfaceFade.offsetPx(level, layoutScale)

                    // 推屏期间冻结内容：不要再推进换句状态机，否则动画中途会插入
                    // 一条普通换句过渡，推屏结束后内容再跳一次
                    val active = if (pushPhase == PushPhase.PUSH) null else advance(update, current)
                    // ── 手势推屏：状态推进 ────────────────────────────────
                    // 推屏忙时不清 pending：等当前动画走完再接着推下一段，
                    // 否则连续快速切歌会丢掉推屏、直接硬切。
                    if (pendingPushDir != 0 && pushPhase == PushPhase.IDLE &&
                        frame != null && windowAlpha > 0
                    ) {
                        val dir = pendingPushDir
                        pendingPushDir = 0
                        val freshOldKey = pendingPushOldKey
                        pendingPushOldKey = null
                        // 渲染线程处理请求时，宿主可能还没切歌（frame 还是旧歌）：
                        // 这时绝不能取消——以前就是因为"frame.coverKey == 手势时 key"
                        // 把请求当成没换歌直接取消了，表现为没有推屏。
                        val restart = freshOldKey == null
                        val oldKey = freshOldKey ?: nextPushOldKey ?: frame.coverKey
                        nextPushOldKey = null
                        pushDir = dir
                        pushOldSongKey = oldKey
                        pushStartedNanos = nowNanos
                        activePushStyle = pendingPushStyle
                            ?: horizontalSwipeStyle(current.swipeAnimation)
                        pendingPushStyle = null
                        // 冻结图在"真正拿到新歌帧"时再画（fresh 手势此刻 frame 可能还是旧歌）
                        pushFrozenImage = null
                        snapshotForPush(canvas)
                        if (restart) {
                            // 排队重推（上一次推屏刚结束）：跳过甩动，直接接上推屏，
                            // 连续快速切歌才能跟得上 600ms 左右的节奏
                            pushPhase = PushPhase.PUSH
                            pushNewFrame = frame
                            preparePushFrozen(canvas, frame, current, dpiScale, painter)
                            transition = null
                            painter.clearSongChangeAnimations()
                        } else {
                            pushPhase = PushPhase.NUDGE
                        }
                    }
                    if (pushPhase == PushPhase.NUDGE && windowAlpha == 0) {
                        // 画面整体已淡出：推屏没有意义，直接收掉
                        pushPhase = PushPhase.IDLE
                        pushNewFrame = null
                        pendingPushOldKey = null
                        pendingPushStyle = null
                        pushFrozenImage = null
                    }
                    if (pushPhase == PushPhase.NUDGE) {
                        val oldKey = pushOldSongKey
                        val newKey = frame?.coverKey
                        val elapsedMs = (nowNanos - pushStartedNanos) / 1_000_000.0
                        if (oldKey != null && newKey != null && newKey != oldKey) {
                            // 新歌内容到了：等甩动回弹到接近 0 再切推屏——
                            // 否则画面会从「带偏移」瞬间回到「无偏移」，看起来一顿。
                            if (elapsedMs >= NUDGE_MS - 20.0) {
                                pushPhase = PushPhase.PUSH
                                pushStartedNanos = nowNanos
                                // 冻结新歌内容：推屏期间不再更新歌词，避免动画中途换句抽搐
                                pushNewFrame = frame
                                preparePushFrozen(canvas, frame, current, dpiScale, painter)
                                transition = null
                                // 推屏自己做换歌过渡：清掉封面对比淡化、取色过渡、
                                // 背景收缩平滑，否则两套"换歌"动画会叠在一起
                                painter.clearSongChangeAnimations()
                                // 甩动用的临时图不再需要，及时释放
                                pushTemp = null
                            }
                        } else if (elapsedMs > PUSH_WAIT_TIMEOUT_MS ||
                            (elapsedMs > NUDGE_MS + 900.0 && newKey == oldKey)
                        ) {
                            // 超时，或排队等待后发现歌曲没变（快速来回切又切回来）：
                            // 直接收掉，避免空等与内容错位
                            pushPhase = PushPhase.IDLE
                            pushTemp = null
                            pushNewFrame = null
                            pendingPushOldKey = null
                            pendingPushStyle = null
                            pushFrozenImage = null
                        }
                    }

                    // 推屏的「甩动」只在前 NUDGE_MS 有位移；之后等新歌的阶段
                    // 画面是静止的，不该继续保持满帧。
                    val pushMoving = pushPhase == PushPhase.PUSH ||
                        (pushPhase == PushPhase.NUDGE &&
                            nowNanos - pushStartedNanos < (NUDGE_MS * 1_000_000.0).toLong())
                    // 有东西在动：换句过渡、显隐过渡、逐字扫描、频谱跳动
                    val animating = active != null || surfaceAnimating ||
                        pushMoving ||
                        (current.wordScanning && LyricsStore.playingEffective) ||
                        (current.vizEnabled && LyricsStore.playingEffective) ||
                        // 罗马音省略号的「卡拉 OK 点」是按播放位置走的，即使没开逐字扫描也在动
                        (current.romajiMode != RomajiMode.OFF && LyricsStore.playingEffective) ||
                        // 背景收缩平滑 / 取色过渡 / 封面交叉淡化：都在 painter 里按时间收敛
                        painter.hasPendingAnimation()
                    // 已经完全不可见（透明度 0）且上一帧已经推过全透明时，
                    // 这一拍既不必重画也不必再调 UpdateLayeredWindow。
                    // 暂停 / 播放结束之后这是常态：以前每 33ms 仍会把整块画布重画一遍
                    // 再推一次图（两层 235KB 的拷贝 + 一次系统调用），纯浪费。
                    val fullyHidden = surfaceFade.hidden(nowNanos) && windowAlpha == 0
                    // 完全不可见时放宽配置文件的 stat 轮询（宿主变更通知仍是即时的）
                    io.github.hiki.spwtaskbarlyricsenhanced.PluginRuntime.setIdlePolling(fullyHidden)
                    // ── 静止帧跳过 ────────────────────────────────────────
                    // 暂停、或画面内容没变且没有任何动画时，重画一整块画布再推帧
                    // 完全是浪费（两层 235KB 拷贝 + 一次 UpdateLayeredWindow）。
                    // 只在「内容标识、整体透明度、淡出位移」都没变且不在动画中时跳过。
                    val canSkip = !forceFullNext && !settingsChanged && !animating &&
                        !surfaceAnimating &&
                        !fullyHidden &&
                        update.key != null && update.key == lastPushedKey &&
                        windowAlpha == lastPushedAlpha &&
                        kotlin.math.abs(fadeDy - lastPushedDy) < 0.01
                    if (canSkip) {
                        frameStats.recordSkip()
                    } else if (!(fullyHidden && hiddenPushed)) {
                        val paintStartedAt = System.nanoTime()
                        val paintFrame = frame
                            ?: if (pushPhase == PushPhase.PUSH) pushNewFrame else null
                        if (paintFrame != null) {
                            lastContent = paintFrame
                            if (pushPhase == PushPhase.PUSH) {
                                val frozenKey = pushNewFrame?.coverKey
                                val pushDone = paintPushFrame(
                                    canvas, paintFrame, current, dpiScale, nowNanos, painter
                                )
                                canvasFull = true
                                if (pushDone) {
                                    pushPhase = PushPhase.IDLE
                                    // 画布上现在停的是冻结的新歌；下一次排队推屏从这里出发
                                    nextPushOldKey = frozenKey
                                }
                            } else {
                                if (pushPhase == PushPhase.NUDGE) {
                                    // 甩动阶段（推屏还没开始）：如果 buildFrame 已经切到新歌，
                                    // 继续画旧歌快照——否则新歌会提前"跳"出来，再被推屏盖回去。
                                    val sameSong = pushOldSongKey != null &&
                                        paintFrame.coverKey == pushOldSongKey
                                    if (sameSong) {
                                        painter.paint(
                                            canvas, paintFrame, current, dpiScale, active, fadeDy
                                        )
                                    } else {
                                        paintSnapshot(canvas)
                                    }
                                    applySwipeFeedback(canvas, current, nowNanos)
                                } else {
                                    val dirty = if (
                                        !forceFullNext &&
                                        canvasFull && !settingsChanged && active == null &&
                                        pushPhase == PushPhase.IDLE && fadeDy == 0.0 &&
                                        update.key == lastPushedKey && frame != null &&
                                        frame.cover === lastPaintedCover &&
                                        !painter.hasPendingAnimation() &&
                                        !painter.hasPendingForegroundTween()
                                    ) {
                                        partialDirtyRect(current, painter, dpiScale, canvas)
                                    } else {
                                        null
                                    }
                                    if (dirty != null) {
                                        // 脏矩形重绘：背景/封面保留上一帧像素，只重画
                                        // 逐字扫描/频谱所在的局部区域
                                        painter.paintDirty(
                                            canvas, paintFrame, current, dpiScale,
                                            null, 0.0, nowNanos, dirty
                                        )
                                        Diag.count("frame.partial")
                                    } else {
                                        painter.paint(
                                            canvas, paintFrame, current, dpiScale, active, fadeDy
                                        )
                                        canvasFull = true
                                        Diag.count("frame.full")
                                    }
                                }
                            }
                            if (pushPhase == PushPhase.NUDGE) canvasFull = true
                            lastPaintedCover = paintFrame.cover
                            // 过渡进行中：下一帧继续整帧画；过渡刚结束：再整帧画一次
                            forceFullNext = active != null
                        } else if (pushPhase == PushPhase.NUDGE) {
                            // 换曲瞬间短暂没有新帧：继续显示旧歌快照 + 甩动，
                            // 不要把动画收掉（否则就只剩普通换句动画了）
                            paintSnapshot(canvas)
                            applySwipeFeedback(canvas, current, nowNanos)
                            canvasFull = true
                        } else {
                            // 淡出期间继续画最后一帧；淡出走完就没什么可画的了
                            val tail = lastContent
                            if (tail != null) {
                                painter.paint(canvas, tail, current, dpiScale, null, fadeDy)
                            } else {
                                clearFrame(canvas)
                                canvasFull = false
                            }
                        }
                        if (surfaceFade.hidden(nowNanos)) {
                            // 内容放掉：封面位图没必要为了一个看不见的画面继续占着
                            lastContent = null
                        }

                        // 整体透明度交给分层窗口自己的 SourceConstantAlpha：由 DWM 合成，
                        // 不必为了淡出去重画任何像素
                        win.pushFrame(pixelsOf(canvas), windowAlpha)
                        frameStats.record(System.nanoTime() - paintStartedAt)
                        hiddenPushed = fullyHidden
                        lastPushedKey = update.key
                        lastPushedAlpha = windowAlpha
                        lastPushedDy = fadeDy
                    }

                    if (introPending && frame != null) {
                        // 时间线的原点挪到"画面刚落地"这一刻。
                        // 第一帧的绘制本身是个未知数（冷启动、封面首次解码都可能几百毫秒），
                        // 而这一帧推上屏时是全透明的——那段时间不该从 300ms 里扣。
                        // 否则用户看到的还是"啪一下出现"，只是晚了几百毫秒。
                        introPending = false
                        surfaceFade.begin(level, 1.0, System.nanoTime())
                    }

                    // 过渡进行中按动画帧率走；完全看不见之后退回最省的节拍，
                    // 显示中但没有动画时走中间的省电节拍。
                    // （animating 已在绘制前算好：逐字扫描/频谱是持续动画）
                    // 有东西在动（或者画面还亮着）才占用整机 1ms 定时器。
                    // 完全隐藏时还回去：刚启动还没播放、以及暂停淡出结束之后，
                    // 都不该继续把全系统的定时器粒度按在 1000Hz。
                    // vblank 节拍下不需要 1ms 系统定时器（DwmFlush 就是节拍源）。
                    val useVblank = usesVblankPacing(
                        animating, current.lowPerformance, Win32.dwmAvailable()
                    )
                    setHiResTimer(
                        !useVblank && (animating || !surfaceFade.hidden(nowNanos))
                    )
                    val statsNow = System.currentTimeMillis()
                    if (statsNow - lastStatsAtMs >= 5_000L) {
                        lastStatsAtMs = statsNow
                        Diag.mark("frame.perf", frameStats.summary())
                    }
                    val budget = when {
                        // vblank 节拍：这一帧由 DwmFlush 控速，定时器不再额外等待
                        useVblank -> 0L
                        // 帧率档位由设置决定；低性能模式在 effectiveFrameRate 里再封顶 30fps
                        animating -> 1_000_000_000L / current.effectiveFrameRate(refreshHz)
                        surfaceFade.hidden(nowNanos) -> HIDDEN_FRAME_NANOS
                        else -> IDLE_FRAME_NANOS
                    }
                    // 低性能模式不做帧尾自旋（那点精度只对高刷有意义）
                    val woken = waitUntil(
                        nextFrameAt, gen,
                        spin = animating && !current.lowPerformance && !useVblank
                    )
                    val now = System.nanoTime()
                    nextFrameAt = if (woken || nextFrameAt <= 0L) {
                        // 被歌词事件叫醒：从现在重新起一拍。
                        // 沿用旧时间线的话，这一拍会短于预算，动画头几帧就挤在一起了。
                        now + budget
                    } else if (now - nextFrameAt >= budget) {
                        // 落后超过一整拍（绘制太慢、或刚从长等待里回来）：
                        // 重新起一条时间线，不追赶——追赶会连续画两帧，反而更抖。
                        now + budget
                    } else {
                        nextFrameAt + budget
                    }
                    vblankPaced = useVblank
                }


                val stale: TaskbarLayerWindow? = window
                if (stale != null) {
                    // 退出内环只有四种理由，其中两种画面本来就看不见了，
                    // 淡出毫无意义（还会白等 300ms）：
                    //   · 任务栏句柄失效（Explorer 重启）——窗口的宿主都没了
                    //   · 窗口被外力销毁——已经不是我们的窗了
                    // 剩下两种（插件停用 / 换父子关系）看得见，就得淡。
                    val stillVisible = Win32.isAlive(taskbar.hwnd) && stale.isAlive()
                    dismissWindow(
                        stale, image, painter, dpiScale, effective(settingsProvider()), refreshHz,
                        animate = stillVisible
                    )
                }
                window = null
                geometryKey = ""
                if (active(gen)) {
                    // 走到这里都是真正需要重建的场合：任务栏句柄失效、窗口被外力销毁、
                    // 或父子关系要换。给一点缓冲，别贴着 Explorer 的脸重建。
                    sleep(REBUILD_DELAY_MS, gen)
                }
            }
        } catch (t: Throwable) {
            lastError = t.stackTraceToString()
            statusText = I18n.t(Str.STATUS_THREAD_ERROR) + t.message
            println("[TaskbarLyrics] 渲染线程异常：${t.stackTraceToString()}")
        } finally {
            window?.destroy()
            // 兜底归还：整机定时器粒度不能因为异常退出留在 1ms
            setHiResTimer(false)
            // 线程退出必须把 running 复位，否则这个窗格永远起不来了：
            // start() 看见 running == true 直接返回，而线程已经不在了——
            // 用户只能停用再启用插件（或关掉播放器）才能恢复。
            //
            // ⚠️ 这里**只写 volatile、不取窗格锁**：stop() 是持锁 join 本线程的，
            // 收尾时再去抢同一把锁就是死锁（要一直卡到 join 超时）。
            // generation 比对是为了防止"旧线程的收尾"抹掉新一代的状态。
            if (gen == generation) {
                running = false
            }
        }
    }

    /**
     * 组装这一帧要画的内容；[FrameUpdate.frame] 为 null 表示「什么都不显示」。
     *
     * [windowHeight] 是窗口的实际像素高度（等于任务栏物理高度）。
     *
     * [FrameUpdate.key] 是「这一帧的身份」：同一首歌、同一行、同一句文本。
     * 只有它变了才需要起一次行切换过渡——原版也是这么判的
     * （`presentation.js` 的 `sameLyricsIdentity`：行号 + trackId + 文本都没变就走
     * `PROGRESS_PATCH`，不做动画）。
     */
    /**
     * 封面位图。用与绘制端完全相同的公式算目标像素，保证贴图是 1:1——
     * 多算错 1 像素，drawImage 就会多做一次隐式缩放，封面立刻发虚。
     */
    private fun coverFor(
        song: LyricSong, s: RenderSettings, dpiScale: Double, windowHeight: Int
    ): BufferedImage? {
        if (!s.showCover) return null
        val layout = LyricsLayout.scale(dpiScale, s)
        val boxHeight = LyricsLayout.boxHeightPx(windowHeight, layout, s.bgHeightPercent)
        val target = LyricsLayout.coverSizePx(s, layout, boxHeight)
        val radius = LyricsLayout.coverRadiusPx(s, target)
        return CoverArt.forSong(song.key, song.path, target, radius)
    }

    /** 抑制期间是否已记录过一次诊断日志（防每帧刷屏）。 */

    /** 本轮「没在播放」的起始时刻；0 = 证据还新鲜。 */
    private var notPlayingSinceNanos = 0L

    /** 隐藏沿宽限：播放证据连续为假这么久才真隐藏（防状态毛刺闪断）。 */
    private val HIDE_GRACE_NANOS = 1_200_000_000L

    /**
     * 换曲保护窗口：换曲之后的这段时间里**不因"没在播放"而隐藏**。
     *
     * 宿主换曲的时序是 `Idle(playing=false)` → `song.change` → `Buffering` → `Ready`，
     * 前后只差 1~60ms。要是按暂停处理，就会淡出 0.3s 再淡入 0.3s——
     * 这正是「点歌后卡一下才出现」，而程序预设切歌不走这条 Idle 序列，所以显得顺。
     */
    private val SWITCH_HIDE_WINDOW_MS = 800L

    /**
     * 诊断：空帧的原因（只在原因变化时记一条，避免每帧刷屏）。
     *
     * 空帧 = 这一帧什么都不画（淡出/无歌词/选行失败），是"歌词消失一下"的直接信号。
     */
    private var lastNullReason: String? = null

    private fun nullFrame(reason: String): FrameUpdate {
        if (lastNullReason != reason) {
            lastNullReason = reason
            Diag.mark("frame.null", reason)
        }
        return FrameUpdate(null, null)
    }
    /** 「无播放隐藏」是否处于隐藏态（显示沿去抖用）。 */
    private var noPlaybackHidden = true

    /** 隐藏时的推进计数基准；显示沿要求其后位置累计推进 ≥2 次。 */
    private var advanceCountAtHide = 0L

    /** 显示沿确认期：隐藏态须连续看到播放证据这么久才允许亮（防假播放毛刺闪现）。 */
    private val SHOW_SETTLE_NANOS = 300_000_000L
    private fun buildFrame(s: RenderSettings, dpiScale: Double, windowHeight: Int): FrameUpdate {
        // 宿主 1.20 的权威播放状态：漏回调时先补一次，避免误走「无播放隐藏」
        if (s.autoHideWhenNoPlayback && !LyricsStore.playingEffective) {
            LyricsStore.resyncPlayingFromHost()
        }
        // 一次快照取齐：换曲瞬间 song 与 lines 是分两次写的，分两次读可能拼出
        // 「新歌封面 + 旧歌歌词」的混合帧。
        val (song, lines, state) = LyricsStore.contentSnapshot()
        if (song == null) return nullFrame("no song")
        // playingEffective 而不是 playing：切换音频设备后宿主可能一直报「正在播放」，
        // 但位置早已停住——无播放隐藏要认「位置推进证据」，不然形同虚设。
        val nowNanos = System.nanoTime()
        if (s.autoHideWhenNoPlayback) {
            if (!LyricsStore.playingEffective) {
                // ① 启动后还没播放过：根本不该出画面。
                if (!LyricsStore.hasPlayedEver) {
                    noPlaybackHidden = true
                    advanceCountAtHide = LyricsStore.playbackAdvanceCount
                    notPlayingSinceNanos = 0L
                    return nullFrame("never played")
                }
                // ② 正在换曲：宿主换曲时会先报 Idle / isPlaying=false，
                //    紧接着才 song.change。那时若走隐藏路径，就是
                //    「淡出 0.3s + 新歌淡入 0.3s」= 用户说的「点歌后卡一下才出现」。
                //    换曲窗口内一律不隐藏，让接棒那条路径去处理。
                if (LyricsStore.sinceSongChangeMs < SWITCH_HIDE_WINDOW_MS) {
                    notPlayingSinceNanos = 0L
                } else if (LyricsStore.userPausedAtNanos != 0L) {
                    // ③ 用户显式暂停（换曲窗口之外）：立即淡出
                    noPlaybackHidden = true
                    advanceCountAtHide = LyricsStore.playbackAdvanceCount
                    notPlayingSinceNanos = 0L
                    return nullFrame("user paused")
                } else {
                    // ④ 状态机毛刺：须连续判定为假 1.2s 才真隐藏
                    if (notPlayingSinceNanos == 0L) {
                        notPlayingSinceNanos = nowNanos
                    }
                    if (nowNanos - notPlayingSinceNanos >= HIDE_GRACE_NANOS) {
                        noPlaybackHidden = true
                        advanceCountAtHide = LyricsStore.playbackAdvanceCount
                        return nullFrame("idle (grace elapsed)")
                    }
                }
            } else {
                notPlayingSinceNanos = 0L
            }
            // 显示沿：
            // · 平时（无引擎扰动）零延迟直接亮——正常播放/恢复不受任何影响；
            // · 引擎扰动期（SPW 音频引擎界面切输出设备：状态机 1.2s 内连打
            //   多发被 LyricsStore 识别）只认「位置推进 ≥2 次」这种不可伪造
            //   的真播放证据，isPlaying 毛刺一律不作数——毛刺最多跳 1 下就停，
            //   永远凑不齐两次推进。
            if (noPlaybackHidden && LyricsStore.playingEffective) {
                if (nowNanos < LyricsStore.engineChurnUntilNanos &&
                    !LyricsStore.playbackEvidenceTrusted
                ) {
                    // 引擎扰动期且证据出生在扰动窗口内 = 假播放（切设备毛刺）。
                    // 真播放的证据出生在扰动平息之后，不受影响、零延迟。
                    return nullFrame("churn")
                }
                noPlaybackHidden = false
            }
        }
        // 封面解码与歌词加载并行：这一帧顺手把解码踢起来
        val cover = coverFor(song, s, dpiScale, windowHeight)
        if (lines.isEmpty()) {
            // 切歌接棒：**只**冻结「歌词还在加载」的那一小段。
            //
            // 不再把「封面还在解码」算进等待条件：封面是异步解码的，冷读文件 +
            // ImageIO 解码要几十到几百毫秒——用户自己在曲库里点歌时最明显
            // （程序预设切歌通常素材已预热，所以看起来顺）。等封面 = 画面冻住
            // 不动，观感就是「卡顿一下然后显示」。封面晚到没关系，
            // CoverCrossfade 会让它自己化进来。
            val held = lastContent
            if (held != null && switchHold.hold(state == LyricsState.PENDING, true, System.currentTimeMillis())) {
                if (diagHeldAt == 0L) {
                    diagHeldAt = System.currentTimeMillis()
                    Diag.mark(
                        "hold.start",
                        "state=$state lines=${lines.size} cover=${if (cover == null) "no" else "ok"}"
                    )
                }
                return FrameUpdate(held, displayedKey ?: "${song.key}#held")
            }
            if (diagHeldAt != 0L) {
                Diag.mark(
                    "hold.end",
                    "ms=${System.currentTimeMillis() - diagHeldAt} state=$state lines=${lines.size}"
                )
                diagHeldAt = 0L
            }
            // 纯音乐 / 无歌词曲目：加载确认无歌词后给封面 + 「无歌词」提示，
            // 不再整条任务栏一声不吭。加载中（PENDING）不闪提示，避免误报。
            if (state != LyricsState.NONE || !s.showNoLyricsHint) {
                return nullFrame("loading/no-hint")
            }
            switchHold.reset()
            val frame = NoLyricsFrame.compose(song, s, cover)
            return FrameUpdate(frame, "${song.key}#nolyrics")
        }
        // 歌词就绪就可以滚入，不再等封面（见上面的说明）。
        switchHold.reset()

        // 生效偏移：本曲专属偏移优先；没有记录时退回全局偏移
        //（全局偏移仍受「逐字节奏自适应」门控，见 effectiveLyricOffsetMs）。
        // 两者不叠加：叠起来用户算不清自己看到的是哪几个数之和。
        val position = LyricsStore.estimatedPositionMs() +
            (SongOffsets.get(song.key) ?: effectiveLyricOffsetMs(s))
        // 选行逻辑抽在 LyricLineSelector 里，这样探针能把「解析 → 选行 → 绘制」
        // 这条真实链路整条跑通来验证，而不是只看解析结果。
        val selection = LyricLineSelector.pick(
            lines, position, s.secondLine, LyricsStore.hasTranslation, s.romajiMode
        ) ?: return nullFrame("pick null")
        val line = lines[selection.index]

        val frame = LyricsFrame(
            mainText = selection.mainText,
            secondText = selection.secondText,
            cover = cover,
            cells = line.cells,
            positionMs = position,
            lineStartMs = line.startMs,
            lineEndMs = line.endMs,
            secondKind = selection.secondKind,
            romajiText = selection.romajiText,
            romajiCells = selection.romajiCells,
            coverKey = song.key
        )
        return FrameUpdate(frame, "${song.key}#${selection.index}#${selection.mainText}")
    }

    /**
     * 推进过渡状态机，返回这一帧该用的过渡（没有就返回 null）。
     *
     * 触发条件只有一条：**帧身份变了**。歌词进度推进、已唱高亮前移都不算，
     * 那些在原版里是 `PROGRESS_PATCH`，直接原地更新。
     */
    private fun advance(update: FrameUpdate, s: RenderSettings): LineTransition? {
        val now = System.nanoTime()
        val frame = update.frame
        if (frame == null) {
            // 没有歌词 / 暂停隐藏：连当前显示的帧一起清掉，下次出现时重新滚入
            displayedFrame = null
            displayedKey = null
            transition = null
            return null
        }
        if (lastNullReason != null) {
            lastNullReason = null
            Diag.mark("frame.ok", "")
        }

        val previous = displayedFrame
        val key = update.key
        if (key != displayedKey) {
            displayedKey = key
            // 诊断：接棒冻结真正结束的时刻（新内容落地）
            if (diagHeldAt != 0L) {
                Diag.mark("hold.end", "ms=${System.currentTimeMillis() - diagHeldAt} key=$key")
                diagHeldAt = 0L
            }
            Diag.mark("frame.new", "key=$key")
            transition = if (!s.animateLineChange) {
                null
            } else {
                val mode = when (frame.secondKind) {
                    // 原版 `translationMode = ShowLyricTranslation && HasTrackTranslation`
                    // 决定用哪种布局：有翻译（含「…」占位）就是翻译对，滚两行
                    SecondLineKind.TRANSLATION, SecondLineKind.PLACEHOLDER,
                    SecondLineKind.ROMAJI -> TransitionMode.TRANSLATION_PAIR
                    SecondLineKind.NEXT -> TransitionMode.SINGLE
                }
                // 没有上一帧时给个空帧：等于「只滚入、不滚出」，效果和原版从
                // SEARCHING 场景滚进歌词一致
                LineTransition(mode, previous ?: LineTransition.emptyFrame())
            }
        }
        displayedFrame = frame

        val active = transition ?: return null
        if (active.finished(now)) {
            transition = null
            return null
        }
        return active
    }

    /**
     * 收窗口：**先把 [SurfaceFade] 跑到 0，再拆**。
     *
     * 这是「软件关闭时窗口直接消失」的根因所在。以前调用方一到 `destroy()`
     * 就当场把窗口拆了，中间根本不存在"过渡"这回事——暂停隐藏那套淡出
     * 只管「内容」，管不到「窗口本身」。所以这里把窗口的生命终点也接到
     * 同一条曲线上，启动、停用、退出 SPW 走的都是它。
     *
     * 要点：
     * - **阻塞式**。调用方就是渲染线程自己，等待用 [park] 而不是 [waitUntil]——
     *   [waitUntil] 的循环条件里带着 running 与 generation，退出时两者都已失效，
     *   它会立刻返回，等于一帧也不等。
     * - **帧的内容和透明度一起变**。只降 alpha 不上移，看着就是"原地变淡"，
     *   和原版 `.lyrics-layer` 的 `opacity + translateY` 组合不一样。
     * - **有硬上限** [EXIT_FADE_MAX_NANOS]。宿主可能在关窗流程里，
     *   插件没有资格把它拖住。
     *
     * @param animate false 时直接拆（画面本来就不存在的场合）
     */
    private fun dismissWindow(
        win: TaskbarLayerWindow,
        canvas: BufferedImage?,
        painter: LyricsPainter,
        dpiScale: Double,
        s: RenderSettings,
        refreshHz: Int,
        animate: Boolean
    ) {
        val content = lastContent
        if (!animate || canvas == null || content == null || !s.animateAutoHide) {
            // 没有画面可以在上面淡的内容（从来没显示过、或用户关了动画），
            // 谈淡出没有意义
            win.destroy()
            lastContent = null
            return
        }

        surfaceFade.retarget(false, System.nanoTime())
        val layoutScale = LyricsLayout.scale(dpiScale, s)
        val stepNanos = 1_000_000_000L / s.effectiveFrameRate(refreshHz)
        val deadline = System.nanoTime() + EXIT_FADE_MAX_NANOS
        // 淡出也是逐帧动画：粒度不压到 1ms 的话，16ms 的步长会被取整成 31ms，
        // 看着是"顿"的。这段只有几百毫秒，用完立刻还回去。
        setHiResTimer(true)
        while (!surfaceFade.hidden() && System.nanoTime() < deadline) {
            val level = surfaceFade.level(System.nanoTime())
            val alpha = (level * 255.0).roundToInt().coerceIn(0, 255)
            val dy = if (level >= 1.0) 0.0 else SurfaceFade.offsetPx(level, layoutScale)
            painter.paint(canvas, content, s, dpiScale, null, dy)
            win.pushFrame(pixelsOf(canvas), alpha)
            // 拆除期间也把消息泵着：系统随时可能发 WM_DESTROY 之类的过来
            win.pumpMessages()
            park(stepNanos)
        }
        // 落到 0 之后再补一帧，保证屏幕上的实际状态是"完全没了"，
        // 而不是停在一个肉眼看不出但也不彻底的中间值上
        clearFrame(canvas)
        win.pushFrame(pixelsOf(canvas), 0)
        win.destroy()
        lastContent = null
        // 内容已经彻底消失，整机定时器粒度还回去
        setHiResTimer(false)
    }

    /**
     * 纯等待，不看 running / generation。
     *
     * 退出淡出期间这两者都已失效，[waitUntil] 会瞬间返回——
     * 那样整个淡出会在一个循环里把所有帧挤完，屏幕上一帧都看不到。
     */
    private fun park(delayNanos: Long) {
        if (delayNanos <= 0) {
            return
        }
        val millis = delayNanos / 1_000_000L
        val extra = (delayNanos % 1_000_000L).toInt()
        try {
            Thread.sleep(millis, extra)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun clearFrame(image: BufferedImage) {
        val g: Graphics2D = image.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.color = Color(0, 0, 0, 0)
            g.fillRect(0, 0, image.width, image.height)
        } finally {
            g.dispose()
        }
    }

    private fun pixelsOf(image: BufferedImage): IntArray =
        (image.raster.dataBuffer as DataBufferInt).data

    /** 空闲区选择器，带迟滞；见 [SlotChooser]。 */
    private val slotChooser = SlotChooser(MIN_SLOT_WIDTH)

    /**
     * 窗口在这一帧该待的位置（屏幕坐标 + 物理像素）。
     *
     * 抽成一个量是因为它**每帧都可能变**：任务栏上的图标增减、用户拖偏移量、
     * 改宽度占比都会让它变。以前的做法是变了就把窗口拆了重建，代价是几百毫秒黑屏。
     */
    private data class Geometry(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val slot: Win32.Slot
    ) {
        companion object {
            fun of(
                taskbar: Win32.Taskbar, s: RenderSettings, chooser: SlotChooser
            ): Geometry? {
                val slots = Win32.freeSlots(taskbar)
                val slot = chooser.choose(slots, s.anchor, taskbar) ?: return null
                val scale = taskbar.scale()
                // 宽度：固定逻辑像素优先（对齐原版的 WindowWidth，允许超出空闲区、
                // 最多铺满整条任务栏），否则按空闲区百分比。见 LyricsLayout.windowWidthPx
                val width = LyricsLayout.windowWidthPx(s, scale, slot.width, taskbar.width())
                val height = taskbar.height()
                // 显示位置 = 窗口在空闲区里的贴靠方向。只有一块空闲区时
                // 「选槽」没有区分度，必须靠贴靠方向区分左/中/右（修：三档无效）
                // 显示位置语义：左/右贴空闲区两端；**居中 = 整条任务栏水平居中**
                // （空闲区通常偏居中一侧，按空闲区居中会和右侧几乎重合——修）
                val x = when (s.anchor) {
                    TaskbarAnchor.LEFT -> slot.start
                    TaskbarAnchor.RIGHT -> slot.start + slot.width - width
                    TaskbarAnchor.CENTER -> taskbar.left + (taskbar.width() - width) / 2
                } + (s.xOffset * scale).toInt()
                val y = taskbar.top + (s.yOffset * scale).toInt()
                return Geometry(x, y, width, height, slot)
            }
        }
    }

    /** 画布尺寸跟着窗口走；没变就复用，不要在每一帧新建。 */
    private fun ensureCanvas(
        image: BufferedImage?, width: Int, height: Int
    ): BufferedImage? {
        if (image != null && image.width == width && image.height == height) {
            return image
        }
        if (width <= 0 || height <= 0) {
            return image
        }
        return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE)
    }

    /**
     * 认领本窗格负责的任务栏：0 号管主屏，1..3 号按枚举顺序认领副屏。
     * 副屏窗格在没接副屏时返回 null，安静等待热插拔回来。
     */
    private fun pickMyTaskbar(taskbars: List<Win32.Taskbar>): Win32.Taskbar? =
        if (slotIndex == 0) {
            taskbars.firstOrNull { !it.secondary }
        } else {
            taskbars.filter { it.secondary }.getOrNull(slotIndex - 1)
        }

    /** 动作 → 推屏方向（-1 内容左移 = 下一首；+1 内容右移 = 上一首；0 不动画）。 */
    private fun slideDirectionFor(action: ClickAction): Int = when (action) {
        ClickAction.NEXT -> -1
        ClickAction.PREVIOUS -> 1
        else -> 0
    }

    /** 按目标尺寸复用离屏图，避免每次推屏都新建。 */
    private fun reuseImage(reference: BufferedImage, current: BufferedImage?): BufferedImage =
        if (current != null && current.width == reference.width && current.height == reference.height) {
            current
        } else {
            BufferedImage(reference.width, reference.height, BufferedImage.TYPE_INT_ARGB_PRE)
        }

    /** 手势触发瞬间把当前屏幕内容留一张快照，作为推屏的「旧页面」。 */
    private fun snapshotForPush(canvas: BufferedImage) {
        val snapshot = reuseImage(canvas, pushOldImage)
        pushOldImage = snapshot
        val g = snapshot.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.drawImage(canvas, 0, 0, null)
        } finally {
            g.dispose()
        }
    }

    /** 把推屏的新歌内容画到离屏图上（推屏期间各帧复用，不再逐帧排版/贴图）。 */
    private fun preparePushFrozen(
        canvas: BufferedImage,
        frame: io.github.hiki.spwtaskbarlyricsenhanced.render.LyricsFrame,
        s: RenderSettings,
        dpiScale: Double,
        painter: LyricsPainter
    ) {
        val frozen = reuseImage(canvas, pushScratch)
        pushScratch = frozen
        painter.paint(frozen, frame, s, dpiScale, null, 0.0)
        pushFrozenImage = frozen
    }

    /** 垂直手势触发距离：水平阈值的 ~45%，夹在 16..48px（窗口只有几十像素高）。 */
    private fun verticalThresholdFor(horizontal: Int): Int =
        (horizontal * 0.45).roundToInt().coerceIn(16, 48)

    /**
     * 算出这一帧真正需要重绘的区域。
     *
     * 只在"没有换句过渡、没有换歌/封面淡化、没有背景收缩、文字颜色不在过渡"
     * 的稳定帧里使用：此时只有逐字扫描（文字区）和频谱（频谱区）会变，
     * 背景和封面可以保留上一帧像素。
     *
     * @return null 表示没有可裁剪的动态区域（交给整帧绘制）
     */
    private fun partialDirtyRect(
        s: RenderSettings,
        painter: LyricsPainter,
        dpiScale: Double,
        canvas: BufferedImage
    ): HitRect? {
        if (!LyricsStore.playingEffective) return null
        val layout = LyricsLayout.scale(dpiScale, s)
        val rects = ArrayList<HitRect>(2)
        val padX = maxOf(10, (14.0 * layout).toInt())
        val textDynamic = s.wordScanning || s.romajiMode != RomajiMode.OFF
        if (textDynamic) {
            painter.lastTextRect()?.let {
                // 竖向直接用整列画布高度：字形上缘、阴影模糊、长音强调的抬升/放大
                // 都可能超出歌词框；只按框裁剪会在顶部切掉一小条、并留下残影。
                // 有封面时左边少留（避免和封面相交导致每帧重画封面）；
                // 没封面时留够余量，覆盖长音强调放大后可能超出行首的字形。
                val leftPad = if (painter.lastCoverRect() != null) 4 else padX
                rects += HitRect(
                    it.left - leftPad, 0, it.right + padX, canvas.height
                )
            }
        }
        if (s.vizEnabled) {
            painter.lastVizRect()?.let {
                rects += HitRect(
                    it.left - 6, 0, it.right + 6, canvas.height
                )
            }
        }
        if (rects.isEmpty()) return null
        var r = rects[0]
        for (i in 1 until rects.size) r = r.union(rects[i])
        return HitRect(
            r.left.coerceAtLeast(0),
            r.top.coerceAtLeast(0),
            r.right.coerceAtMost(canvas.width),
            r.bottom.coerceAtMost(canvas.height)
        )
    }

    /** 把捏好的旧画面快照画回画布（甩动阶段保持旧歌，不提前露新歌）。 */
    private fun paintSnapshot(canvas: BufferedImage) {
        clearFrame(canvas)
        val old = pushOldImage ?: return
        if (old.width != canvas.width || old.height != canvas.height) return
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.drawImage(old, 0, 0, null)
        } finally {
            g.dispose()
        }
    }

    /**
     * 甩动反馈：给「手势已收到」的即时反馈。
     *
     * 不同切歌动画用不同反馈：推屏水平轻移，上推垂直轻移，缩放用极轻的缩放脉冲，
     * 淡入淡出不做位移（否则会和"内容没动"的预期打架，显得割裂）。
     */
    private fun applySwipeFeedback(
        canvas: BufferedImage,
        s: RenderSettings,
        nowNanos: Long
    ) {
        val t = ((nowNanos - pushStartedNanos) / 1_000_000.0).coerceIn(0.0, NUDGE_MS)
        val k = kotlin.math.sin(Math.PI * t / NUDGE_MS)
        if (k <= 0.0) return
        val amp = when (activePushStyle) {
            SwipeAnimation.SLIDE -> canvas.width * 0.05
            SwipeAnimation.SLIDE_UP -> canvas.height * 0.06
            else -> 0.0
        }
        val (dx, dy) = swipeFeedbackOffset(activePushStyle, pushDir, amp, k)
        applyNudgeTransform(canvas, dx, dy, swipeFeedbackScale(activePushStyle, k))
    }

    /** 把画布内容按 (dx,dy) 平移 + 绕中心缩放；用于甩动反馈。 */
    private fun applyNudgeTransform(
        canvas: BufferedImage,
        dx: Double,
        dy: Double,
        scale: Double
    ) {
        if (kotlin.math.abs(dx) < 0.5 && kotlin.math.abs(dy) < 0.5 && scale == 1.0) return
        val temp = reuseImage(canvas, pushTemp)
        pushTemp = temp
        val copy = temp.createGraphics()
        try {
            copy.composite = AlphaComposite.Src
            copy.drawImage(canvas, 0, 0, null)
        } finally {
            copy.dispose()
        }
        clearFrame(canvas)
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.SrcOver
            g.setRenderingHint(
                java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR
            )
            val w = canvas.width.toDouble()
            val h = canvas.height.toDouble()
            val at = java.awt.geom.AffineTransform()
            if (scale != 1.0) {
                at.translate(w / 2.0, h / 2.0)
                at.scale(scale, scale)
                at.translate(-w / 2.0, -h / 2.0)
            }
            at.translate(dx, dy)
            g.drawImage(temp, at, null)
        } finally {
            g.dispose()
        }
    }

    /**
     * 推屏的一帧：旧内容滑出、新内容从反方向滑入。
     *
     * 新内容画在离屏图上，再和旧快照按水平偏移合成——直接改画布像素做不到
     * 「两块内容同时移动」。返回 true 表示动画已结束。
     */
    private fun paintPushFrame(
        canvas: BufferedImage,
        frame: io.github.hiki.spwtaskbarlyricsenhanced.render.LyricsFrame,
        s: RenderSettings,
        dpiScale: Double,
        nowNanos: Long,
        painter: LyricsPainter
    ): Boolean {
        // 优先用推屏开始时冻结的新歌帧：动画期间内容不再变化
        val frozen = pushNewFrame ?: frame
        // vblank 对齐由外层帧循环统一负责（见 useVblank），这里直接用本帧时刻。
        val alignedNow = nowNanos
        val progress =
            (((alignedNow - pushStartedNanos) / 1_000_000.0) / PUSH_DURATION_MS)
                .coerceIn(0.0, 1.0)
        // ease-in-out cubic：起步与收尾都慢，中段快，比纯缓出更「顺」
        val ease = if (progress < 0.5) {
            4.0 * progress * progress * progress
        } else {
            1.0 - Math.pow(-2.0 * progress + 2.0, 3.0) / 2.0
        }
        val scratch = pushFrozenImage ?: run {
            val created = reuseImage(canvas, pushScratch)
            pushScratch = created
            painter.paint(created, frozen, s, dpiScale, null, 0.0)
            pushFrozenImage = created
            created
        }
        clearFrame(canvas)
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.SrcOver
            g.setRenderingHint(
                java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR
            )
            val w = canvas.width.toDouble()
            val h = canvas.height.toDouble()
            val old = pushOldImage
            val cx = w / 2.0
            val cy = h / 2.0

            fun drawLayer(
                image: java.awt.image.BufferedImage,
                alpha: Float,
                scale: Double,
                dx: Double,
                dy: Double
            ) {
                if (alpha <= 0.002f) return
                val at = java.awt.geom.AffineTransform()
                if (scale != 1.0) {
                    at.translate(cx, cy)
                    at.scale(scale, scale)
                    at.translate(-cx, -cy)
                }
                at.translate(dx, dy)
                val previous = g.composite
                g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
                g.drawImage(image, at, null)
                g.composite = previous
            }

            val (oldOffset, newOffset) =
                swipeLayerOffsets(activePushStyle, pushDir, ease, w, h)
            when (activePushStyle) {
                SwipeAnimation.SLIDE, SwipeAnimation.SLIDE_UP -> {
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, 1f, 1.0, oldOffset.first, oldOffset.second)
                    }
                    drawLayer(scratch, 1f, 1.0, newOffset.first, newOffset.second)
                }

                SwipeAnimation.FADE -> {
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, (1.0 - ease).toFloat(), 1.0, 0.0, 0.0)
                    }
                    drawLayer(scratch, ease.toFloat(), 1.0, 0.0, 0.0)
                }

                SwipeAnimation.ZOOM -> {
                    // 缩放幅度做大（0.80 → 1.0，旧层放大到 1.15 淡出），
                    // 与"纯淡入淡出"在开背景收缩时也能明显区分
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, (1.0 - ease).toFloat(), 1.0 + 0.15 * ease, 0.0, 0.0)
                    }
                    drawLayer(scratch, ease.toFloat(), 0.80 + 0.20 * ease, 0.0, 0.0)
                }
            }
        } finally {
            g.dispose()
        }
        if (progress >= 1.0) {
            pushOldImage = null
            pushTemp = null
            pushNewFrame = null
            pushFrozenImage = null
        }
        return progress >= 1.0
    }

    /**
     * 点击监听线程。
     *
     * 分层窗口的鼠标命中测试在不同 Windows 版本/合成器上表现不一致（实测收不到
     * WM_LBUTTONUP），所以不依赖窗口消息：独立线程以 10ms 间隔轮询左键状态与光标位置，
     * 按下与松开都落在同一命中区域、且按住不超过 1.2 秒才算一次点击。
     * 窗口保持点击穿透，不挡任务栏。
     */
    private fun startClickWatcher(
        win: TaskbarLayerWindow,
        painter: LyricsPainter,
        gen: Int
    ) {
        val thread = Thread {
            var threshold = effective(settingsProvider()).gestureThresholdPx
            var gesture = PointerGesture(
                swipeThresholdPx = threshold,
                verticalThresholdPx = verticalThresholdFor(threshold)
            )
            // 线程启动时按键若已经按下，这次不算（按下可能发生在窗口之前）
            gesture.prime(Win32.leftButtonDown())
            var s = effective(settingsProvider())
            var tick = 0
            // 全屏遮挡检测缓存（光标不动时复用，见循环内说明）
            var fullscreenCovers = false
            var fullscreenX = Int.MIN_VALUE
            var fullscreenY = Int.MIN_VALUE
            var fullscreenCheckedAt = 0L
            while (active(gen) && win.isAlive()) {
                // 设置快照每 ~80ms 刷一次就够；副屏窗格的 effective() 会拷贝对象，
                // 125Hz 地拷没必要。
                if (tick % 8 == 0) {
                    s = effective(settingsProvider())
                }
                tick++
                // 点击与手势并存：短按触发点击，拖动触发手势（由 PointerGesture 区分）。
                // 手势开启时「点歌词暂停」独立于点击总开关，不会被它关掉。
                val effectiveTextClick = s.effectiveClickText()
                val effectiveCoverClick = s.effectiveClickCover()
                val effectiveVizClick = s.effectiveClickViz()
                val clickActive = effectiveTextClick != ClickAction.NONE ||
                    effectiveCoverClick != ClickAction.NONE ||
                    effectiveVizClick != ClickAction.NONE
                val gestureActive = s.gestureEnabled &&
                    (s.swipeRight != ClickAction.NONE || s.swipeLeft != ClickAction.NONE)
                val on = (clickActive || gestureActive) && win.lastWindowAlpha() > 8
                if (!on) {
                    gesture.reset()
                    Thread.sleep(120L)
                    continue
                }
                if (s.gestureThresholdPx != threshold) {
                    threshold = s.gestureThresholdPx
                    gesture = PointerGesture(
                        swipeThresholdPx = threshold,
                        verticalThresholdPx = verticalThresholdFor(threshold)
                    )
                }
                // 点击/手势只在「歌词窗口真的显示在屏幕上、且光标就在窗口内」时处理：
                // · 任务栏自动缩回 / 被全屏窗口盖住时，窗口坐标是旧的或根本不可点；
                // · 以前只比对旧的 screenX/screenY，全屏时点屏幕边缘会误触发。
                val down = Win32.leftButtonDown()
                val cursor = Win32.cursorPos()
                val live = runCatching { Win32.rectOf(win.handle()) }.getOrNull()
                val overWindow = cursor != null && live != null && Win32.pointIn(live, cursor.x, cursor.y)
                // 全屏检测要枚举前台窗口 + 显示器信息（4 个系统调用）：光标不动时
                // 250ms 内直接复用结果，别在空闲时白跑。
                val nowMs = System.currentTimeMillis()
                if (cursor != null &&
                    (nowMs - fullscreenCheckedAt >= 250L ||
                        kotlin.math.abs(cursor.x - fullscreenX) > 16 ||
                        kotlin.math.abs(cursor.y - fullscreenY) > 16)
                ) {
                    fullscreenCovers = Win32.coveredByFullscreenForeground(cursor.x, cursor.y)
                    fullscreenX = cursor.x
                    fullscreenY = cursor.y
                    fullscreenCheckedAt = nowMs
                }
                val blockedByFullscreen = cursor != null && fullscreenCovers
                // 窗口隐藏/被全屏盖住：任何手势都不该继续
                if (!win.isShown() || blockedByFullscreen) {
                    if (blockedByFullscreen) Diag.count("pointer.blocked.fullscreen")
                    else Diag.count("pointer.blocked.hidden")
                    gesture.reset()
                    Thread.sleep(100L)
                    continue
                }
                if (!overWindow) {
                    // 垂直拖动时指针很快离开矮窗口：只要手势是从歌词区域按下的，
                    // 就继续跟踪（局部坐标可以是窗口外的负数/大数）。
                    if (!gesture.tracking()) {
                        Diag.count("pointer.blocked.outside")
                        gesture.reset()
                        Thread.sleep(100L)
                        continue
                    }
                }
                // 用**实时**窗口矩形换算局部坐标：任务栏移动/缩放后旧坐标会偏
                val localX = cursor!!.x - live!!.left
                val localY = cursor.y - live.top
                val regionNow = painter.lastHitRegions()?.regionAt(localX, localY)
                val event = if (localX != null && localY != null) {
                    gesture.onPoll(
                        nowMs, down,
                        localX, localY, regionNow, clickActive, gestureActive
                    )
                } else {
                    null
                }
                when (event) {
                    is PointerEvent.Click -> {
                        Diag.mark("click", event.region.name)
                        ClickActions.dispatch(
                            when (event.region) {
                                HitRegion.COVER -> effectiveCoverClick
                                HitRegion.VIZ -> effectiveVizClick
                                HitRegion.TEXT -> effectiveTextClick
                            }
                        )
                    }
                    is PointerEvent.Swipe -> {
                        val action = if (event.direction > 0) s.swipeRight else s.swipeLeft
                        Diag.mark(
                            "swipe",
                            (if (event.direction > 0) "right:" else "left:") + action.name
                        )
                        pendingPushStyle = null
                        val dir = slideDirectionFor(action)
                        if (dir != 0) {
                            pendingPushOldKey = LyricsStore.song?.key
                            pendingPushDir = dir
                        }
                        ClickActions.dispatch(action)
                    }
                    is PointerEvent.VerticalSwipe -> {
                        val up = event.direction < 0
                        val action = if (up) s.swipeUp else s.swipeDown
                        Diag.mark(
                            "swipe",
                            (if (up) "up:" else "down:") + action.name
                        )
                        // 垂直拖动固定用上推动画：向上滑 = 下一首（内容上推），
                        // 向下滑 = 上一首（内容下推）
                        pendingPushStyle = SwipeAnimation.SLIDE_UP
                        val dir = slideDirectionFor(action)
                        if (dir != 0) {
                            pendingPushOldKey = LyricsStore.song?.key
                            pendingPushDir = dir
                        }
                        ClickActions.dispatch(action)
                    }
                    null -> Unit
                }
                // 按键没按下时降一半轮询频率：点击仍然够灵敏（一次点击通常 80ms+），
                // 但空闲时少一半系统调用；按下期间保持 10ms 以保证手势跟手。
                Thread.sleep(if (down) 10L else 20L)
            }
        }
        thread.isDaemon = true
        thread.name = if (isSecondaryPane) "spw-click-watch-2" else "spw-click-watch"
        thread.start()
    }

    private fun paneLabel(): String =
        if (slotIndex == 0) I18n.t(Str.PANE_PRIMARY) else I18n.t(Str.PANE_SECONDARY, slotIndex)

    private fun describeState(
        taskbar: Win32.Taskbar, g: Geometry, s: RenderSettings
    ): String {
        val mode = if (s.embed) I18n.t(Str.MODE_EMBED) else I18n.t(Str.MODE_FLOATING)
        val origin = LyricsStore.lyricsOrigin.name.lowercase()
        return I18n.t(
            Str.STATE_FMT, mode, g.slot.start, g.slot.width, g.width, g.height,
            taskbar.dpi, origin
        )
    }

    /**
     * 等到 [targetNanos]；返回 true 表示是被 [wake] 提前叫醒的。
     *
     * 用条件变量的 `awaitNanos` 而不是 `Thread.sleep`，有两个好处：
     * 1. 歌词一变就能立刻醒（换行动画的起始延迟从最坏 33ms 降到接近 0）；
     * 2. `stop()` 不用干等当前这一拍走完。
     */
    private fun waitUntil(targetNanos: Long, gen: Int, spin: Boolean = true): Boolean = tickLock.withLock {
            val start = wakeCounter
            var woken = false
            while (active(gen)) {
                val remaining = targetNanos - System.nanoTime()
                if (remaining <= 0) {
                    break
                }
                if (wakeCounter != start) {
                    woken = true
                    break
                }
                // 低性能模式（或不在动画中）完全不自旋：那 1ms 自旋只对
                // 60fps 以上的帧对齐有意义，平时是纯烧 CPU。
                if (!spin || remaining > SPIN_WINDOW_NANOS) {
                    try {
                        val wait = if (spin) remaining - SPIN_WINDOW_NANOS else remaining
                        tick.awaitNanos(wait)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                } else {
                    // 最后一段自旋收尾。等待唤醒的实际时刻有 ±1ms 的浮动，
                    // 用自旋把帧间隔钉死：实测抖动从 1.31ms 降到 0.65ms。
                    Thread.onSpinWait()
                }
            }
            woken
        }

    private fun sleep(ms: Long, gen: Int) {
        waitUntil(System.nanoTime() + ms * 1_000_000L, gen, spin = false)
    }

    /** 当前线程是否还是「现在这一代」的渲染线程。 */
    private fun active(gen: Int): Boolean = running && gen == generation

    private companion object {

        /** 手势推屏动画时长（毫秒）。 */
        const val PUSH_DURATION_MS = 420.0

        /** 手势后等新歌词的最长时间；超时就放弃推屏，按普通换句处理。 */
        const val PUSH_WAIT_TIMEOUT_MS = 3000.0

        /** 甩动反馈：最大偏移占画布宽度比例与回落时长。 */
        const val NUDGE_RATIO = 0.05
        const val NUDGE_MS = 300.0

        /** 字体预热是全局状态活，多窗格并发注册字体会互相踩，串行做。 */
        val PRELOAD_LOCK = Any()
        /**
         * 静止时的节拍：30fps。
         *
         * 没有滚动动画要播时，画面里动的只有逐字扫描高亮（约 100px/s，
         * 30fps 下每帧走 3px，看不出台阶），没必要跟着刷新率烧 CPU——
         * 每帧都要 `UpdateLayeredWindow`，是会让 DWM 一直忙的。
         */
        const val IDLE_FRAME_NANOS = 1_000_000_000L / 30

        /**
         * 完全隐藏之后（淡出已走完）的节拍：10fps。
         *
         * 这时候画面是空的，继续画只是白烧 CPU；但循环本身不能停——
         * 消息泵还要跑，而且恢复播放时要在下一拍就发现。
         * 歌词事件会直接 [wake] 渲染线程，所以恢复不会因此慢半拍。
         */
        const val HIDDEN_FRAME_NANOS = 1_000_000_000L / 10

        /** 帧末尾的自旋窗口，1ms。见 [waitUntil]。 */
        const val SPIN_WINDOW_NANOS = 1_000_000L

        /**
         * 启动时主动让给宿主的时间，毫秒。
         *
         * 宿主刚打开那几秒自己也在抢 CPU（类加载、读曲库、首屏）。我们这边的预热
         * 是字体子系统 + 首次 Java2D 绘制，本机实测 636ms，落在这一刻正好跟它撞车，
         * 结果就是"每次打开 SFW 都卡一阵，过一会才好"。先让出这段时间再预热。
         *
         * 代价：歌词比之前晚这么久出现。嫌慢就调小（0 = 完全不让，回到旧行为）。
         */
        const val INIT_GRACE_MS = 1200L

        /**
         * `stop()` 等待渲染线程收摊的上限。
         *
         * 必须容得下「最长的一次外环等待 500ms」+「退出淡出 [EXIT_FADE_MAX_NANOS]」，
         * 否则淡出会被从中间掐断，画面就又变回一刀切了。
         */
        const val STOP_TIMEOUT_MS = 2500L

        /**
         * 退出淡出的硬上限。
         *
         * 宿主可能在关窗流程里（SPW 正在退出），插件没有资格把它拖住：
         * 正常淡出是 300ms + 一两帧余量，这里给到两倍多，够用了。
         */
        const val EXIT_FADE_MAX_NANOS = 700_000_000L


        const val REBUILD_DELAY_MS = 400L

        /**
         * 重扫任务栏空闲区的间隔。
         *
         * 图标增减会让空闲段变化，得看一眼；但 `findTaskbars` + `freeSlots` 要枚举窗口，
         * 逐帧做太贵，500ms 足够（原版 WPF 也是绑 Rect 变化事件，不是逐帧算）。
         */
        const val SCAN_INTERVAL_MS = 500L

        /** 空闲区至少要这么宽才值得放歌词。 */
        const val MIN_SLOT_WIDTH = 140


    }
}

/**
 * 渲染器门面：为**每条任务栏**各起一个 [TaskbarPane] 窗格。
 *
 * 副屏支持的做法是「窗格认领制」：0 号窗格管主任务栏，1..[MAX_PANES]-1 号
 * 按枚举顺序认领副屏任务栏。没接副屏的窗格安静等待，热插拔后自动各就各位；
 * Explorer 重启后各自重建各自的窗口。所有窗格共享歌词内容与设置；逐字高亮、
 * 换行动画的时间线各自独立但输入相同，观感一致。
 */
class TaskbarRenderer(private val settingsProvider: () -> RenderSettings) {

    private val panes: List<TaskbarPane> =
        (0 until MAX_PANES).map { TaskbarPane(settingsProvider, it) }


    @Synchronized
    fun start() {
        panes.forEach { it.start() }
    }

    @Synchronized
    fun stop() {
        // 各窗格并行淡出收摊：总共一份时间预算，不按窗格数翻倍
        val deadline = System.currentTimeMillis() + STOP_TIMEOUT_ALL
        for (pane in panes) {
            pane.stop(deadline - System.currentTimeMillis())
        }
        VizLevels.stop()

    }

    fun restart() {
        stop()
        start()
    }

    /** 歌词或播放状态刚变过，让所有窗格立刻画一帧。 */
    fun wake() {
        panes.forEach { it.wake() }
    }

    /** 各窗格状态汇总；没有窗格报出内容时显示「未启动」。 */
    fun status(): String {
        val parts = panes.map { it.status() }
            .filter { it.isNotBlank() }
        return if (parts.isEmpty()) I18n.t(Str.STATUS_NOT_STARTED) else parts.joinToString(I18n.t(Str.STATUS_JOIN))
    }

    fun error(): String? = panes.firstNotNullOfOrNull { it.error() }


    private companion object {
        /** 主屏 1 块 + 副屏最多 3 块。 */
        const val MAX_PANES = 4

        /** 所有窗格加起来的收摊时间上限；单窗格见 TaskbarPane 的 STOP_TIMEOUT_MS。 */
        const val STOP_TIMEOUT_ALL = 3000L
    }
}

/**
 * `timeBeginPeriod(1)` 是**整机**资源，所有窗格共用一份引用计数：
 * 任何一个窗格的画面在动就保持 1ms 粒度，全部放手才归还。
 */
private object HiResTimer {
    private val lock = Any()
    private var users = 0

    fun acquire() = synchronized(lock) {
        if (users++ == 0) {
            Win32.beginHighResolutionTimer()
        }
    }

    fun release() = synchronized(lock) {
        if (users > 0 && --users == 0) {
            Win32.endHighResolutionTimer()
        }
    }
}