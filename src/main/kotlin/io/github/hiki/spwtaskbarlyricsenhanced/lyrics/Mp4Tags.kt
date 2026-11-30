package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

/**
 * MP4 / M4A 元数据原子遍历（本项目自研，MIT）。
 *
 * 结构：顶层原子 `[size:4][type:4][payload...]`；容器原子（moov / udta / meta /
 * ilst 等）的 payload 里嵌套子原子。特别注意 `meta` 原子在子原子前有 4 字节
 * preface（version+flags），漏掉它会错位读取全部子原子。
 *
 * `©lyr`（歌词）与 `covr`（封面）都遵循 `[size]['data'][类型/语言:8][内容]`
 * 的叶子结构，这里按原子声明的 size 精确切出内容——绝不多读一个字节
 * （多读 = 歌词尾部串进音频垃圾 = 乱码）。
 */
internal object Mp4Tags {

    /** 遍历上限：防畸形 size 造成死循环。 */
    private const val MAX_ATOMS = 4096

    /** 递归深度上限。 */
    private const val MAX_DEPTH = 6

    /** 需要跳过 4 字节 preface 的容器原子。 */
    private val PREFACE = setOf("meta")

    /** 可递归的容器原子。 */
    private val CONTAINERS = setOf("moov", "udta", "meta", "ilst", "trak", "mdia", "minf", "stbl")

    /**
     * 提取叶子原子（`©lyr` / `covr`）的 `data` 内容字节。
     *
     * 优先标准原子遍历（要求 [buf] 起点是原子边界）；失败再做原始标记搜索
     * （供 moov 在文件尾部时的非对齐尾部缓冲使用）。
     */
    fun payload(buf: ByteArray, marker: String): ByteArray? {
        var hit: ByteArray? = null
        walk(buf, 0, buf.size, 0) { type, start, end ->
            if (type == marker) {
                hit = dataContent(buf, start, end)
                true
            } else {
                false
            }
        }
        hit?.let { return it }
        val pos = indexOf(buf, marker)
        if (pos >= 0) return dataContent(buf, pos + 4, minOf(pos + 4 + 8192, buf.size))
        return null
    }

    /** 叶子原子 payload 里是单个 `data` 子原子：[类型/语言:8] 之后是内容。 */
    private fun dataContent(buf: ByteArray, from: Int, to: Int): ByteArray? {
        var found: ByteArray? = null
        walk(buf, from, to, 0) { type, start, end ->
            if (type == "data") {
                val contentStart = start + 8
                if (contentStart <= end) {
                    found = buf.copyOfRange(contentStart, end)
                }
                true
            } else {
                false
            }
        }
        return found
    }

    /** 遍历 [from, to) 内的原子层级；[hit] 返回 true 表示已命中、停止遍历。 */
    private fun walk(buf: ByteArray, from: Int, to: Int, depth: Int, hit: (String, Int, Int) -> Boolean) {
        if (depth > MAX_DEPTH) return
        var pos = from
        var guard = 0
        while (pos + 8 <= to && guard++ < MAX_ATOMS) {
            val size = be32(buf, pos)
            val type = String(buf, pos + 4, 4, Charsets.ISO_8859_1)
            var payloadStart = pos + 8
            val atomEnd: Int = when {
                size == 0 -> to
                size == 1 -> {
                    if (pos + 16 > to) return
                    val big = be64(buf, pos + 8)
                    if (big < 16 || big > Int.MAX_VALUE) return
                    payloadStart = pos + 16
                    minOf(pos.toLong() + big, to.toLong()).toInt()
                }
                size < 0 -> return
                else -> {
                    if (size < 8) return
                    minOf(pos.toLong() + size, to.toLong()).toInt()
                }
            }
            if (type in PREFACE) payloadStart += 4
            if (type in CONTAINERS && payloadStart <= atomEnd) {
                walk(buf, payloadStart, atomEnd, depth + 1, hit)
            }
            if (hit(type, payloadStart, atomEnd)) return
            if (atomEnd <= pos) return
            pos = atomEnd
        }
    }

    private fun indexOf(buf: ByteArray, marker: String): Int {
        val m = marker.toByteArray(Charsets.ISO_8859_1)
        outer@ for (i in 0..buf.size - m.size) {
            for (j in m.indices) if (buf[i + j] != m[j]) continue@outer
            return i
        }
        return -1
    }

    private fun be32(buf: ByteArray, at: Int): Int =
        ((buf[at].toInt() and 0xFF) shl 24) or ((buf[at + 1].toInt() and 0xFF) shl 16) or
            ((buf[at + 2].toInt() and 0xFF) shl 8) or (buf[at + 3].toInt() and 0xFF)

    private fun be64(buf: ByteArray, at: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (buf[at + i].toLong() and 0xFF)
        return v
    }
}