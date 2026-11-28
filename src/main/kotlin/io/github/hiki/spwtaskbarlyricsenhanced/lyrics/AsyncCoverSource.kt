package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.image.BufferedImage
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * 封面原图的异步解码缓存。
 *
 * 读盘 + 图片解码是几十毫秒级的 IO/计算量，放在渲染线程上会让换歌那一帧
 * 整个顿住。这里丢给后台单线程：渲染线程 `get()` 拿不到就先返回 null
 * （这一帧没有封面），解好后回调 [onReady] 唤醒渲染线程补上。
 *
 * - 结果（包括「这首歌确实没有封面」的 null）都缓存；
 * - 失败结果只缓存 [RETRY_NANOS]，到点自动重试——避免一次文件被占用
 *   就让这首歌永远没有封面；
 * - [clear] 后用 generation 让在途任务作废，防止旧插件实例的结果
 *   污染重新启用后的新状态。
 */
internal class AsyncCoverSource(
    private val decode: (String) -> BufferedImage?,
    private val clock: () -> Long = System::nanoTime
) {

    private class Entry(val image: BufferedImage?, val retryAt: Long)

    private val lock = Any()

    /** 解码结果 LRU：当前歌 + 上一首足够，多了白占堆。 */
    private val entries = object : LinkedHashMap<String, Entry>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > MAX_ENTRIES
    }

    private val pending = HashSet<String>()
    private var generation = 0L
    private var enabled = true
    private var onReady: () -> Unit = {}
    private var executor = newExecutor()

    private fun newExecutor() = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "spw-taskbar-lyrics-cover-io").apply { isDaemon = true }
    }

    /** 启用并挂上「解码完成」回调；插件反复启停时把线程池也拉起来。 */
    fun start(onReady: () -> Unit) = synchronized(lock) {
        this.onReady = onReady
        enabled = true
        if (executor.isShutdown) {
            executor = newExecutor()
        }
    }

    /**
     * 取已解码的原图；没就绪返回 null 并把解码排到后台。
     * 渲染线程每帧都可能调这里，必须非阻塞。
     */
    fun get(path: String): BufferedImage? = synchronized(lock) {
        if (!enabled) return null
        entries[path]?.let { entry ->
            // 失败结果只在重试窗口内有效
            if (entry.image != null || clock() < entry.retryAt) return entry.image
        }
        // 快速切歌时限制积压任务，别把 IO 线程喂爆
        if (path in pending || pending.size >= MAX_PENDING) return null
        pending.add(path)
        val gen = generation
        try {
            executor.execute {
                val image = runCatching { decode(path) }.getOrNull()
                val notify = synchronized(lock) {
                    if (gen == generation && enabled) {
                        pending.remove(path)
                        entries[path] = Entry(image, clock() + RETRY_NANOS)
                        onReady
                    } else {
                        {}
                    }
                }
                // 回调放锁外：唤醒渲染线程不该占着缓存锁
                notify()
            }
        } catch (_: RejectedExecutionException) {
            pending.remove(path)
        }
        null
    }

    /** 这首歌的封面是否正在后台解码（排队中或解码中）。 */
    fun isDecoding(path: String): Boolean = synchronized(lock) { enabled && path in pending }

    /** 停用并作废在途任务。 */
    fun clear() = synchronized(lock) {
        enabled = false
        generation++
        entries.clear()
        pending.clear()
        onReady = {}
        executor.shutdownNow()
    }

    private companion object {
        const val MAX_ENTRIES = 3
        const val MAX_PENDING = 8

        /** 失败结果的重试窗口。 */
        const val RETRY_NANOS = 5_000_000_000L
    }
}