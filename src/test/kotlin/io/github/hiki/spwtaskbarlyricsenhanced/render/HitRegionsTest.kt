package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 任务栏点击的命中判定：封面 / 频谱 / 歌词三块互不重叠，
 * 区域外一律不响应（保持任务栏可点）。
 */
class HitRegionsTest {

    private val cover = HitRect(0, 10, 40, 50)
    private val viz = HitRect(50, 10, 90, 50)
    private val text = HitRect(100, 10, 300, 50)
    private val regions = HitRegions(cover, viz, text)

    @Test
    fun `cover contains its own pixel`() {
        assertEquals(HitRegion.COVER, regions.regionAt(0, 10))
        assertEquals(HitRegion.COVER, regions.regionAt(39, 49))
    }

    @Test
    fun `right and bottom edges are exclusive`() {
        // 区域外一像素：40 是封面右边界（不含），落到歌词区域外 → null
        assertNull(regions.regionAt(40, 10))
    }

    @Test
    fun `viz and text regions`() {
        assertEquals(HitRegion.VIZ, regions.regionAt(50, 10))
        assertEquals(HitRegion.TEXT, regions.regionAt(100, 10))
        assertEquals(HitRegion.TEXT, regions.regionAt(299, 49))
    }

    @Test
    fun `missing regions fall through to text`() {
        val noCoverNoViz = HitRegions(null, null, text)
        assertEquals(HitRegion.TEXT, noCoverNoViz.regionAt(150, 20))
        // 没有画的区域不响应（保持任务栏可点）
        assertNull(noCoverNoViz.regionAt(5, 20))
        assertNull(noCoverNoViz.regionAt(500, 20))
    }

    @Test
    fun `click maps each region to its configured action`() {
        assertEquals(
            ClickAction.PLAY_PAUSE,
            clickActionAt(regions, 10, 20, ClickAction.PLAY_PAUSE, ClickAction.NEXT, ClickAction.PREVIOUS)
        )
        assertEquals(
            ClickAction.PREVIOUS,
            clickActionAt(regions, 60, 20, ClickAction.PLAY_PAUSE, ClickAction.NEXT, ClickAction.PREVIOUS)
        )
        assertEquals(
            ClickAction.NEXT,
            clickActionAt(regions, 150, 20, ClickAction.PLAY_PAUSE, ClickAction.NEXT, ClickAction.PREVIOUS)
        )
    }

    @Test
    fun `click outside any region does nothing`() {
        assertEquals(
            ClickAction.NONE,
            clickActionAt(regions, 500, 500, ClickAction.PLAY_PAUSE, ClickAction.NEXT, ClickAction.PREVIOUS)
        )
        assertEquals(
            ClickAction.NONE,
            clickActionAt(null, 10, 10, ClickAction.PLAY_PAUSE, ClickAction.NEXT, ClickAction.PREVIOUS)
        )
    }

    @Test
    fun `all none stays none`() {
        assertEquals(
            ClickAction.NONE,
            clickActionAt(regions, 10, 20, ClickAction.NONE, ClickAction.NONE, ClickAction.NONE)
        )
    }
}
