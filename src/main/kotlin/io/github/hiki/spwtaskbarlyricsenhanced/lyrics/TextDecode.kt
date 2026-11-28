package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * GBK 解码（自带映射表版）。
 *
 * 宿主是 jlink 裁剪过的运行时，**没有 GBK 字符集**（缺 `jdk.charsets`），
 * `Charset.forName("GBK")` 会抛异常。但中文音乐的同目录 .lrc、ID3 歌词
 * 大量是 GBK 写的，不解就是乱码。因此映射表随插件自带：
 * `resources/gbk-table.bin`，23940 个双字节项（0x81..0xFE × 0x40..0xFE 去掉 0x7F），
 * 每项一个 UTF-16 码元、大端 2 字节。
 *
 * 单字节按 cp936 惯例：< 0x80 是 ASCII，0x80 是欧元符号。
 * GB18030 的四字节序列不在表里，解不出的字节按严格/宽松两种策略处理。
 */
object Gbk {

    private const val LEAD_MIN = 0x81
    private const val LEAD_MAX = 0xFE
    private const val TRAIL_MIN = 0x40
    private const val TRAIL_MAX = 0xFE
    private const val TRAIL_GAP = 0x7F
    private const val COLS = TRAIL_MAX - TRAIL_MIN // 190：0x40..0xFE 去掉 0x7F

    private val table: ShortArray by lazy { load() }

    private fun load(): ShortArray {
        val size = (LEAD_MAX - LEAD_MIN + 1) * COLS
        val stream = Gbk::class.java.getResourceAsStream("/gbk-table.bin")
            ?: return ShortArray(size)
        return stream.use {
            val bytes = it.readBytes()
            if (bytes.size < size * 2) return ShortArray(size)
            val t = ShortArray(size)
            for (i in 0 until size) {
                t[i] = (((bytes[i * 2].toInt() and 0xFF) shl 8) or
                    (bytes[i * 2 + 1].toInt() and 0xFF)).toShort()
            }
            t
        }
    }

    /** 严格解码：任何解不出的字节都判失败返回 null。 */
    fun decodeStrict(bytes: ByteArray): String? = decodeBytes(bytes, strict = true)

    /** 宽松解码：解不出的字节用 `?` 代替。 */
    fun decode(bytes: ByteArray): String = decodeBytes(bytes, strict = false) ?: ""

    private fun decodeBytes(bytes: ByteArray, strict: Boolean): String? {
        val sb = StringBuilder(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b < 0x80 -> {
                    sb.append(b.toChar())
                    i++
                }

                b == 0x80 -> {
                    // cp936：0x80 是欧元符号
                    sb.append('\u20AC')
                    i++
                }

                b in LEAD_MIN..LEAD_MAX && i + 1 < bytes.size -> {
                    val b2 = bytes[i + 1].toInt() and 0xFF
                    if (b2 in TRAIL_MIN..TRAIL_MAX && b2 != TRAIL_GAP) {
                        val idx = (b - LEAD_MIN) * COLS +
                            (b2 - TRAIL_MIN) - (if (b2 > TRAIL_GAP) 1 else 0)
                        val c = table[idx].toInt() and 0xFFFF
                        if (c == 0) {
                            if (strict) return null
                            sb.append('?')
                        } else {
                            sb.append(c.toChar())
                        }
                        i += 2
                    } else {
                        if (strict) return null
                        sb.append('?')
                        i++
                    }
                }

                else -> {
                    // 0xFF、孤立的双字节前导（含 GB18030 四字节序列的开头）等
                    if (strict) return null
                    sb.append('?')
                    i++
                }
            }
        }
        return sb.toString()
    }
}

/**
 * 文本解码兜底：UTF-8 严格优先，失败退回 GBK。
 *
 * 平时歌词标签是 UTF-8（FLAC 规范强制）；GBK 的 .lrc/ID3 走 [Gbk]。
 */
object TextDecode {

    /** 字节流 → 文本：严格 UTF-8 解得动就 UTF-8，否则 GBK。 */
    fun bestEffort(bytes: ByteArray): String =
        strictUtf8(bytes) ?: Gbk.decode(bytes)

    /** 严格 UTF-8：存在任何非法序列就返回 null。 */
    fun strictUtf8(bytes: ByteArray): String? = try {
        val decoder = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (_: Throwable) {
        null
    }

    /**
     * ID3 编码 0（名义上 ISO-8859-1）的取舍：
     * 纯 ASCII 两种解法一致；含高位字节时，中文压制工具实际写的是 GBK
     * ——能被 GBK 严格解掉就用 GBK，否则退回 ISO-8859-1
     * （西欧语言的重音字符走这条，如 café 的 0xE9）。
     */
    fun id3Latin1(bytes: ByteArray): String {
        if (bytes.all { (it.toInt() and 0xFF) < 0x80 }) {
            return String(bytes, Charsets.ISO_8859_1)
        }
        Gbk.decodeStrict(bytes)?.let { return it }
        return String(bytes, Charsets.ISO_8859_1)
    }
}