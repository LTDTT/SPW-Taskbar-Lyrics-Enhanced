package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.io.IOException
import java.nio.charset.Charset

/**
 * 从音频文件里直接读内嵌歌词。
 *
 * 之所以要走这条路：SPW 1.18.x 只通过 `onLyricsLineUpdated` 吐「当前行」，
 * 插件拿不到完整时间轴。而绝大多数本地音乐把歌词内嵌在文件标签里，
 * 直接解析一次即可得到完整时间轴，也彻底避开了「边播边攒」的缺口。
 *
 * 实测本机音乐库（298 首：294 FLAC + 4 MP3）内嵌歌词覆盖率 100%，
 * 且没有任何同目录 .lrc，因此不存在与播放器显示不一致的歧义。
 *
 * 注意宿主 JVM 缺 `jdk.charsets` 模块，GBK/Big5 等扩展字符集不可用；
 * GBK 由 [TextDecode] / [Gbk] 自带映射表解决（同目录 .lrc 与 ID3 编码 0 都走它）。
 * 对未知编码做安全降级而不是抛异常。
 *
 * 说明：本对象是插件内部使用的工具，不对外构成 API。之所以不是 `internal`，
 * 是为了让 `tools/probe` 下的探针能直接调用它做全库机械校验——
 * 歌词解析的正确性（尤其是双语配对）只靠肉眼看渲染结果是查不出来的。
 */
object EmbeddedLyrics {


    /** 原文候选键（按优先级）。Vorbis Comment 的键不区分大小写，解析时已统一大写。 */
    private val LYRIC_KEYS = listOf(
        "SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS", "LYRIC", "UNSYNCED LYRICS"
    )

    /** 显式译文键（优先级高于「原文候选里的第二份」）。 */
    private val TRANSLATION_KEYS = listOf(
        "LYRICS_TRANSLATION", "LYRIC_TRANSLATION", "TRANSLATION",
        "LYRICS_TRANSLATED", "TRANSLATEDLYRICS"
    )

    /** 读取内嵌歌词原文；没有则返回 null。 */
    fun read(audioFile: File): String? = (
        try {
            when (audioFile.extension.lowercase()) {
                "flac" -> fromFlac(audioFile)
                "mp3" -> fromId3(audioFile)
                "m4a", "mp4", "aac" -> fromMp4(audioFile)
                "dsf" -> fromDsf(audioFile)
                "wav" -> fromWav(audioFile)
                // Ogg Vorbis / Opus：注释头里的 Vorbis Comment
                "ogg", "oga", "opus" -> OggTags.lyrics(audioFile)
                // Monkey's Audio / WavPack：APEv2
                "ape", "wv" -> ApeTags.lyrics(audioFile)
                // AIFF / AIFF-C：顶层 ID3 块
                "aiff", "aif", "aifc" -> Id3Region.inAiff(audioFile)?.let { id3FromTag(it) }
                else -> null
            }
        } catch (_: Throwable) {
            // 文件损坏、标签异常等都不应该影响播放，静默降级
            null
        }
        )?.takeIf { it.isNotBlank() }

    /** 同目录同名 .lrc（实测本机为 0 个，作为兜底保留） */
    fun readSidecar(audioFile: File): String? {
        val base = audioFile.nameWithoutExtension
        for (ext in listOf("lrc", "LRC")) {
            val candidate = File(audioFile.parentFile, "$base.$ext")
            if (candidate.isFile) {
                return try {
                    // UTF-8 严格优先，失败退回自带表的 GBK——中文 .lrc 大量是 GBK 写的
                    TextDecode.bestEffort(candidate.readBytes()).takeIf { it.isNotBlank() }
                } catch (_: Throwable) {
                    null
                }
            }
        }
        return null
    }

    // ── FLAC ────────────────────────────────────────────────────────────────
    // 结构：fLaC + 连续 metadata block。每块头 4 字节：最后一块标志(1bit)
    // + 类型(7bit) + 长度(3字节 BE)。类型 4 = VORBIS_COMMENT。

    private fun fromFlac(file: File): String? {
        file.inputStream().buffered().use { input ->
            val magic = ByteArray(4)
            if (input.read(magic) != 4 || magic.decodeToString() != "fLaC") {
                return null
            }
            repeat(MAX_FLAC_BLOCKS) {
                val header = ByteArray(4)
                if (input.read(header) != 4) return null
                val isLast = (header[0].toInt() and 0x80) != 0
                val blockType = header[0].toInt() and 0x7F
                val length = ((header[1].toInt() and 0xFF) shl 16) or
                    ((header[2].toInt() and 0xFF) shl 8) or
                    (header[3].toInt() and 0xFF)

                if (blockType == BLOCK_VORBIS_COMMENT) {
                    val data = ByteArray(length)
                    if (readFully(input, data) != length) return null
                    return pickLyric(parseVorbisComment(data))
                }

                if (skipFully(input, length.toLong()) != length.toLong()) return null
                if (isLast) return null
            }
        }
        return null
    }

    internal fun parseVorbisComment(data: ByteArray): Map<String, List<String>> {
        // 保留**全部**取值：同一个键可能写了两遍（LYRICS=原文 + LYRICS=译文），
        // 以前用 Map<String,String> 只留最后一份，另一份就丢了。
        val tags = LinkedHashMap<String, MutableList<String>>()
        try {
            var off = 0
            val vendorLength = readLe32(data, off); off += 4
            off += vendorLength
            val count = readLe32(data, off); off += 4
            repeat(count) {
                if (off + 4 > data.size) return@repeat
                val itemLength = readLe32(data, off); off += 4
                if (off + itemLength > data.size) return@repeat
                val item = data.decodeToString(off, off + itemLength)
                off += itemLength
                val eq = item.indexOf('=')
                if (eq > 0) {
                    // Vorbis Comment 规范要求键为 ASCII、值为 UTF-8
                    val key = item.substring(0, eq).uppercase()
                    tags.getOrPut(key) { ArrayList(2) }.add(item.substring(eq + 1))
                }
            }
        } catch (_: Throwable) {
            // 解析异常时返回已读到的部分
        }
        return tags
    }

    // ── MP3 / ID3v2 ─────────────────────────────────────────────────────────

    private fun fromId3(file: File): String? {
        file.inputStream().buffered().use { input ->
            val header = ByteArray(10)
            if (input.read(header) != 10) return null
            if (header.decodeToString(0, 3) != "ID3") return null

            val major = header[3].toInt() and 0xFF
            val flags = header[5].toInt() and 0xFF
            val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                ((header[7].toInt() and 0x7F) shl 14) or
                ((header[8].toInt() and 0x7F) shl 7) or
                (header[9].toInt() and 0x7F)

            val body = ByteArray(minOf(tagSize, MAX_ID3_BYTES))
            val read = readFully(input, body)
            if (read <= 0) return null
            return id3Lyrics(body, read, major, flags)
        }
    }

    /** DSF：完整 ID3v2 标签在文件尾部元数据区（定位见 [Id3Region]）。 */
    private fun fromDsf(file: File): String? =
        Id3Region.inDsf(file)?.let { id3FromTag(it) }

    /** WAV：标签（如果有）在 RIFF 的 `id3 ` 块里。 */
    private fun fromWav(file: File): String? =
        Id3Region.inWav(file)?.let { id3FromTag(it) }

    /** 从完整 ID3v2 标签字节（含 10 字节头）解析歌词——DSF / WAV 复用。 */
    private fun id3FromTag(tag: ByteArray): String? {
        if (tag.size < 10 || tag.decodeToString(0, 3) != "ID3") return null
        val major = tag[3].toInt() and 0xFF
        val flags = tag[5].toInt() and 0xFF
        val tagSize = ((tag[6].toInt() and 0x7F) shl 21) or
            ((tag[7].toInt() and 0x7F) shl 14) or
            ((tag[8].toInt() and 0x7F) shl 7) or
            (tag[9].toInt() and 0x7F)
        val read = minOf(tagSize, tag.size - 10, MAX_ID3_BYTES)
        if (read <= 0) return null
        val body = tag.copyOfRange(10, 10 + read)
        return id3Lyrics(body, read, major, flags)
    }

    /** ID3v2 帧遍历：USLT（同步歌词）优先，TXXX(lyric) 兜底。 */
    private fun id3Lyrics(body: ByteArray, read: Int, major: Int, flags: Int): String? {
        var off = 0
        // v2.3/v2.4 的扩展头需要跳过
        if ((flags and 0x40) != 0 && off + 4 <= read) {
            // v2.3 的扩展头长度不含自身前 4 字节（v2.4 含且是 syncsafe）
            off += if (major >= 4) syncSafe(body, off) else readBe32(body, off) + 4
        }

        var uslt: String? = null
        var txxxLyrics: String? = null
        // 多条 USLT：不同语言的原文/译文各占一帧，别只留第一条
        val usltTexts = ArrayList<String>(2)

        while (off + FRAME_HEADER_SIZE <= read) {
            val idBytes = body.decodeToString(off, off + 4)
            if (idBytes[0] == '\u0000' || !idBytes.all { it.isLetterOrDigit() }) break

            val frameSize = if (major >= 4) {
                syncSafe(body, off + 4)
            } else {
                readBe32(body, off + 4)
            }
            if (frameSize <= 0 || off + FRAME_HEADER_SIZE + frameSize > read) break

            val frame = off + FRAME_HEADER_SIZE
            when (idBytes) {
                // SYLT 是带二进制时间戳的同步歌词：按文本解码会把时间戳字节
                // 当歌词挤进来，还会抢先占位挤掉真正的 USLT——直接跳过。
                "USLT" -> {
                    // 编码(1) + 语言(3) + 描述(终止符) + 正文
                    val encoding = body[frame].toInt() and 0xFF
                    val afterLang = frame + 4
                    val textStart = skipTerminated(body, afterLang, encoding)
                    val text = decode(body, textStart, frame + frameSize, encoding)
                    if (text.isNotBlank()) usltTexts.add(text)
                    if (uslt == null) uslt = text
                }

                "TXXX" -> if (txxxLyrics == null) {
                    val encoding = body[frame].toInt() and 0xFF
                    val descStart = frame + 1
                    val descEnd = indexOfTerminator(body, descStart, encoding)
                    val desc = decode(body, descStart, descEnd, encoding)
                    if (desc.lowercase().contains("lyric")) {
                        txxxLyrics = decode(
                            body,
                            skipTerminated(body, descStart, encoding),
                            frame + frameSize,
                            encoding
                        )
                    }
                }
            }

            off += FRAME_HEADER_SIZE + frameSize
        }

        // 多条 USLT 且时间戳对齐 = 原文 + 译文，合并成双语；否则只留第一条
        val distinct = usltTexts.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (distinct.size >= 2) {
            for (candidate in distinct.drop(1)) {
                LyricsMerge.merge(distinct[0], candidate)?.let { return it }
            }
        }
        return (uslt ?: txxxLyrics)
    }

    // ── MP4 / M4A ───────────────────────────────────────────────────────────
    // 本机音乐库没有 m4a，这里用最简方式定位 ©lyr 原子，属尽力而为。

    private fun fromMp4(file: File): String? {
        val payload = readMp4Tag(file, "\u00A9lyr") ?: return null
        // UTF-8 严格优先、失败退自带 GBK 表（与 .lrc 同一取舍逻辑）：
        // 中文压制工具写的 ©lyr 常是 GBK，硬按 UTF-8 解就是满屏乱码
        return TextDecode.bestEffort(payload).trimEnd('\u0000').takeIf { it.isNotBlank() }
    }

    /**
     * 读 MP4 标签内容：先扫文件头（faststart 常态），moov 在尾部的大文件补扫尾部。
     * 内容边界由 [Mp4Tags] 按 `data` 原子声明的 size 精确切出，不带一个垃圾字节。
     */
    private fun readMp4Tag(file: File, marker: String): ByteArray? {
        val limit = minOf(file.length(), MAX_MP4_SCAN.toLong()).toInt()
        val head = ByteArray(limit)
        file.inputStream().use { if (readFully(it, head) <= 0) return null }
        Mp4Tags.payload(head, marker)?.let { return it }
        if (file.length() <= limit) return null
        // moov 在尾部（部分压制工具非 faststart）：补扫尾部 4MB
        val tailSize = minOf(file.length(), 4L * 1024 * 1024).toInt()
        val tail = ByteArray(tailSize)
        file.inputStream().use {
            it.skip(file.length() - tailSize)
            if (readFully(it, tail) <= 0) return null
        }
        return Mp4Tags.payload(tail, marker)
    }

    // ── 公共工具 ────────────────────────────────────────────────────────────

    /**
     * 从 Vorbis Comment 里挑歌词，能合并成双语就合并。
     *
     * 原文候选按 [LYRIC_KEYS] 优先级取第一份；译文候选 = 显式译文键 ∪ 其余的原文候选
     * （`LYRICS` + `UNSYNCEDLYRICS` 各放一种语言是最常见的写法）。
     * 合并要求两份时间戳逐行对齐，否则只保留原文（见 [LyricsMerge]）。
     */
    internal fun pickLyric(tags: Map<String, List<String>>): String? {
        val originals = LYRIC_KEYS
            .flatMap { tags[it].orEmpty() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (originals.isEmpty()) return null
        val primary = originals.first()
        val explicit = TRANSLATION_KEYS
            .flatMap { tags[it].orEmpty() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        for (candidate in (explicit + originals.drop(1)).distinct()) {
            LyricsMerge.merge(primary, candidate)?.let { return it }
        }
        return primary
    }

    /** 按 ID3 文本编码字节解码；遇到宿主不支持的字符集时降级而非抛异常。 */
    private fun decode(data: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (from >= to || from < 0 || to > data.size) return ""
        val raw = data.copyOfRange(from, to)
        // 去掉尾部填充的 0
        var end = raw.size
        while (end > 0 && raw[end - 1].toInt() == 0) end--
        if (end == 0) return ""

        if (encoding == 0) {
            // 名义上是 ISO-8859-1，但中文压制工具实际写 GBK，交给取舍逻辑
            return TextDecode.id3Latin1(raw.copyOfRange(0, end))
        }
        val charsetName = when (encoding) {
            1 -> "UTF-16"          // 带 BOM
            2 -> "UTF-16BE"
            3 -> "UTF-8"
            else -> "UTF-8"
        }

        return try {
            String(raw, 0, end, Charset.forName(charsetName))
        } catch (_: Throwable) {
            // 宿主缺 jdk.charsets 时会走到这里，退化为 ISO-8859-1 保证不崩
            String(raw, 0, end, Charsets.ISO_8859_1)
        }
    }

    /** 找到终止符之后的位置。UTF-16 用双字节 0，其余用单字节 0。 */
    private fun skipTerminated(data: ByteArray, from: Int, encoding: Int): Int {
        val end = indexOfTerminator(data, from, encoding)
        return if (encoding == 1 || encoding == 2) end + 2 else end + 1
    }

    private fun indexOfTerminator(data: ByteArray, from: Int, encoding: Int): Int {
        if (encoding == 1 || encoding == 2) {
            var i = from
            while (i + 1 < data.size) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i
                i += 2
            }
        } else {
            var i = from
            while (i < data.size) {
                if (data[i].toInt() == 0) return i
                i++
            }
        }
        return data.size
    }

    private fun readLe32(data: ByteArray, off: Int): Int =
        (data[off].toInt() and 0xFF) or
            ((data[off + 1].toInt() and 0xFF) shl 8) or
            ((data[off + 2].toInt() and 0xFF) shl 16) or
            ((data[off + 3].toInt() and 0xFF) shl 24)

    private fun readBe32(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 24) or
            ((data[off + 1].toInt() and 0xFF) shl 16) or
            ((data[off + 2].toInt() and 0xFF) shl 8) or
            (data[off + 3].toInt() and 0xFF)

    private fun syncSafe(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0x7F) shl 21) or
            ((data[off + 1].toInt() and 0x7F) shl 14) or
            ((data[off + 2].toInt() and 0x7F) shl 7) or
            (data[off + 3].toInt() and 0x7F)

    private fun readFully(input: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun skipFully(input: java.io.InputStream, count: Long): Long {
        var remaining = count
        while (remaining > 0) {
            val n = input.skip(remaining)
            if (n <= 0) {
                if (input.read() < 0) break
                remaining--
            } else {
                remaining -= n
            }
        }
        return count - remaining
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int = 0): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in from..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private const val BLOCK_VORBIS_COMMENT = 4
    private const val MAX_FLAC_BLOCKS = 64
    private const val MAX_ID3_BYTES = 4 * 1024 * 1024
    private const val MAX_MP4_SCAN = 8 * 1024 * 1024
    private const val FRAME_HEADER_SIZE = 10
}

/**
 * LRC 解析。
 *
 * 实测本机歌词的特征（200 首抽样）：
 * - 时间标签形如 `[00:00.52]`，也有 `[00:00.000]` 与 `[mm:ss:xx]` 两种变体
 * - 元信息标签：ti / ar / al / by / offset / kuwo / ver / hash / sign / total
 * - 45/200 带 `[offset:]`
 * - **0/200 带字级标签 `<mm:ss.xx>`**；带字级标签的歌词（`<..>` 与行内 `[..]`）现在直接解析，没有的才按字数合成
 * - 平均 57.6 行
 *
 * 另一条同样重要的实测（全库 294 首）：
 * - **18 首（6%）是双语歌词**，写法是「同一时间戳写两行」，原文在前、译文在后
 * - 译文位常有占位符 `//`（34 处），表示这句没有翻译
 * - 另有 2 处把 3～4 行制作信息挤在同一个时间戳
 *
 * 双语那一条必须在这里配对成「原文 + 译文」，否则选行时会取到译文，整体错位一行。
 *
 * 说明：本对象是插件内部使用的工具，不对外构成 API。之所以不是 `internal`，
 * 是为了让 `tools/probe` 下的探针能直接调用它做全库机械校验——
 * 歌词解析的正确性（尤其是双语配对）只靠肉眼看渲染结果是查不出来的。
 */
object LrcParser {

    /**
     * 时间标签（**两段式**：`分:秒(.小数)`）：行首、行内、行尾、逐字标记都是这个形状。
     *
     * 毫秒位**不能限死 1~3 位**：有些压制工具会写 5~6 位（`[01:47.490005]`、
     * `[03:25.54001]`）。原来写的是 `\d{1,3}`，这些行整个匹配不上，于是被
     * 当成「没有时间标签的行」直接丢掉——实测本机 298 首里有 18 首、共 63 行
     * 因此消失，而且每次播那首歌都丢同一句（《天下无双》丢 2 行）。
     *
     * 小数位允许为空（`[00:01.]`），这种残缺标签以前会让整行消失。
     */
    private val TIME_TAG = Regex(
        """\[(\d{1,3})[:：](\d{1,2})(?:[.．:：,，](\d*))?]"""
    )

    /**
     * **三段式**（`时:分:秒.小数`）——有些工具导出的是 hh:mm:ss。
     *
     * 必须**要求小数部分存在**才当三段式：`[00:01：50]` 这类中文歌词里常见的
     * 「分:秒.百分秒」写法（全角冒号当分隔符）如果被贪心当成 hh:mm:ss，
     * 1.5 秒会变成 1 分 50 秒——实测把整句歌词推到 110 秒后。
     */
    private val HOUR_TAG = Regex(
        """\[(\d{1,3})[:：](\d{1,3})[:：](\d{1,2})[.．:：,，](\d*)]"""
    )

    /**
     * 增强型 LRC / SPL 的**延迟逐字标记**：`<00:12.34>`。
     *
     * 分组编号与 [TIME_TAG] 一致。收尾的 `>` 写成可选：残缺标签也整段吃掉，
     * 绝不能把半个时间戳留在正文里——「任务栏歌词连时间戳一起显示」就是这么来的。
     */
    private val ANGLE_TAG = Regex(
        """<(\d{1,3})[:：](\d{1,2})(?:[.．:：,，](\d*))?>?"""
    )

    /** 三段式的尖括号版本（`<时:分:秒.小数>`），分组与 [HOUR_TAG] 一致。 */
    private val HOUR_ANGLE_TAG = Regex(
        """<(\d{1,3})[:：](\d{1,3})[:：](\d{1,2})[.．:：,，](\d*)>?"""
    )

    /**
     * 兜底剥离：全角 `［］`、`【】` 以及没有闭合的残缺时间戳。
     *
     * 只在**分块**时使用：正文由分块拼出来，此刻剥干净，后面逐字切分的
     * 字符偏移才不会和显示文本错位（事后再从成品文本里补剥就会错位）。
     */
    private val ANY_TIME_TAG = Regex(
        """[<［【\[](?:(\d{1,3})[:：])?\d{1,3}[:：]\d{1,2}(?:[.．:：,，]\d*)?[>］】\]]?"""
    )

    /**
     * 元信息标签（[ar:…] 等）。**不带行首锚点**：行首、行尾、连续多个都要剥——
     * 旧写法只认行首，[00:01][ar:X][al:Y][by:Z]歌词 会把后两个漏到显示文本里。
     */
    private val META_TAG = Regex(
        """\[(ti|ar|al|by|offset|kuwo|ver|kugou|total|length|hash|sign|re|ve|tool|artist|album|title):[^\]]*]""",
        RegexOption.IGNORE_CASE
    )

    /** 扫描到的一个时间标签。 */
    private class FoundTag(val range: IntRange, val ms: Long, val angle: Boolean)

    /**
     * YRC / QQ 音乐的**逐字元组**：紧跟在字后面写 `(起始毫秒,时长毫秒,标志)`。
     *
     * 形如 `[00:12.345]我(12345,500,0)们(12845,300,0)`。它不是歌词内容，
     * 不剥掉就会把括号和数字原样画到任务栏上（"满屏数字"）。
     * 这是国内逐字歌词覆盖率最高的格式。
     */
    private val YRC_TUPLE = Regex("""\((\d+),(\d+),\d+\)""")

    /** 逐字切分点：正文内字符偏移 → 绝对时间。 */
    private class Cut(val offset: Int, val ms: Long)

    /** 单行解析结果（尚未按重复时间戳展开）。 */
    private class ParsedLine(
        /** 行首连续的 `[..]` 时间戳（重复行简写），已加 offset；至少一个。 */
        val startTags: List<Long>,
        /** 所有时间戳剥净后的正文。 */
        val text: String,
        /** 行尾结束时间戳（SPL 显式行结尾），已加 offset。 */
        val explicitEndMs: Long?,
        /** 逐字切分点，锚定在第一个行首时间戳上。 */
        val cuts: List<Cut>,
        /** 存在真实的行内/逐字时间戳；没有就退回按字数合成。 */
        val wordTimed: Boolean
    )

    /** 时间轴上的一条记录：重复行已展开、尚未分组。 */
    private class StagedEntry(
        val startMs: Long,
        val text: String,
        /** 已平移到本条 [startMs] 上的逐字切分点。 */
        val cuts: List<Cut>,
        val explicitEndMs: Long?,
        val wordTimed: Boolean,
        /** SPL 省略时间戳的翻译行挂在这里（无标签正文行紧跟主歌词行时写入）。 */
        var translation: String? = null
    )

    /** 分组后的一条显示内容。 */
    private class GroupEntry(
        val text: String,
        val translation: String?,
        /** 提供逐字切分与行尾时间的原始条目；多行拼接时为 null。 */
        val main: StagedEntry?
    )

    /**
     * 解析成按时间排序的歌词行。空白行会被剔除。
     *
     * 时间戳有三种位置，一律**只进时间轴、不进正文**：
     * - 行首 `[00:12.34]`（可多个，重复行简写）；
     * - 行内 / 行尾 `[00:12.34]`（SPL 逐字标记与显式行结尾）；
     * - 行内 `<00:12.34>`（增强型 LRC 的延迟逐字标记）。
     *
     * 有行内/逐字时间戳时，[LyricCell] 直接用歌词里给的真实时间；
     * 没有时才退回 [SyllableSynthesizer] 按字数合成。
     */
    fun parse(raw: String, synthesizedCells: Boolean = true, adaptiveTempo: Boolean = true): List<LyricLine> {
        // TTML 走独立解析器：它自带字级时间，不需要再合成，也没有 `[mm:ss]` 标签
        if (TtmlParser.looksLikeTtml(raw)) {
            val ttml = TtmlParser.parse(raw)
            if (ttml.isNotEmpty()) return ttml
        }
        val offsetMs = readOffset(raw)
        val staged = ArrayList<StagedEntry>()

        var adjacent: List<StagedEntry>? = null // 上一条正文行的条目：SPL 无时间戳翻译的落点
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                adjacent = null
                continue
            }
            val parsed = parseLine(trimmed, offsetMs)
            if (parsed != null) {
                // 重复行简写 [00:01][00:03]文本：每个行首时间戳各出一条，
                // 逐字切分点整体平移，保持与行首的相对位置不变。
                val firstStart = parsed.startTags.first()
                val entries = ArrayList<StagedEntry>(parsed.startTags.size)
                for (tagMs in parsed.startTags) {
                    val delta = tagMs - firstStart
                    entries.add(
                        StagedEntry(
                            startMs = tagMs,
                            text = parsed.text,
                            cuts = if (delta == 0L) parsed.cuts
                            else parsed.cuts.map { Cut(it.offset, maxOf(tagMs, it.ms + delta)) },
                            explicitEndMs = parsed.explicitEndMs,
                            wordTimed = parsed.wordTimed
                        )
                    )
                }
                staged.addAll(entries)
                adjacent = entries
                continue
            }

            // parseLine 返回 null 的行分三种（SPL 语法）：
            // ① 纯元信息行（[ar:…] 等）——按兼容性字段忽略，**不打断**翻译的相邻关系；
            // ② 纯时间戳行——显式结束标记，打断相邻关系；
            // ③ 没有任何时间标签的正文——省略时间戳的翻译行，挂在上一句歌词上。
            if (findTags(trimmed).isEmpty()) {
                val residue = stripChunk(trimmed)
                if (residue.isBlank()) continue // ① 元信息行
                val host = adjacent
                if (host != null && !isPlaceholder(residue)) {
                    for (entry in host) {
                        if (entry.translation == null) entry.translation = residue
                    }
                }
                // 翻译必须紧挨主歌词：再来一行无标签正文就不再挂了
                adjacent = null
                continue
            }
            adjacent = null // ② 结束标记行
        }

        if (staged.isEmpty()) return emptyList()
        staged.sortBy { it.startMs }

        // ── 逐字节奏自适应（开关：typography.adaptiveWordTiming）──
        // 用全曲「行距 / 字数」的稳健中位数校准单字时长上限：快歌密度高 → 上限紧
        // （间奏行收尾快、不拖尾），慢歌密度低 → 上限松（长音不被压缩）。
        // 关闭时退回静态上限（700ms/字）。
        val perCharCapMs = if (adaptiveTempo && synthesizedCells) {
            estimatePerCharMs(staged)
        } else {
            SyllableSynthesizer.MAX_MS_PER_CHAR
        }
        val groups = groupByTimestamp(staged)

        val lines = ArrayList<LyricLine>(groups.size)
        for (g in groups.indices) {
            val startMs = groups[g].first
            val naturalEnd = groups.getOrNull(g + 1)?.first ?: (startMs + TAIL_DURATION_MS)
            for (entry in groups[g].second) {
                // SPL 显式行结尾优先于「到下一句为止」；
                // 不晚于本行开始（重复行的靠后实例）时视为没有行尾时间戳。
                val endMs = entry.main?.explicitEndMs?.takeIf { it > startMs } ?: naturalEnd
                lines.add(
                    LyricLine(
                        startMs = startMs,
                        endMs = endMs,
                        text = entry.text,
                        translation = entry.translation,
                        cells = if (synthesizedCells) cellsFor(entry, startMs, endMs, perCharCapMs) else emptyList()
                    )
                )
            }
        }
        return lines
    }

    /** 有真实逐字时间就按切分点切，没有就退回按字数合成。 */
    private fun cellsFor(entry: GroupEntry, startMs: Long, endMs: Long, perCharCapMs: Long): List<LyricCell> {
        val main = entry.main
        if (main != null && main.wordTimed && main.cuts.isNotEmpty()) {
            return cellsFromCuts(entry.text, main.cuts, endMs)
        }
        return SyllableSynthesizer.synthesize(entry.text, startMs, endMs, perCharCapMs)
    }

    /**
     * 按逐字切分点把正文切成单元。
     *
     * 切分点单调不减、首点在偏移 0，因此各段恰好无重叠地覆盖正文；
     * 段内再按字符权重细分——`WordScan` 的进度按字符数走，段内均匀切开才对得上。
     */
    private fun cellsFromCuts(text: String, cuts: List<Cut>, endMs: Long): List<LyricCell> {
        val cells = ArrayList<LyricCell>(text.length)
        for (i in cuts.indices) {
            val from = cuts[i].offset.coerceIn(0, text.length)
            val to = (cuts.getOrNull(i + 1)?.offset ?: text.length).coerceIn(from, text.length)
            if (from >= to) continue
            val segStart = cuts[i].ms
            val segEnd = if (i == cuts.lastIndex) {
                maxOf(endMs, segStart)
            } else {
                // 下一个切分点可能晚于行尾（时间轴打架），至少不出现负时长
                maxOf(cuts[i + 1].ms, segStart)
            }
            cells.addAll(SyllableSynthesizer.split(text.substring(from, to), segStart, segEnd))
        }
        return cells
    }

    /**
     * 解析单行：剥出正文、行首时间戳、行尾时间戳与逐字切分点。
     *
     * 没有任何时间标签的行返回 null——没有起点的行进不了时间轴，
     * 兜底数据由播放器的行回调（累加模式）提供。
     */
    private fun parseLine(line: String, offsetMs: Long): ParsedLine? {
        val found = findTags(line)
        if (found.isEmpty()) return null
        // YRC / QQ 逐字：元组是字级时间戳，先走专用路径，失败再退回通用解析
        if (YRC_TUPLE.containsMatchIn(line)) {
            parseTupleLine(line, found, offsetMs)?.let { return it }
        }
        // 负偏移把开头几行推到 0 之前时抬平到 0：负的 startMs 会让选行器永远
        // 命中最后一行（"整首只显示最后一句"）。抬平后最多是开头几行挤在 0 点。
        val firstTagMs = (found.first().ms + offsetMs).coerceAtLeast(0L)

        val startTags = ArrayList<Long>()
        val chunks = ArrayList<Pair<String, Long>>()
        var pending: Long? = null       // 最近一个非行首标签给出的逐字时间
        var prevTagMs = Long.MIN_VALUE  // 逐字标记必须递增，这里记上一个标签
        var lastTagMs = Long.MIN_VALUE  // 最后一个非行首标签；行尾停在标签上时就是结束时间
        var textBegan = false
        var wordTimed = false
        var cursor = 0

        for (tag in found) {
            val ms = (tag.ms + offsetMs).coerceAtLeast(0L)
            val chunk = stripChunk(line.substring(cursor, tag.range.first))
            cursor = tag.range.last + 1

            // 行首连续的 [..] 时间戳：重复行简写，不算逐字标记。
            // 前面只允许空白、且尚无逐字标记——否则
            // `[05:20.22]<05:21.22>文本` 里的 <..> 会被误当成行首，
            // 把「延迟逐字」读成「重复行」。
            if (!textBegan && chunk.isBlank() && !tag.angle && pending == null) {
                startTags.add(ms)
                prevTagMs = ms
                continue
            }

            if (chunk.isNotEmpty()) {
                chunks.add(chunk to (pending ?: startTags.firstOrNull() ?: firstTagMs))
                if (chunk.isNotBlank()) textBegan = true
            }

            // 逐字标记必须递增；乱序的按 SPL 规则忽略，但标签本身仍从正文里剥掉。
            if (ms >= prevTagMs) {
                pending = ms
                wordTimed = true
            }
            prevTagMs = maxOf(prevTagMs, ms)
            lastTagMs = ms
        }

        val tail = stripChunk(line.substring(cursor))
        if (tail.isNotEmpty()) {
            chunks.add(tail to (pending ?: startTags.firstOrNull() ?: firstTagMs))
        }
        // 行尾停在标签上（其后只有空白）：SPL 显式行结尾。
        // 纯时间戳行没有正文，会在下面判空丢弃——它只是结束标记，不产生歌词行。
        val explicitEndMs = if (tail.isBlank() && lastTagMs != Long.MIN_VALUE) lastTagMs else null

        if (startTags.isEmpty()) startTags.add(firstTagMs)

        val concat = chunks.joinToString("") { it.first }
        var text = concat.trim()
        var trustedCuts = true
        if (META_TAG.containsMatchIn(text)) {
            // 元信息在正文里占了位（例如时间戳后带空格的写法），
            // 剥掉它会挪动字符偏移，逐字切分不再可信——退回按字数合成。
            text = META_TAG.replace(text, "").trim()
            trustedCuts = false
        }
        // ANYNC 的 ParsedLyricLine 在文本为空时会抛 ArgumentException
        // （"Line text cannot be empty."），所以空白行必须在插件侧剔除，
        // 否则渲染器在投影歌词时会异常。
        if (text.isEmpty()) return null

        val cuts = ArrayList<Cut>()
        if (trustedCuts) {
            // 分块与正文对齐：掐掉首尾空白后，切分点跟着一起平移、裁剪。
            val lead = concat.indexOfFirst { !it.isWhitespace() }
            val textEnd = lead + text.length
            var offset = 0
            for ((chunk, anchor) in chunks) {
                val begin = offset
                offset += chunk.length
                val lo = maxOf(begin, lead)
                val hi = minOf(offset, textEnd)
                if (lo >= hi) continue
                val cutOffset = lo - lead
                if (cuts.isNotEmpty() && (anchor <= cuts.last().ms || cutOffset <= cuts.last().offset)) {
                    continue // 乱序/同刻的逐字标记：并进上一段
                }
                cuts.add(Cut(cutOffset, anchor))
            }
        }

        return ParsedLine(startTags, text, explicitEndMs, cuts, wordTimed && trustedCuts)
    }

    /**
     * YRC 行：`[00:12.345]我(12345,500,0)们(12845,300,0)`。
     *
     * 元组**跟在它所标注的字后面**：`我(12345,…)` 表示「我」从 12345ms 开始。
     * 所以每段的起点取紧随其后的元组；最后一段没有元组，用上一段的结束时间。
     */
    private fun parseTupleLine(line: String, found: List<FoundTag>, offsetMs: Long): ParsedLine? {
        val startTags = ArrayList<Long>()
        var cursor = 0
        for (tag in found) {
            if (line.substring(cursor, tag.range.first).isNotBlank()) break
            startTags.add(tag.ms + offsetMs)
            cursor = tag.range.last + 1
        }
        if (startTags.isEmpty()) return null
        val body = line.substring(cursor)

        val text = StringBuilder(body.length)
        val rawCuts = ArrayList<Pair<Int, Long>>()   // 文本偏移 → 绝对毫秒
        var nextMs = startTags.first()
        var last = 0
        for (m in YRC_TUPLE.findAll(body)) {
            val piece = body.substring(last, m.range.first)
            val tupleStart = (m.groupValues[1].toLongOrNull() ?: 0L) + offsetMs
            if (piece.isNotEmpty()) {
                rawCuts.add(text.length to tupleStart)
                text.append(piece)
            }
            nextMs = tupleStart + (m.groupValues[2].toLongOrNull() ?: 0L)
            last = m.range.last + 1
        }
        val tail = body.substring(last)
        if (tail.isNotEmpty()) {
            rawCuts.add(text.length to nextMs)
            text.append(tail)
        }

        val raw = text.toString()
        val lead = raw.indexOfFirst { !it.isWhitespace() }
        if (lead < 0) return null
        val visible = raw.trim()
        if (visible.isEmpty()) return null

        val cuts = ArrayList<Cut>()
        for ((offset, ms) in rawCuts) {
            val shifted = offset - lead
            if (shifted >= visible.length) continue
            val at = shifted.coerceAtLeast(0)
            if (cuts.isNotEmpty() && (ms <= cuts.last().ms || at <= cuts.last().offset)) continue
            cuts.add(Cut(at, ms))
        }
        // 正文起始处必须有一个切分点，否则首字会落空
        if (cuts.isEmpty() || cuts[0].offset > 0) {
            cuts.add(0, Cut(0, startTags.first()))
        }
        return ParsedLine(startTags, visible, null, cuts, true)
    }

    /** 按位置合并行内 `[..]` 与 `<..>` 两类时间标签（含三段式小时写法）。 */
    private fun findTags(line: String): List<FoundTag> {
        val tags = ArrayList<FoundTag>()
        for (m in TIME_TAG.findAll(line)) tags.add(FoundTag(m.range, toMillis(m), false))
        for (m in HOUR_TAG.findAll(line)) tags.add(FoundTag(m.range, toMillisHour(m), false))
        for (m in ANGLE_TAG.findAll(line)) tags.add(FoundTag(m.range, toMillis(m), true))
        for (m in HOUR_ANGLE_TAG.findAll(line)) tags.add(FoundTag(m.range, toMillisHour(m), true))

        // 同一处可能同时被「两段式」和「三段式」命中（后者更长，例如
        // `<00:00:02.50>` 会被两段式截成 `<00:00:02`）。先按起点、再按长度降序，
        // 然后丢掉与已接受区间重叠的匹配——否则 parseLine 里 `substring(cursor, first)`
        // 会拿到 first < cursor 直接抛 StringIndexOutOfBoundsException。
        tags.sortWith(compareBy({ it.range.first }, { -it.range.last }))
        val out = ArrayList<FoundTag>(tags.size)
        var lastEnd = -1
        for (tag in tags) {
            if (tag.range.first <= lastEnd) continue
            out.add(tag)
            lastEnd = tag.range.last
        }
        return out
    }

    /**
     * 分块级剥离：元信息标签 + 一切形似时间戳的东西。
     *
     * 必须在拼接正文之前做：事后再从成品文本里补剥，逐字偏移就对不上了。
     */
    private fun stripChunk(chunk: String): String {
        if (chunk.isEmpty()) return chunk
        return ANY_TIME_TAG.replace(META_TAG.replace(chunk, ""), "")
    }

    /**
     * 把时间轴按时间戳分组，顺带合并「原文 + 译文」。
     *
     * 双语 LRC 的固定写法就是把原文和译文用**两个完全一样的时间标签**写在一起：
     * ```
     * [00:13.68]I'm sittin' here in the boring room
     * [00:13.68]我呆坐在这了无生趣的房间
     * ```
     *
     * 不合并的后果很具体：两条记录 `startMs` 相同，选行时取「最后一个
     * `startMs <= 当前位置`」会取到**后一条（译文）**，于是主行显示译文、
     * 第二行显示下一句原文——整体错位一行。
     *
     * 实测本机音乐库：294 首里 18 首（6%）是双语，全部是「原文在前、译文在后」。
     */
    private fun groupByTimestamp(
        staged: List<StagedEntry>
    ): List<Pair<Long, List<GroupEntry>>> {
        // 先把「同一时间戳」切成区块，再判断这份歌词到底是不是双语。
        //
        // 判据用**比例**，而不是「只要出现两行同时间戳就配对」：
        // 实测本机 298 首，「同时间戳恰两行」的区块占比在真双语里是 61.5%~100%，
        // 在非双语里只有 1.8%~20%——而后者全是制作人员名单
        // （`[03:38.27]Keyboards, Synths & Programming : Gary Tong` +
        //  `[03:38.27]Produced by Anthony Sun / Gary Tong / Eason Chan`、
        //  `[00:00.11]作曲：Eric Kwok` + `[00:00.11]编曲：Eric Kwok`），不是译文。
        //
        // 误判的代价很大：只要有一行被当成译文，整首歌就进入「有翻译」模式，
        // 其余每一行的第二行都显示「…」占位——用户看到的就是「第二行不显示」。
        val blocks = ArrayList<IntArray>() // 每块是 [start, end)
        var cursor = 0
        while (cursor < staged.size) {
            val startMs = staged[cursor].startMs
            var end = cursor
            while (end < staged.size && staged[end].startMs == startMs) end++
            blocks.add(intArrayOf(cursor, end))
            cursor = end
        }
        if (blocks.isEmpty()) return emptyList()

        val pairBlocks = blocks.count { it[1] - it[0] == 2 }
        val bilingual = pairBlocks.toDouble() / blocks.size >= BILINGUAL_MIN_PAIR_RATIO

        val groups = ArrayList<Pair<Long, List<GroupEntry>>>(blocks.size)
        for (b in blocks) {
            val startMs = staged[b[0]].startMs
            val entries = (b[0] until b[1]).map { staged[it] }
            val groupEntries: List<GroupEntry> = when {
                entries.size == 1 -> listOf(GroupEntry(entries[0].text, entries[0].translation, entries[0]))

                // 双语文件：同一时间戳的前后两行就是「原文 + 译文」
                bilingual && entries.size == 2 -> {
                    val first = entries[0]
                    val second = entries[1]
                    if (isPlaceholder(first.text)) {
                        // 极少数写法会把占位符放在前面；此时第二行才是真正要显示的内容
                        listOf(GroupEntry(second.text, second.translation, second))
                    } else {
                        // 同时间戳的译文优先，没有才是 SPL 省略时间戳的翻译行
                        val translation = second.text.takeIf { !isPlaceholder(it) }
                            ?: first.translation
                        listOf(GroupEntry(first.text, translation, first))
                    }
                }

                // 其余情况（两行制作信息，或 3~4 行挤在同一个时间戳）：拼成一行。
                // 不能留成多条同时间戳的行：[LyricLineSelector.indexOfLine] 取的是
                // 「最后一个 startMs <= 位置」，前面几条永远显示不出来，等于丢句。
                // 拼接破坏了逐字偏移，这条不带真实逐字数据，退回按字数合成。
                else -> listOf(GroupEntry(entries.joinToString(" ") { it.text }, null, null))
            }
            groups.add(startMs to groupEntries)
        }
        return groups
    }

    /**
     * 是否只是「这句没有翻译」的占位符。
     *
     * 实测翻译位上的占位符只有一种：QQ 音乐的 `//`（本机出现 34 次）。
     * 判定放宽到「很短、且不含任何字母数字或汉字」——`//`、`…`、`♪` 这类都算，
     * 否则第二行会老老实实把 `//` 显示出来。
     */
    private fun isPlaceholder(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        if (t.length > MAX_PLACEHOLDER_LENGTH) return false
        return t.none { it.isLetterOrDigit() }
    }

    /**
     * `[offset:]` 单位毫秒。注意各家播放器对该值的正负方向实现不一致，此处按「加到时间轴」处理。
     *
     * 必须夹取：`[offset:9223372036854775807]` 会让 `startMs` 溢出成负数，
     * 而选行器取的是"最后一个 `startMs <= 位置`"——全负时位置 0 直接命中**最后一行**，
     * 表现为整首歌从头到尾只显示最后一句。
     */
    private fun readOffset(raw: String): Long {
        val match = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE).find(raw) ?: return 0L
        return (match.groupValues[1].toLongOrNull() ?: 0L)
            .coerceIn(-MAX_LYRIC_OFFSET_MS, MAX_LYRIC_OFFSET_MS)
    }

    /** 两段式 `分:秒(.小数)`。 */
    private fun toMillis(tag: MatchResult): Long {
        val minutes = tag.groupValues[1].toLongOrNull() ?: 0L
        val seconds = tag.groupValues[2].toLongOrNull() ?: 0L
        return (minutes * 60 + seconds) * 1_000 + fractionMillis(tag.groupValues[3])
    }

    /** 三段式 `时:分:秒.小数`。 */
    private fun toMillisHour(tag: MatchResult): Long {
        val hours = tag.groupValues[1].toLongOrNull() ?: 0L
        val minutes = tag.groupValues[2].toLongOrNull() ?: 0L
        val seconds = tag.groupValues[3].toLongOrNull() ?: 0L
        return ((hours * 60 + minutes) * 60 + seconds) * 1_000 + fractionMillis(tag.groupValues[4])
    }

    /** 小数位 → 毫秒：1 位=十分之一秒、2 位=百分之一秒、≥3 位取前三位。 */
    private fun fractionMillis(fraction: String): Long = when {
        fraction.isEmpty() -> 0L
        fraction.length == 1 -> fraction.toLong() * 100
        fraction.length == 2 -> fraction.toLong() * 10
        else -> fraction.substring(0, 3).toLong()
    }

    /**
     * 全曲「行距 / 字数」的稳健中位数 = 这首歌的典型单字节拍（毫秒）。
     * 夹在 [MIN_ADAPTIVE_MS_PER_CHAR, MAX_ADAPTIVE_MS_PER_CHAR] 之间：
     * 下限防超快歌被间奏行带偏，上限防慢歌间奏把上限撑爆（末字冻结的老问题）。
     * 样本不足（<3 行）退回静态上限。
     */
    private fun estimatePerCharMs(staged: List<StagedEntry>): Long {
        val densities = ArrayList<Long>(staged.size)
        for (i in 0 until staged.size - 1) {
            val chars = staged[i].text.count { !it.isWhitespace() }
            if (chars <= 0) continue
            val interval = staged[i + 1].startMs - staged[i].startMs
            if (interval <= 0) continue
            densities.add(interval / chars)
        }
        if (densities.size < 3) return SyllableSynthesizer.MAX_MS_PER_CHAR
        densities.sort()
        return densities[densities.size / 2].coerceIn(MIN_ADAPTIVE_MS_PER_CHAR, MAX_ADAPTIVE_MS_PER_CHAR)
    }

    private const val MIN_ADAPTIVE_MS_PER_CHAR = 180L
    private const val MAX_ADAPTIVE_MS_PER_CHAR = 1_200L

    private const val TAIL_DURATION_MS = 5_000L

    /**
     * 「同时间戳恰两行」的区块占全部区块的最少比例，达到才按双语处理。
     *
     * 实测本机：真双语 61.5%~100%，假配对（制作人员名单）1.8%~20%，中间是空的。
     */
    private const val BILINGUAL_MIN_PAIR_RATIO = 0.5

    /** 超过这个长度就不再当成「无翻译」占位符——真歌词也可能只有一个符号。 */
    private const val MAX_PLACEHOLDER_LENGTH = 6

    /** `[offset:]` 的合理范围：±60 秒。超出的一律夹住。 */
    private const val MAX_LYRIC_OFFSET_MS = 60_000L
}

/**
 * 合成字级时间。
 *
 * 内嵌歌词是纯行级 LRC，没有「第几个字在第几毫秒」的信息，
 * 因此按字符权重把整行时长分配下去，得到可用于逐字高亮的单元。
 *
 * 这只能近似：节奏快的段落会略有偏差，适合当视觉增强，不适合当精确卡拉OK。
 * 如果宿主或歌词里带了真实字级数据（SPW 的 `lyricsCells` 非空），应当优先用真实数据。
 *
 * 说明：本对象是插件内部使用的工具，不对外构成 API。之所以不是 `internal`，
 * 是为了让 `tools/probe` 下的探针能直接调用它做全库机械校验——
 * 歌词解析的正确性（尤其是双语配对）只靠肉眼看渲染结果是查不出来的。
 */
object SyllableSynthesizer {


    fun synthesize(text: String, startMs: Long, naturalEndMs: Long, perCharCapMs: Long = MAX_MS_PER_CHAR): List<LyricCell> {
        if (text.isEmpty()) return emptyList()

        // 时间分配模型（用户反馈校准：快歌跟不上、慢歌超前）：
        // · 演唱基本占满「本行开始 → 下一行开始前的换气」，所以从行距里扣掉
        //   换气 [BREATH_MS]（随行距自适应收窄）——不扣的话行间空档被摊进
        //   逐字进度，快歌整行系统性拖慢（跟不上唱的）；
        // · 单字上限 [MAX_MS_PER_CHAR] 只用于**超长间奏**时提前收尾（不让
        //   最后一个字冻住），上限放到 700ms 后慢歌长音不再被压缩（此前
        //   400ms/字 会把慢歌压进过短窗口，高亮跑得比唱得快）。
        // ⚠️ 宿主对最后一句 / 间奏占位句可能给出 endTime <= startTime（甚至 0）。
        // 此时 coerceIn(startMs + 1, naturalEndMs) 的 min > max，Kotlin 会直接抛
        // IllegalArgumentException，而这里跑在宿主的行回调线程上、没有任何兜底——
        // 最坏表现是"某首歌播到某一句后歌词彻底不动"。
        // 先把结束时间抬到"至少 1ms 之后"，再走正常分配。
        val safeEnd = if (naturalEndMs <= startMs) startMs + 1 else naturalEndMs
        val naturalSpan = (safeEnd - startMs).coerceAtLeast(1)
        val maxSpan = maxOf(MIN_LINE_SPAN_MS, text.length * perCharCapMs)
        val breath = minOf(BREATH_MS, naturalSpan / 4)
        val endMs = (startMs + minOf(naturalSpan - breath, maxSpan)).coerceIn(startMs + 1, safeEnd)

        val weights = text.map { weight(it) }
        val totalWeight = weights.sum().coerceAtLeast(1)
        val span = endMs - startMs

        val cells = ArrayList<LyricCell>(text.length)
        var cursor = startMs
        var consumed = 0
        for (i in text.indices) {
            consumed += weights[i]
            val boundary = startMs + span * consumed / totalWeight
            val cellEnd = if (i == text.lastIndex) endMs else boundary.coerceAtLeast(cursor + 1)
            cells.add(LyricCell(startMs = cursor, endMs = cellEnd, text = text[i].toString()))
            cursor = cellEnd
        }
        return cells
    }

    /**
     * 把一段**有真实起止时间**的文本按字符权重切成逐字单元。
     *
     * 与 [synthesize] 的区别：时间来自歌词本身，不加上限——拖长音一唱三秒是事实，
     * 合成器的「700ms/字」上限只适用于按字数猜的场合。
     * [endMs] 不晚于 [startMs] 时给零时长单元（`WordScan` 把零时长整段计入）。
     */
    fun split(text: String, startMs: Long, endMs: Long): List<LyricCell> {
        if (text.isEmpty()) return emptyList()
        val span = endMs - startMs
        if (span <= 0) return listOf(LyricCell(startMs, startMs, text))
        val weights = text.map { weight(it) }
        val total = weights.sum().coerceAtLeast(1)
        val cells = ArrayList<LyricCell>(text.length)
        var cursor = startMs
        var consumed = 0
        for (i in text.indices) {
            consumed += weights[i]
            val boundary = startMs + span * consumed / total
            val cellEnd = if (i == text.lastIndex) endMs else maxOf(boundary, cursor)
            cells.add(LyricCell(cursor, cellEnd, text[i].toString()))
            cursor = cellEnd
        }
        return cells
    }

    /** 粗略的「这个字符要唱多久」权重。CJK 一字一音节，拉丁字母更快。 */
    private fun weight(ch: Char): Int = when {
        ch.isWhitespace() -> 1
        ch.code in 0x4E00..0x9FFF -> 4          // 中日韩统一表意文字
        ch.code in 0x3040..0x30FF -> 4          // 日文假名
        ch.code in 0xAC00..0xD7AF -> 4          // 韩文
        ch.isLetterOrDigit() -> 2               // 拉丁字母与数字
        else -> 1                               // 标点
    }

    /** 单字演唱时长上限（只在超长间奏时生效，覆盖慢歌长音的平均节拍）。 */
    /** 静态单字上限（自适应关闭时的默认值；自适应开启时由全曲密度校准）。 */
    const val MAX_MS_PER_CHAR = 700L

    /** 行间换气/呼吸预留——从行距里扣掉，避免摊进逐字进度造成滞后。 */
    private const val BREATH_MS = 350L

    private const val MIN_LINE_SPAN_MS = 800L
}
