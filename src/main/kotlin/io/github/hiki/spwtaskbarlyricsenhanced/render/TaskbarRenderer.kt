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
import java.awt.image.BufferedImage
import kotlin.math.roundToInt


/**
 * 任务栏歌词渲染器：**全部在插件进程内完成，不依赖任何外部程序**。
 *
 * 结构：
 * ```
 * 渲染线程（唯一线程，所有 Win32 调用都在它上面）
 *   ├─ WindowHost：找任务栏 → 求空闲横条 → 建/拆分层窗口、Move/Resize、推帧
 *   └─ FrameLoop（本类）：循环：取一帧歌词 → Java2D 绘制 → 交给 host 推上去
 * ```
 *
 * 窗口、画布、任务栏与几何全部由 [WindowHost] 持有（见 docs/refactor/windowhost.md）；
 * 本类只负责**帧内容与时间线**：换句过渡、推屏状态机、显隐淡出、帧节拍。
 *
 * Win32 要求窗口的消息循环必须在创建它的线程上跑，所以这里用一个专用线程，
 * 也顺带把绘制与宿主线程隔开，避免拖慢播放器。
 *
 * 几何相关的设置一旦变化（锚点、宽度、缩放、偏移、任务栏换了）就 Move/Resize；
 * 只有父子关系（嵌入 ↔ 浮动条）变化才真正重建窗口。只改颜色字号这类不影响
 * 窗口大小的设置，下一帧就会自然生效。
 */

/**
 * 渲染器门面：为**每条任务栏**各起一个 [FrameLoop] 窗格。
 *
 * 副屏支持的做法是「窗格认领制」：0 号窗格管主任务栏，1..[MAX_PANES]-1 号
 * 按枚举顺序认领副屏任务栏。没接副屏的窗格安静等待，热插拔后自动各就各位；
 * Explorer 重启后各自重建各自的窗口。所有窗格共享歌词内容与设置；逐字高亮、
 * 换行动画的时间线各自独立但输入相同，观感一致。
 */
class TaskbarRenderer(private val settingsProvider: () -> RenderSettings) {

    private val panes: List<FrameLoop> =
        (0 until MAX_PANES).map { FrameLoop(settingsProvider, it) }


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

        /** 所有窗格加起来的收摊时间上限；单窗格见 FrameLoop 的 STOP_TIMEOUT_MS。 */
        const val STOP_TIMEOUT_ALL = 3000L
    }
}

/**
 * `timeBeginPeriod(1)` 是**整机**资源，所有窗格共用一份引用计数：
 * 任何一个窗格的画面在动就保持 1ms 粒度，全部放手才归还。
 */
internal object HiResTimer {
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