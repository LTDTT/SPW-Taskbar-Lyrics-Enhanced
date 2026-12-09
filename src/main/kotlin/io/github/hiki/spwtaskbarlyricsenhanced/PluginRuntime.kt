@file:OptIn(UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced

import io.github.hiki.spwtaskbarlyricsenhanced.config.PluginSettings
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.CoverArt
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.CoverCache
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.SongLyricFiles
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.SongOffsets
import io.github.hiki.spwtaskbarlyricsenhanced.render.RenderSettings
import io.github.hiki.spwtaskbarlyricsenhanced.render.TaskbarRenderer
import com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi
import com.xuncorp.spw.workshop.api.WorkshopApi
import com.xuncorp.spw.workshop.api.config.ConfigHelper
import java.util.function.Consumer

/**
 * 插件运行期状态。
 *
 * 配置界面里的按钮是静态入口（`on_click` 要求公开静态无参方法），拿不到插件实例，
 * 所以这里用单例把运行时状态暴露出去。
 *
 * 渲染完全在插件进程内完成，**不需要任何外部程序**，因此这里没有子进程管理，
 * 只有渲染线程的启停与配置监听。
 */
object PluginRuntime {

    private val renderer = TaskbarRenderer { currentSettings() }

    @Volatile
    private var settings: PluginSettings? = null

    @Volatile
    private var listeners: List<Consumer<ConfigHelper>> = emptyList()

    @Volatile
    private var cachedSettings: RenderSettings = RenderSettings()

    @Volatile
    private var cacheStamp: Long = 0L

    @Volatile
    private var pluginVersion: String = "unknown"

    /** 配置重读的单飞锁：同时只允许一条线程去 stat / reload / snapshot。 */
    private val refreshLock = Any()

    /** 吸附线程的启停锁（与 [refreshLock] 分开，避免和宿主配置锁纠缠）。 */
    private val workerLock = Any()

    /** 最近一次配置变更的纳秒时刻；0 = 没有待吸附的变更。 */
    @Volatile
    private var lastChangeNanos: Long = 0L

    @Volatile
    private var snapWorker: Thread? = null

    @Volatile
    private var snapWorkerRunning: Boolean = false

    fun attach(settings: PluginSettings, pluginVersion: String) {
        resetIdlePolling()
        this.settings = settings
        this.pluginVersion = pluginVersion
    }

    fun detach() {
        settings = null
        cachedSettings = RenderSettings()
        cacheStamp = 0L
    }

    /** 返回是否成功启动。 */
    fun start(notify: Boolean): Boolean {
        val current = settings ?: return false

        // ⚠️ 这里**不要**调 Win32.isAvailable()。
        //
        // PF4J 的插件启动是同步的，start() 就跑在宿主的插件加载线程（也就是 UI 线程）
        // 上；而 Win32 的静态初始化要解压并加载 JNA 原生库——本机实测冷启动 196ms。
        // 宿主刚打开时自己也在加载类、读曲库，这 196ms 就叠在最前面，
        // 表现就是"每次打开 SFW 都要卡一下"。
        //
        // 原生接口检查已经挪到渲染线程（见 TaskbarRenderer.loop 的第一行），
        // 失败原因照样能在设置里的"显示当前状态"看到。

        // 注册配置监听：改设置后立刻让缓存失效，下一帧就用新值，不必等轮询
        if (listeners.isEmpty()) {
            listeners = current.observe { onSettingsChanged() }
        }

        // 显示位置从四档收成三档，老配置里的 "widest" 要改写成 "center"，
        // 否则设置界面的下拉框找不到对应项、那一行是空的
        current.migrateLegacyAnchor()
        // 封面尺寸/圆角从像素迁到百分比（迁移要读旧数值，必须在吸附改写之前做）
        current.migrateLegacyCoverSize()
        current.migrateLegacyCoverCorner()

        // 启动时先扫一遍：把旧的浮点数值一次性改写成字符串（新控件按字符串匹配）
        current.snapNumericSettings()

        refreshSettings(current)

        // 插件可能被反复启停：停用时解析线程会被关掉，启用时再拉起来。
        LyricsStore.start()
        // 宿主 1.20 提供权威 isPlaying：启动时补一次，修复偶发漏掉的 onIsPlayingChanged(true)
        runCatching { LyricsStore.resyncPlayingFromHost() }
        // 无歌词判定翻转时立刻唤醒渲染线程（提示不等下一个帧拍）
        LyricsStore.settleListener = { renderer.wake() }

        if (!cachedSettings.enabled) {
            if (notify) {
                WorkshopApi.ui.toast(I18n.t(Str.DISABLED_IN_SETTINGS), WorkshopApi.Ui.ToastType.Warning)
            }
            return false
        }

        // 封面后台解码完成后叫醒渲染线程补画
        CoverArt.start { renderer.wake() }
        renderer.start()
        // 1.19：用 LIBRARY_READ 补一次当前歌曲，拿回首曲的真实路径/封面。
        // 权限未授予时静默降级，仍会显示临时会话的歌词。
        LyricsStore.requestCurrentSong { renderer.wake() }
        if (notify) {
            WorkshopApi.ui.toast(I18n.t(Str.STARTED), WorkshopApi.Ui.ToastType.Success)
        }
        return true
    }

    /**
     * 强制重建任务栏窗口，用于排查显示异常。
     *
     * 这个入口是设置界面里的按钮，同样跑在宿主 UI 线程上，而 stop() 里要 join
     * 渲染线程（最长 STOP_TIMEOUT_MS）。把 stop+start 丢到一个短命线程上做，
     * 宿主线程立刻返回——否则点一下"重启任务栏歌词"，界面就僵在那。
     * 顺序执行是必须的：start() 复用同一个 running / generation 标志，必须先等旧线程退出。
     */
    fun restart(): Boolean {
        if (settings == null) {
            return false
        }
        cacheStamp = 0L
        Thread({ renderer.restart() }, "spw-taskbar-lyrics-restart").apply {
            isDaemon = true
            start()
        }
        return true
    }

    /**
     * 把所有设置写回默认值（设置界面「还原默认设置」按钮的入口）。
     *
     * 写盘是同步做的——六组配置都是几十字节的小文件，而且用户点完就等着看变化。
     * 重建窗口照 [restart] 的做法丢到短命线程上：reset 之后几何缓存、颜色缓存、
     * 字体缓存全都要按新值重算，直接 restart 一次最省心。
     *
     * @return true 表示全部写成功
     */
    fun resetSettings(): Boolean {
        val current = settings ?: return false
        val ok = current.resetToDefaults()
        restart()
        return ok
    }

    /** 还原后要报给用户看的几个默认值。 */
    fun defaultsSummary(): String = settings?.defaultsSummary() ?: ""

    fun stop() {
        renderer.stop()
        val current = settings
        if (current != null && listeners.isNotEmpty()) {
            current.stopObserving(listeners)
        }
        listeners = emptyList()
        stopSnapWorker()
        LyricsStore.clear()
        CoverArt.clear()
    }

    /** 歌词或播放状态刚变过，让渲染线程立刻画一帧（换行动画的起始延迟全靠它）。 */
    fun wake() {
        renderer.wake()
    }

    fun describe(): String {
        val current = settings ?: return "插件未启用"
        val base = "${renderer.status()}；设置：${current.describe()}"
        val err = renderer.error()
        return if (err == null) base else "$base；错误：$err"
    }

    // ── 设置缓存 ────────────────────────────────────────────────────────

    /**
     * 渲染线程每帧都会取一次设置。直连配置系统 30 次/秒没必要，
     * 这里做 250ms 的缓存；配置监听器会主动把缓存打失效，所以响应依然是即时的。
     *
     * 另外每 250ms 顺手比对一次六个配置文件的修改时间：宿主偶尔会漏发变更通知
     * （见 [PluginSettings.reloadIfFilesChanged]），漏一次就会"改了设置要重启才生效"。
     */
    private fun currentSettings(): RenderSettings {
        val current = settings ?: return cachedSettings
        val now = System.currentTimeMillis()
        val ttl = if (idlePolling) IDLE_TTL_MS else CACHE_TTL_MS
        if (now - cacheStamp <= ttl) {
            return cachedSettings
        }

        // 只有**一条**线程真正去重读配置，其余线程等它发布结果。
        //
        // 以前每条窗格线程都会各自 `reloadIfFilesChanged()` + `snapshot()`：
        // 那是 7 次 stat + 一次读 typography.json（bold 兜底），
        // 4 条线程 × 每次拖动一格 = 每秒上百次文件系统调用，还会并发改
        // `lastStamps` 这个 IdentityHashMap。
        synchronized(refreshLock) {
            val afterWait = System.currentTimeMillis()
            if (afterWait - cacheStamp <= (if (idlePolling) IDLE_TTL_MS else CACHE_TTL_MS)) {
                return cachedSettings
            }
            if (current.reloadIfFilesChanged()) {
                // 宿主的通知可能丢（漏一次就是「改了设置要重启才生效」）。
                // 这里只**安排**一次延后吸附，绝不在渲染线程上写盘。
                lastChangeNanos = System.nanoTime()
                ensureSnapWorker()
            }
            cachedSettings = current.snapshot()
            I18n.language = cachedSettings.language
            cacheStamp = afterWait
            return cachedSettings
        }
    }

    // ── 配置变更：脏标记 + 延后吸附 ──────────────────────────────────────

    /**
     * 配置变更回调（宿主线程）。
     *
     * ⚠️ 这里绝不能直接调 [PluginSettings.snapNumericSettings]：
     * 它逐键 `set + save()`，是**磁盘写入**。宿主每拖一格滑块就回调一次，
     * 于是拖动时等于每一步都写一次文件——宿主 UI 和我们的渲染线程一起被拖住，
     * 表现就是「拖任何设置都卡」，与拖的是哪一项、拖多快都无关。
     *
     * 改成：只打脏标记 + 记时间；停手 [SNAP_DEBOUNCE_NANOS] 之后由后台线程补一次。
     */
    private fun onSettingsChanged() {
        cacheStamp = 0L
        lastChangeNanos = System.nanoTime()
        ensureSnapWorker()
    }

    private fun ensureSnapWorker() {
        // 用独立锁：宿主线程可能在持有自己的配置锁的情况下回调我们，
        // 这里绝不能再卷进 refreshLock（渲染线程那侧）。
        synchronized(workerLock) {
            if (snapWorker != null) {
                return
            }
            snapWorkerRunning = true
            val t = Thread({
                while (snapWorkerRunning) {
                    try {
                        Thread.sleep(
                            if (lastChangeNanos == 0L) SNAP_IDLE_POLL_MS else SNAP_POLL_MS
                        )
                    } catch (_: InterruptedException) {
                        break
                    }
                    val at = lastChangeNanos
                    if (at == 0L) continue
                    if (System.nanoTime() - at < SNAP_DEBOUNCE_NANOS) continue
                    lastChangeNanos = 0L
                    // 写盘失败不影响功能：读取侧本来就会取整
                    runCatching { settings?.snapNumericSettings() }
                }
            }, "spw-taskbar-lyrics-snap")
            t.isDaemon = true
            t.start()
            snapWorker = t
        }
    }

    private fun stopSnapWorker() {
        synchronized(workerLock) {
            snapWorkerRunning = false
            snapWorker?.interrupt()
            snapWorker = null
            lastChangeNanos = 0L
        }
    }

    private fun refreshSettings(source: PluginSettings) {
        cachedSettings = source.snapshot()
        I18n.language = cachedSettings.language
        cacheStamp = System.currentTimeMillis()
        // 数据目录跟着配置目录走：每首歌的偏移记录与封面磁盘缓存都放在这里
        runCatching {
            val dir = source.dataDir
            SongOffsets.attach(dir)
            SongLyricFiles.attach(dir)
            CoverCache.attach(dir)
        }
    }

    /** 当前生效的设置快照（动作按钮与诊断信息用）。 */
    fun effectiveSettings(): RenderSettings = cachedSettings

    /** 设置搜索窗用：拿到设置对象以读写单个键。 */
    fun settingsObject(): PluginSettings? = settings

    /**
     * 设置搜索窗直接改完配置文件后调用：重读一次并让渲染线程用上新快照。
     *
     * @return 没有 attach（插件未激活）时返回 false
     */
    fun reloadSettings(): Boolean {
        val source = settings ?: return false
        refreshSettings(source)
        wake()
        return true
    }

    /**
     * 窗口完全不可见时放宽配置轮询：宿主的变更通知会立刻把 [cacheStamp] 清零，
     * 所以放宽只影响"漏通知的兜底"，不影响设置即时生效。
     */
    @Volatile
    private var idlePolling = false

    fun setIdlePolling(idle: Boolean) {
        idlePolling = idle
    }

    /** 插件重新启用时复位：别把上一次停用前的"空闲"状态带进新会话。 */
    fun resetIdlePolling() {
        idlePolling = false
    }

    private const val CACHE_TTL_MS = 250L

    /** 吸附线程的轮询间隔。 */
    private const val SNAP_POLL_MS = 60L

    /** snap 线程空闲时（没有待写盘变更）的休眠间隔，避免 60ms 空转。 */
    private const val SNAP_IDLE_POLL_MS = 1000L

    private const val IDLE_TTL_MS = 2000L

    /** 停手多久之后才把浮点设置吸附成整数并写盘。 */
    private const val SNAP_DEBOUNCE_NANOS = 250_000_000L
}
