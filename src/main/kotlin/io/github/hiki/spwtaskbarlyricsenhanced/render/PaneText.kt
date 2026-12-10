package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore

/** 渲染器里的纯文本/状态描述（WindowHost 拆分的前置）。 */
internal object PaneText {

    fun paneLabel(slotIndex: Int): String =
        if (slotIndex == 0) I18n.t(Str.PANE_PRIMARY) else I18n.t(Str.PANE_SECONDARY, slotIndex)

    fun describeState(
        embed: Boolean,
        slotStart: Int,
        slotWidth: Int,
        paneWidth: Int,
        paneHeight: Int,
        dpi: Int
    ): String {
        val mode = if (embed) I18n.t(Str.MODE_EMBED) else I18n.t(Str.MODE_FLOATING)
        val origin = LyricsStore.lyricsOrigin.name.lowercase()
        return I18n.t(
            Str.STATE_FMT, mode, slotStart, slotWidth, paneWidth, paneHeight, dpi, origin
        )
    }
}
