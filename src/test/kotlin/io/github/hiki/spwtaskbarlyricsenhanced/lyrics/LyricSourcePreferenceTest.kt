package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 歌词来源优先级。
 *
 * 逻辑本身很浅，但顺序错了就是「明明有 .lrc 却一直在读内嵌」这种难查的问题，
 * 所以把三种取值的顺序都钉住。
 */
class LyricSourcePreferenceTest {

    @Test
    fun `auto prefers embedded then sidecar`() {
        assertEquals(
            listOf(LyricsOrigin.EMBEDDED, LyricsOrigin.SIDECAR),
            LyricSourcePreference.AUTO.order()
        )
    }

    @Test
    fun `sidecar first swaps the order`() {
        assertEquals(
            listOf(LyricsOrigin.SIDECAR, LyricsOrigin.EMBEDDED),
            LyricSourcePreference.SIDECAR_FIRST.order()
        )
    }

    @Test
    fun `embedded only ignores sidecar`() {
        assertEquals(
            listOf(LyricsOrigin.EMBEDDED),
            LyricSourcePreference.EMBEDDED_ONLY.order()
        )
    }

    @Test
    fun `every preference keeps at least one source`() {
        for (pref in LyricSourcePreference.entries) {
            assertEquals(true, pref.order().isNotEmpty(), "$pref 至少要有一种来源")
        }
    }
}
