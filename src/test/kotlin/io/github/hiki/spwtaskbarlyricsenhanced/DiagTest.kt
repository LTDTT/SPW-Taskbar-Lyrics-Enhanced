package io.github.hiki.spwtaskbarlyricsenhanced

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 诊断留档的边界：只记最近若干条、dump 里能看到事件与计数、clear 之后清空。
 *
 * 它是「复制诊断信息」按钮的数据源；本身不落盘、不上网，这一点由实现保证
 * （只在内存里的环形缓冲），测试只看行为。
 */
class DiagTest {

    @BeforeTest
    fun setUp() {
        Diag.clear()
    }

    @Test
    fun `dump contains marks counters and uptime`() {
        Diag.mark("song.change", "key=abc path=ok")
        Diag.mark("hold.start", "state=PENDING")
        Diag.count("host.line")
        Diag.count("host.line")

        val text = Diag.dump()
        assertTrue(text.contains("uptime="), "应带启动时长")
        assertTrue(text.contains("song.change"), "应带事件标签")
        assertTrue(text.contains("key=abc path=ok"), "应带事件细节")
        assertTrue(text.contains("host.line=2"), "计数应累计")
    }

    @Test
    fun `event buffer is bounded`() {
        repeat(500) { Diag.mark("e$it") }
        val events = Diag.dump().lines().count { it.contains("ms  e") }
        assertTrue(events in 1..96, "环形缓冲上限 96，实际 $events")
    }

    @Test
    fun `clear empties everything`() {
        Diag.mark("x")
        Diag.count("y")
        Diag.clear()
        val text = Diag.dump()
        assertTrue(!text.contains(" x") && !text.contains("y="), "clear 之后不该有旧内容：$text")
    }
}
