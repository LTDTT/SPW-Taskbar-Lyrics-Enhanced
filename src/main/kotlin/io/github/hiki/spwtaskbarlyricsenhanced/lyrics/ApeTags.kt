package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.io.RandomAccessFile

/**
 * APEv2 标签（**Monkey's Audio `.ape`** 与 **WavPack `.wv`** 常用）。
 *
 * 结构：文件尾部是 32 字节 footer（也可能在头部再带一份 header）：
 *
 * ```
 * "APETAGEX"(8)  version(4)  tagSize(4)  itemCount(4)  flags(4)  reserved(8)
 * ```
 *
 * `tagSize` 含 items + footer（不含 header）；flags 的 bit31 表示"有 header"。
 * 每个 item：`valueSize(4)  flags(4)  key(ASCII, 以 NUL 结尾)  value(valueSize)`。
 *
 * 歌词键一般为 `LYRICS` / `UNSYNCEDLYRICS`；封面键为 `Cover Art (Front)`，
 * 它的值是 `文件名 + NUL + 图片字节`。
 */
internal object ApeTags {

    private const val MAX_TAG_BYTES = 16 * 1024 * 1024

    private val LYRIC_KEYS = listOf("LYRICS", "UNSYNCEDLYRICS", "LYRIC", "UNSYNCED LYRICS")

    private class Item(val value: ByteArray)

    fun lyrics(file: File): String? {
        val items = items(file) ?: return null
        for (key in LYRIC_KEYS) {
            val item = items[key] ?: continue
            val text = decodeText(item.value).trim()
            if (text.isNotEmpty()) return text
        }
        return null
    }

    fun cover(file: File): ByteArray? {
        val items = items(file) ?: return null
        val item = items["COVER ART (FRONT)"] ?: items["COVER ART (BACK)"] ?: return null
        val value = item.value
        // 值的前面是文件名，以 NUL 结尾
        val nul = value.indexOfFirst { it.toInt() == 0 }
        if (nul < 0 || nul + 1 >= value.size) return value.takeIf { it.isNotEmpty() }
        return value.copyOfRange(nul + 1, value.size)
    }

    private fun decodeText(bytes: ByteArray): String {
        // APEv2 文本项按 UTF-8 存；少数老工具写 GBK，交给统一兜底
        return TextDecode.bestEffort(bytes)
    }

    private fun items(file: File): Map<String, Item>? {
        if (file.length() < 32) return null
        try {
            RandomAccessFile(file, "r").use { raf ->
                val footer = ByteArray(32)
                raf.seek(file.length() - 32)
                if (!readFully(raf, footer)) return null
                if (String(footer, 0, 8, Charsets.ISO_8859_1) != "APETAGEX") return null

                val tagSize = readLe32(footer, 12)
                if (tagSize <= 32 || tagSize > MAX_TAG_BYTES || tagSize > file.length()) return null
                val itemCount = readLe32(footer, 16)
                if (itemCount <= 0 || itemCount > 4096) return null

                val start = file.length() - tagSize
                if (start < 0) return null
                val data = ByteArray((tagSize - 32).toInt())
                raf.seek(start)
                if (!readFully(raf, data)) return null

                val out = HashMap<String, Item>(itemCount)
                var off = 0
                repeat(itemCount) {
                    if (off + 8 > data.size) return out
                    val valueSize = readLe32(data, off)
                    off += 8 // valueSize + flags
                    if (valueSize < 0 || valueSize > data.size) return out
                    val keyEnd = indexOfNul(data, off)
                    if (keyEnd < 0) return out
                    val key = String(data, off, keyEnd - off, Charsets.ISO_8859_1).uppercase()
                    off = keyEnd + 1
                    if (off + valueSize > data.size) return out
                    out[key] = Item(data.copyOfRange(off, off + valueSize))
                    off += valueSize
                }
                return out
            }
        } catch (_: Throwable) {
            return null
        }
    }

    private fun indexOfNul(data: ByteArray, from: Int): Int {
        var i = from
        while (i < data.size) {
            if (data[i].toInt() == 0) return i
            i++
        }
        return -1
    }

    private fun readLe32(data: ByteArray, at: Int): Int {
        if (at + 4 > data.size) return 0
        return (data[at].toInt() and 0xFF) or
            ((data[at + 1].toInt() and 0xFF) shl 8) or
            ((data[at + 2].toInt() and 0xFF) shl 16) or
            ((data[at + 3].toInt() and 0xFF) shl 24)
    }

    private fun readFully(raf: RandomAccessFile, buffer: ByteArray): Boolean = try {
        raf.readFully(buffer)
        true
    } catch (_: Throwable) {
        false
    }
}
