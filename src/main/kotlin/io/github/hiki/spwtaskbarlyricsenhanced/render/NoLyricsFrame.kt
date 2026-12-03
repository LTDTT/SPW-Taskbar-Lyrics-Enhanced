package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricSong
import java.awt.image.BufferedImage

/**
 * 纯音乐 / 无歌词曲目的提示帧：封面 + 「无歌词」+ 歌曲信息。
 *
 * 播放确认无歌词的曲目时，任务栏不该一声不吭——显示一张封面加简短提示，
 * 和原版 TaskbarLyrics 的「SEARCHING」场景同一位置（提示帧之后滚进真歌词
 * 时，行切换过渡照常工作）。
 *
 * 逐字单元为空：提示文本没有逐字高亮；[LyricsFrame.lineStartMs] /
 * [LyricsFrame.lineEndMs] 保持 0/1 的退化时间轴，绘制端的进度兜底只会
 * 立刻走完，不会有多余动画。
 */
internal object NoLyricsFrame {

    /** 主行提示文案。 */
    val HINT: String get() = I18n.t(Str.NO_LYRICS_HINT)

    fun compose(song: LyricSong, s: RenderSettings, cover: BufferedImage?): LyricsFrame {
        val detail = listOf(song.title, song.artist)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        return LyricsFrame(
            mainText = HINT,
            // 第二行给「这首歌是什么」的上下文；用户关了第二行就不显示
            secondText = detail.takeIf {
                it.isNotBlank() && s.secondLine != SecondLineMode.NONE
            },
            cover = cover,
            cells = emptyList(),
            positionMs = 0L,
            lineStartMs = 0L,
            lineEndMs = 1L,
            secondKind = SecondLineKind.NEXT,
            coverKey = song.key
        )
    }
}