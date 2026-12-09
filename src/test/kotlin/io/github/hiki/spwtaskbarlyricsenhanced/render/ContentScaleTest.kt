package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 背景高度百分比同时缩放歌词内容（字号 + 行距），否则低值下两行会叠成一行。
 */
class ContentScaleTest {

    @Test
    fun `enough pitch keeps the font unchanged`() {
        // 100%：行距 19 / 字号 19 → 不缩
        assertEquals(1.0, LyricsLayout.contentScaleForPitch(19.0, 19.0), 1e-6)
        // 89%：行距 16.91 / 期望 17.1 → 只缩 1.1%，视觉上几乎不变
        assertEquals(0.9889, LyricsLayout.contentScaleForPitch(16.91, 19.0), 1e-3)
    }

    @Test
    fun `tight pitch shrinks the font to fit`() {
        // 75%：行距 14.25 / 期望 17.1 → 缩到 0.833，两行不再重叠
        assertEquals(0.833, LyricsLayout.contentScaleForPitch(14.25, 19.0), 1e-3)
        // 极端值夹紧
        assertEquals(0.4, LyricsLayout.contentScaleForPitch(1.0, 19.0), 1e-6)
    }
}
