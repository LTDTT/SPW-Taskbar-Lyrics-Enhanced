package io.github.hiki.spwtaskbarlyricsenhanced.render

import com.sun.jna.Pointer
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.roundToInt

/**
 * 一个窗格的**窗口生命周期宿主**：找任务栏、算几何、建/拆窗口、推帧、消息泵、
 * 点击监听线程的启停，全在这里。
 *
 * 为什么要单独一层：这些逻辑原来和帧内容（`buildFrame`、换句过渡、推屏状态机、
 * 显隐淡出）挤在同一个 `loop()` 里，窗口是局部变量，几何是散落的 `var`，
 * 任何与窗口相关的改动都得通读整段帧循环。拆开之后：
 *
 * - **窗口与几何**（本类）：Win32 资源、位置尺寸、DPI、任务栏扫描；
 * - **内容与时间线**（`TaskbarPane`）：这一帧画什么、alpha 多少、推屏/过渡。
 *
 * 所有方法都必须在**创建窗口的渲染线程**上调用（Win32 的要求）。
 * 本类不建线程、不管帧节拍，只记一个 `gen` 快照——它决定 `ClickWatcher` 的
 * 生存期：代数一变（`stop()`/`restart()`），旧窗口的监听线程自行退出。
 *
 * 方案见 `docs/refactor/windowhost.md`。
 */
internal class WindowHost(
    private val slotIndex: Int,
    /** 创建它的渲染线程代数；只读快照，见类注释。 */
    val gen: Int,
    private val isSecondaryPane: Boolean,
    /** 本窗格的有效设置（副屏覆盖已由窗格层应用）。 */
    private val effectiveSettings: () -> RenderSettings,
    /** 渲染线程是否还是「这一代」；给 `ClickWatcher` 判断退出用。 */
    private val isThreadActive: (Int) -> Boolean,
    /** 屏幕刷新率；退出淡出的步长按它算（每次渲染线程启动只查一次）。 */
    private val refreshHz: Int,
    /** 整机定时器粒度开关；`timeBeginPeriod(1)` 是窗格间共享的引用计数。 */
    private val setHiRes: (Boolean) -> Unit,
    /** 手势请求的接收端（窗格层持有推屏状态机）。 */
    private val requestPush: (Int, String?, SwipeAnimation?) -> Unit,
    private val verticalThresholdFor: (Int) -> Int
) {

    /** 每窗格一套绘制状态（掩膜/平滑/命中区域缓存都在里面）。 */
    val painter = LyricsPainter()

    /** 当前窗口；`null` 表示还没建或已经拆掉。 */
    var window: TaskbarLayerWindow? = null
        private set

    /** 离屏画布；尺寸跟着窗口走，没变就复用。 */
    var canvas: BufferedImage? = null
        private set

    /** 本窗格认领的任务栏。 */
    var taskbar: Win32.Taskbar? = null
        private set

    /** 任务栏物理高度（= 窗口高度）。 */
    var taskbarHeight: Int = 0
        private set

    /** 最近一次算出的窗口几何。 */
    var geometry: Geometry? = null
        private set

    /** 任务栏 DPI / 96。收尾淡出时可能还没拿到新的任务栏信息，所以保留上一轮的值。 */
    var dpiScale: Double = 1.0
        private set

    /** 影响窗口几何的设置 + 任务栏身份的快照；变了才重算位置。 */
    var geometryKey: String = ""
        private set

    /** 上一次扫描任务栏的时刻。 */
    var lastScanAt: Long = 0L
        private set

    /** 最近一次建窗失败的原因；[reopen] 返回 false 时窗格层拿它写状态/诊断。 */
    var createError: Throwable? = null
        private set

    /** 空闲区选择器，带迟滞；见 [SlotChooser]。 */
    private val slotChooser = SlotChooser(MIN_SLOT_WIDTH)

    // ── 任务栏扫描 ──────────────────────────────────────────────────────

    /**
     * 外环的一次任务栏扫描：枚举 → 认领本窗格的任务栏 → 方向校验 → 算初始几何。
     *
     * 认领规则：0 号管主屏，1..3 号按枚举顺序认领副屏（热插拔后自动各就各位）。
     * 扫描成功时刷新 [taskbar]/[taskbarHeight]/[dpiScale]——**侧边任务栏那条分支
     * 用的是刚拿到的 dpi**（与重构前一致）。
     */
    fun scan(settings: RenderSettings): Scan {
        val taskbars = Win32.findTaskbars()
        if (taskbars.isEmpty()) {
            return Scan.NoTaskbars
        }
        val mine = pickMyTaskbar(taskbars) ?: return Scan.NotMyTaskbar
        taskbar = mine
        taskbarHeight = mine.height()
        dpiScale = mine.dpi / 96.0

        // 任务栏在屏幕左侧或右侧（纵向）时，整条布局模型不适用：
        // 宽度沿 x、槽位按图标横排、缩放按高度算——纵向时"高度"是整屏高度，
        // 以前会建出一个和屏幕一样高、字号放大二十倍的窗口。
        if (!TaskbarGeometry.isSupported(mine.width(), mine.height())) {
            return Scan.Unsupported(
                sideways = TaskbarGeometry.orientation(mine.width(), mine.height()) ==
                    TaskbarOrientation.VERTICAL
            )
        }

        // 回到外层说明刚换过任务栏（Explorer 重启之类），
        // 上一轮占住的那块空闲区未必还在，重新评估一次。
        slotChooser.reset()
        val g = Geometry.of(mine, settings, slotChooser) ?: return Scan.NoSlot
        geometry = g
        return Scan.Ready(g)
    }

    /**
     * 建窗后第一次摆位：备好画布、Move/Resize、记下几何快照。
     *
     * @return 可用的画布；`null` 表示尺寸非法（调用方 `continue`，窗口保持原样）
     */
    fun applyInitial(geometry: Geometry, settings: RenderSettings): BufferedImage? {
        val win = window ?: return null
        val sized = ensureCanvas(canvas, geometry.width, geometry.height) ?: return null
        canvas = sized
        win.setBounds(geometry.x, geometry.y, geometry.width, geometry.height)
        this.geometry = geometry
        val mine = requireNotNull(taskbar)
        geometryKey = settings.geometryKey(nativeHandle(mine), mine.dpi, taskbarHeight)
        lastScanAt = System.currentTimeMillis()
        return sized
    }

    /**
     * 内层的几何刷新：设置一变就重算，另外每 [SCAN_INTERVAL_MS] 重扫一次任务栏
     * ——图标增减会改变空闲区。
     *
     * 这里只做 Move/Resize，**不重建窗口**：调整位置/宽度时画面必须全程可见，
     * 销毁再建会有几百毫秒黑屏。
     */
    fun relayout(settings: RenderSettings): Relayout {
        val mine = taskbar
        val key = if (mine != null) {
            settings.geometryKey(nativeHandle(mine), mine.dpi, taskbarHeight)
        } else {
            ""
        }
        val nowMs = System.currentTimeMillis()
        val due = nowMs - lastScanAt >= SCAN_INTERVAL_MS
        if (mine == null || (key == geometryKey && !due)) {
            return Relayout.Unchanged
        }
        lastScanAt = nowMs
        geometryKey = key

        // 任务栏被拖到屏幕侧边时，手里这份 Taskbar 的矩形已经过时，
        // 再算下去会得到畸形窗口。回外层重新挑任务栏并给出状态。
        val fresh = Win32.rectOf(mine.hwnd)
        if (fresh != null && !TaskbarGeometry.isSupported(fresh.width(), fresh.height())) {
            return Relayout.TaskbarUnsupported
        }
        val g = Geometry.of(mine, settings, slotChooser)
            ?: return Relayout.NoSlot
        val resized = ensureCanvas(canvas, g.width, g.height)
            ?: return Relayout.NoCanvas
        canvas = resized
        geometry = g
        window?.setBounds(g.x, g.y, g.width, g.height)
        return Relayout.Resized(g)
    }

    // ── 建窗 / 拆窗 ────────────────────────────────────────────────────

    /**
     * 重建窗口：拆旧的（[animateOld] 时按显隐曲线淡出）→ 建新的 → 重置画布与点击监听。
     *
     * 这是**唯一**的建窗入口：父窗口（嵌入 ↔ 浮动条）是 `CreateWindowEx` 时定死的，
     * 换它只能重建。
     *
     * @param content 退出淡出要画的最后一帧；`null` 表示没有画面可淡
     * @param onResetContent 新窗口就绪后的**窗格层**重置：推屏状态机清零、
     *   淡入起点、旧内容作废。这几样属于内容层，host 不碰，但由 reopen 统一触发，
     *   避免"忘了重置"导致新窗口一出现就带着旧动画或旧画面。
     * @return 是否建成；失败时 [createError] 带原因，[window] 保持 `null`
     */
    fun reopen(
        geometry: Geometry,
        embed: Boolean,
        settings: RenderSettings,
        content: LyricsFrame?,
        fade: SurfaceFade,
        animateOld: Boolean,
        onResetContent: () -> Unit
    ): Boolean {
        createError = null
        val old = window
        if (old != null) {
            dismiss(content, settings, animateOld, fade)
        }
        this.geometry = geometry
        val parent = requireNotNull(taskbar)
        val created = try {
            TaskbarLayerWindow(
                parent.hwnd, geometry.x, geometry.y,
                geometry.width, geometry.height, embed
            )
        } catch (t: Throwable) {
            createError = t
            window = null
            return false
        }
        window = created
        onResetContent()
        startWatcher(created)
        // 新窗口从「完全隐藏」起步，画布也要重新来：它还没显示过任何东西
        canvas = null
        return true
    }

    /**
     * 收窗口：**先把 [fade] 跑到 0，再拆**。
     *
     * 这是「软件关闭时窗口直接消失」的根因所在。调用方一到 `destroy()`
     * 就当场把窗口拆了，中间根本不存在"过渡"——暂停隐藏那套淡出只管「内容」，
     * 管不到「窗口本身」。所以窗口的生命终点也接在同一条曲线上。
     *
     * 要点：
     * - **阻塞式**。调用方就是渲染线程自己，等待用 [park] 而不是窗格的 `waitUntil`
     *   ——后者的循环条件里带着 running 与 generation，退出时两者都已失效。
     * - 透明度仍交给分层窗口的 `sourceConstantAlpha`（见 [TaskbarLayerWindow.pushFrame]）。
     * - 有硬上限 [EXIT_FADE_MAX_NANOS]：宿主可能在关窗流程里，没资格拖住它。
     *
     * 结束后清空 [window]/[canvas]/[geometryKey]；内容层的 `lastContent` 由调用方清。
     *
     * @param animate false 时直接拆（画面本来就不存在的场合）
     */
    fun dismiss(
        content: LyricsFrame?,
        settings: RenderSettings,
        animate: Boolean,
        fade: SurfaceFade
    ) {
        val win = window ?: return
        val buf = canvas
        if (!animate || buf == null || content == null || !settings.animateAutoHide) {
            // 没有画面可以在上面淡的内容（从来没显示过、或用户关了动画），
            // 谈淡出没有意义
            win.destroy()
            window = null
            canvas = null
            geometryKey = ""
            return
        }

        fade.retarget(false, System.nanoTime())
        val layoutScale = LyricsLayout.scale(dpiScale, settings)
        val stepNanos = 1_000_000_000L / settings.effectiveFrameRate(refreshHz)
        val deadline = System.nanoTime() + EXIT_FADE_MAX_NANOS
        // 淡出也是逐帧动画：粒度不压到 1ms 的话，16ms 的步长会被取整成 31ms，
        // 看着是"顿"的。这段只有几百毫秒，用完立刻还回去。
        setHiRes(true)
        while (!fade.hidden() && System.nanoTime() < deadline) {
            val level = fade.level(System.nanoTime())
            val alpha = (level * 255.0).roundToInt().coerceIn(0, 255)
            val dy = if (level >= 1.0) 0.0 else SurfaceFade.offsetPx(level, layoutScale)
            painter.paint(buf, content, settings, dpiScale, null, dy)
            win.pushFrame(pixelsOf(buf), alpha)
            // 拆除期间也把消息泵着：系统随时可能发 WM_DESTROY 之类的过来
            win.pumpMessages()
            park(stepNanos)
        }
        // 落到 0 之后再补一帧，保证屏幕上的实际状态是"完全没了"，
        // 而不是停在一个肉眼看不出但也不彻底的中间值上
        clearCanvas(buf)
        win.pushFrame(pixelsOf(buf), 0)
        win.destroy()
        window = null
        canvas = null
        geometryKey = ""
        // 内容已经彻底消失，整机定时器粒度还回去
        setHiRes(false)
    }

    // ── 每帧的窗口操作 ─────────────────────────────────────────────────

    /** 处理本线程待处理的消息。 */
    fun pumpMessages() {
        window?.pumpMessages()
    }

    /** 推送一帧（窗口级透明度由 DWM 合成）。 */
    fun pushFrame(canvas: BufferedImage, windowAlpha: Int) {
        window?.pushFrame(pixelsOf(canvas), windowAlpha)
    }

    /** 窗口是否还活着（被外力销毁后要重建）。 */
    fun windowAlive(): Boolean = window?.isAlive() == true

    /** 承载窗口的任务栏是否还在（Explorer 重启后失效）。 */
    fun taskbarAlive(): Boolean = taskbar?.let { Win32.isAlive(it.hwnd) } == true

    /** 当前窗口的父子关系是否与设置一致（不一致只能重建）。 */
    fun embedMatches(embed: Boolean): Boolean = window?.embed() == embed

    /** 纯等待，不看 running / generation；见 [dismiss]。 */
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

    private fun startWatcher(win: TaskbarLayerWindow) {
        ClickWatcher(
            win = win,
            painter = painter,
            settingsProvider = effectiveSettings,
            isActive = { isThreadActive(gen) },
            isSecondaryPane = isSecondaryPane,
            requestPush = requestPush,
            verticalThresholdFor = verticalThresholdFor
        ).start()
    }

    /** 画布尺寸跟着窗口走；没变就复用，不要在每一帧新建。 */
    private fun ensureCanvas(
        current: BufferedImage?, width: Int, height: Int
    ): BufferedImage? {
        if (current != null && current.width == width && current.height == height) {
            return current
        }
        if (width <= 0 || height <= 0) {
            return current
        }
        return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE)
    }

    /** 认领本窗格负责的任务栏：0 号管主屏，1..3 号按枚举顺序认领副屏。 */
    private fun pickMyTaskbar(taskbars: List<Win32.Taskbar>): Win32.Taskbar? =
        if (slotIndex == 0) {
            taskbars.firstOrNull { !it.secondary }
        } else {
            taskbars.filter { it.secondary }.getOrNull(slotIndex - 1)
        }

    /** 扫描结果：窗格层据此写状态文本与等待节拍。 */
    internal sealed interface Scan {
        /** 系统里一条任务栏都没有（Explorer 还没起来/重启中）。 */
        data object NoTaskbars : Scan

        /** 有任务栏，但没轮到本窗格认领（副屏没接够）。 */
        data object NotMyTaskbar : Scan

        /** 本窗格的任务栏布局不支持；[sideways] 为真表示纵向。 */
        data class Unsupported(val sideways: Boolean) : Scan

        /** 任务栏有效，但没有够宽的空闲区。 */
        data object NoSlot : Scan

        /** 可以画了。 */
        data class Ready(val geometry: Geometry) : Scan
    }

    /** 几何刷新结果：窗格层据此决定"继续画 / 跳出内环 / 更新状态"。 */
    internal sealed interface Relayout {
        /** 没到重扫时间，几何也没变。 */
        data object Unchanged : Relayout

        /** 任务栏被拖到侧边或变形：回外层重新挑任务栏。 */
        data object TaskbarUnsupported : Relayout

        /** 暂时没有空闲区：画面保持原样，等下次重扫。 */
        data object NoSlot : Relayout

        /** 画布建不出来（尺寸非法）。 */
        data object NoCanvas : Relayout

        /** 几何变了：画布已换新、窗口已 Move/Resize。 */
        data class Resized(val geometry: Geometry) : Relayout
    }
}

/**
 * 窗口在某一帧该待的位置（屏幕坐标 + 物理像素）。
 *
 * 抽成一个量是因为它**每帧都可能变**：任务栏上的图标增减、用户拖偏移量、
 * 改宽度占比都会让它变。以前的做法是变了就把窗口拆了重建，代价是几百毫秒黑屏。
 */
internal data class Geometry(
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

/** 空闲区至少要这么宽才值得放歌词。 */
internal const val MIN_SLOT_WIDTH = 140

/**
 * 重扫任务栏空闲区的间隔。
 *
 * 图标增减会让空闲段变化，得看一眼；但 `findTaskbars` + `freeSlots` 要枚举窗口，
 * 逐帧做太贵，500ms 足够（原版 WPF 也是绑 Rect 变化事件，不是逐帧算）。
 */
internal const val SCAN_INTERVAL_MS = 500L

/**
 * 退出淡出的硬上限。
 *
 * 宿主可能在关窗流程里（SPW 正在退出），插件没有资格把它拖住：
 * 正常淡出是 300ms + 一两帧余量，这里给到两倍多，够用了。
 */
private const val EXIT_FADE_MAX_NANOS = 700_000_000L

/** 画布的像素数组（预乘 0xAARRGGBB）。 */
internal fun pixelsOf(image: BufferedImage): IntArray =
    (image.raster.dataBuffer as DataBufferInt).data

/** 把画布清成全透明。 */
internal fun clearCanvas(image: BufferedImage) {
    val g: Graphics2D = image.createGraphics()
    try {
        g.composite = AlphaComposite.Src
        g.color = Color(0, 0, 0, 0)
        g.fillRect(0, 0, image.width, image.height)
    } finally {
        g.dispose()
    }
}

/** `Pointer` → 用于 `geometryKey` 的句柄数值。 */
private fun nativeHandle(taskbar: Win32.Taskbar): Long = Pointer.nativeValue(taskbar.hwnd)
