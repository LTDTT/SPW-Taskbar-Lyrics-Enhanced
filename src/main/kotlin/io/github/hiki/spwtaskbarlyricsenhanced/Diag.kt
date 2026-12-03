package io.github.hiki.spwtaskbarlyricsenhanced

import java.util.ArrayDeque

/**
 * 轻量诊断留档：**只在内存里**记最近若干条事件与计数，不落盘、不上网。
 *
 * 存在的理由很具体：切歌/加载这类问题的现场只发生一次，用户描述"卡了一下"
 * 时我们能拿到的信息为零——上一代版本（v1.1.x）靠写事件日志排查，又因为
 * "不在用户电脑上留日志"的隐私要求被删掉了。这里改成**用户主动点按钮**才
 * 拼成文本放进剪贴板：不落盘、不上传，用户自己决定要不要贴出来。
 */
object Diag {

    private const val CAPACITY = 96

    private class Entry(val atMs: Long, val tag: String, val detail: String)

    private val startMs = System.currentTimeMillis()
    private val events = ArrayDeque<Entry>(CAPACITY)
    private val counters = HashMap<String, Int>()

    /** 记一条事件（毫秒级时间戳，相对插件启动）。 */
    fun mark(tag: String, detail: String = "") {
        val now = System.currentTimeMillis()
        synchronized(events) {
            if (events.size >= CAPACITY) {
                events.pollFirst()
            }
            events.addLast(Entry(now - startMs, tag, detail))
        }
    }

    /** 计数（给高频事件用，比如位置回调每秒一次）。 */
    fun count(tag: String) {
        synchronized(events) {
            counters[tag] = (counters[tag] ?: 0) + 1
        }
    }

    fun clear() {
        synchronized(events) {
            events.clear()
            counters.clear()
        }
    }

    /** 拼成可复制的纯文本。顺序：计数 → 事件（旧到新）。 */
    fun dump(): String = buildString {
        appendLine("uptime=" + (System.currentTimeMillis() - startMs) + "ms")
        synchronized(events) {
            if (counters.isNotEmpty()) {
                appendLine("-- counters --")
                counters.toSortedMap().forEach { (k, v) -> appendLine("$k=$v") }
            }
            appendLine("-- events (last " + events.size + ") --")
            for (e in events) {
                appendLine("%6dms  %-12s %s".format(e.atMs, e.tag, e.detail))
            }
        }
    }
}
