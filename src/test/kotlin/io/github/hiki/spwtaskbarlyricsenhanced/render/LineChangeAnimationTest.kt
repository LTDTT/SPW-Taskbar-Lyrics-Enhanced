package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 换句动画档位（标准 / 快速 / 关闭）与 LineTransition 时长倍率。 */
class LineChangeAnimationTest {

    private fun frame() = LyricsFrame("a", null, null, emptyList(), 0L, 0L, 1000L)

    @Test
    fun `parse config values and scales`() {
        assertEquals(LineChangeAnimation.NORMAL, LineChangeAnimation.of("normal"))
        assertEquals(LineChangeAnimation.QUICK, LineChangeAnimation.of("quick"))
        assertEquals(LineChangeAnimation.OFF, LineChangeAnimation.of("off"))
        assertEquals(LineChangeAnimation.NORMAL, LineChangeAnimation.of(null), "未知值回退标准")
        assertEquals(1.0, LineChangeAnimation.NORMAL.durationScale)
        assertEquals(0.5, LineChangeAnimation.QUICK.durationScale)
        assertEquals(0.0, LineChangeAnimation.OFF.durationScale)
        assertEquals("quick", LineChangeAnimation.configValue(LineChangeAnimation.QUICK))
    }

    @Test
    fun `quick halves the line transition duration`() {
        val normal = LineTransition(TransitionMode.SINGLE, frame(), 0L)
        val quick = LineTransition(TransitionMode.SINGLE, frame(), 0L, 0.5)
        // 560ms 的一半是 280ms
        assertFalse(normal.finished(280_000_000L))
        assertFalse(quick.finished(279_000_000L))
        assertTrue(quick.finished(280_000_000L))
        assertEquals(0.5, quick.state(140_000_000L).raw, 1e-6, "快速模式中点应为 50%")
        assertEquals(560L, TransitionMode.SINGLE.durationMs)
    }

    @Test
    fun `translation pair follows the same scale`() {
        val quick = LineTransition(TransitionMode.TRANSLATION_PAIR, frame(), 0L, 0.5)
        assertFalse(quick.finished(379_000_000L))
        assertTrue(quick.finished(380_000_000L), "760ms 的一半是 380ms")
    }
}
