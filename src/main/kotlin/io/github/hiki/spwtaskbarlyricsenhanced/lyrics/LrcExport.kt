package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * 把当前歌词导出成 LRC 文本（用于「复制歌词」）。
 *
 * 只做**单向**导出：生成的时间戳与原文一致，译文紧跟在原文行后面、用同一个时间戳，
 * 这样粘贴到别处仍然能被本插件或别的播放器当成双语配对。
 *
 * 注意不写 ID 标签（`[ar:]` 等）以外的东西；文本里的方括号不转义，
 * 因为 LRC 本身没有转义约定，强行替换反而会破坏内容。
 */
internal object LrcExport {

    fun format(lines: List<LyricLine>, title: String? = null, artist: String? = null): String {
        if (lines.isEmpty()) return ""
        return buildString {
            if (!title.isNullOrBlank()) append("[ti:").append(oneLine(title)).append("]\n")
            if (!artist.isNullOrBlank()) append("[ar:").append(oneLine(artist)).append("]\n")
            if (this.isNotEmpty()) append('\n')
            for (line in lines) {
                val tag = "[${timestamp(line.startMs)}]"
                append(tag).append(oneLine(line.text)).append('\n')
                line.translation?.takeIf { it.isNotBlank() }?.let {
                    // 同时间戳的两行 = 双语配对，解析端靠这个规则合并
                    append(tag).append(oneLine(it)).append('\n')
                }
            }
        }
    }

    /** `mm:ss.mmm`；超过 99 分钟时进位到 `hh:mm:ss.mmm`，避免时间戳被压成两位分钟。 */
    internal fun timestamp(ms: Long): String {
        val safe = if (ms < 0) 0 else ms
        val totalSeconds = safe / 1000
        val millis = safe % 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, millis)
        } else {
            "%02d:%02d.%03d".format(minutes, seconds, millis)
        }
    }

    /** 行内不能有换行，否则导出的 LRC 结构会断掉。 */
    private fun oneLine(text: String): String =
        text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
}
