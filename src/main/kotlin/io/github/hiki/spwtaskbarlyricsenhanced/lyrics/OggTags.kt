package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64

/**
 * Ogg 容器（**Vorbis / Opus**）里的歌词与封面。
 *
 * Ogg 是分页的：每页 27 字节头 + 段表 + 数据；逻辑包按段表 lacing 值拼接
 * （255 表示"未完"，<255 表示包结束）。注释头有两种形态：
 *
 * - Vorbis：第二个包以 `\x03vorbis` 开头；
 * - Opus：第二个包以 `OpusTags` 开头。
 *
 * 之后的字节就是**标准 Vorbis Comment**，与 FLAC 里那块完全一样，直接复用
 * [EmbeddedLyrics.parseVorbisComment] / [EmbeddedLyrics.pickLyric]。
 *
 * 封面在 Ogg 里有两种写法（都在注释里）：
 * - `METADATA_BLOCK_PICTURE`：base64 的 **FLAC PICTURE 块**（规范写法）；
 * - `COVERART`：base64 的原始图片字节（旧写法）。
 */
internal object OggTags {

    /** 只扫这么大：注释头按规范总在文件最前面，避免为坏文件读整首。 */
    private const val MAX_SCAN_BYTES = 2 * 1024 * 1024

    fun lyrics(file: File): String? {
        val comment = commentBody(file) ?: return null
        return EmbeddedLyrics.pickLyric(EmbeddedLyrics.parseVorbisComment(comment))
    }

    fun cover(file: File): ByteArray? {
        val comment = commentBody(file) ?: return null
        val tags = EmbeddedLyrics.parseVorbisComment(comment)

        tags["METADATA_BLOCK_PICTURE"]?.firstOrNull()?.let { encoded ->
            val block = decodeBase64(encoded) ?: return@let
            CoverArt.parseFlacPicture(block)?.let { return it }
        }
        tags["COVERART"]?.firstOrNull()?.let { encoded ->
            decodeBase64(encoded)?.let { return it }
        }
        return null
    }

    private fun decodeBase64(text: String): ByteArray? = try {
        Base64.getMimeDecoder().decode(text.trim())
    } catch (_: Throwable) {
        null
    }

    /** 返回注释包的**体**（已剥掉 `\x03vorbis` / `OpusTags` 前缀）。 */
    private fun commentBody(file: File): ByteArray? {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                var pos = 0L
                var consumed = 0L
                var packet = ByteArrayOutputStream(4096)
                var pages = 0

                while (pos + 27 <= length && consumed < MAX_SCAN_BYTES && pages++ < 64) {
                    raf.seek(pos)
                    val header = ByteArray(27)
                    if (!readFully(raf, header)) return null
                    if (String(header, 0, 4, Charsets.ISO_8859_1) != "OggS") return null

                    val segmentCount = header[26].toInt() and 0xFF
                    val table = ByteArray(segmentCount)
                    if (!readFully(raf, table)) return null

                    var bodyLength = 0
                    for (b in table) bodyLength += b.toInt() and 0xFF
                    val body = ByteArray(bodyLength)
                    if (!readFully(raf, body)) return null

                    pos += 27 + segmentCount + bodyLength
                    consumed += 27 + segmentCount + bodyLength

                    var offset = 0
                    for (b in table) {
                        val n = b.toInt() and 0xFF
                        packet.write(body, offset, n)
                        offset += n
                        if (n < 255) {
                            // 一个完整包
                            val bytes = packet.toByteArray()
                            packet = ByteArrayOutputStream(4096)
                            when {
                                bytes.size >= 8 &&
                                    String(bytes, 0, 8, Charsets.ISO_8859_1) == "OpusTags" ->
                                    return bytes.copyOfRange(8, bytes.size)

                                bytes.size >= 7 && bytes[0] == 3.toByte() &&
                                    String(bytes, 1, 6, Charsets.ISO_8859_1) == "vorbis" ->
                                    return bytes.copyOfRange(7, bytes.size)
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // 坏文件/截断：静默降级
        }
        return null
    }

    private fun readFully(raf: RandomAccessFile, buffer: ByteArray): Boolean = try {
        raf.readFully(buffer)
        true
    } catch (_: Throwable) {
        false
    }
}
