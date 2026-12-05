package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * 歌词来源的优先级。
 *
 * 默认是「先内嵌标签，再同名 `.lrc`」。但实际曲库里两种落空的情况都不少见：
 * - 内嵌标签里是一份时间轴错乱/只有一段的歌词，而同目录的 `.lrc` 才是对的；
 * - 反过来，`.lrc` 是别人随手丢的旧版，内嵌的才准。
 *
 * 所以给一个显式选择，而不是让用户去删文件。
 */
enum class LyricSourcePreference {

    /** 先内嵌标签，没有再找同名 `.lrc`（默认）。 */
    AUTO,

    /** 先找同名 `.lrc`，没有再读内嵌标签。 */
    SIDECAR_FIRST,

    /** 只读内嵌标签，忽略同名 `.lrc`。 */
    EMBEDDED_ONLY;

    /** 按这个优先级依次尝试的来源。 */
    fun order(): List<LyricsOrigin> = when (this) {
        AUTO -> listOf(LyricsOrigin.EMBEDDED, LyricsOrigin.SIDECAR)
        SIDECAR_FIRST -> listOf(LyricsOrigin.SIDECAR, LyricsOrigin.EMBEDDED)
        EMBEDDED_ONLY -> listOf(LyricsOrigin.EMBEDDED)
    }
}
