package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * 测试用的「带内嵌封面的最小 MP3」。
 *
 * 封面链路（`CoverArt.forSong`）只认**音频文件里的内嵌图**，直接喂 PNG 文件
 * 会在 `readEmbeddedPicture` 那里按扩展名返回 null。所以要造一个 ID3v2.3 +
 * APIC 的最小结构，让测试走真实的解析路径。
 */
internal object CoverTestFiles {

    /** 生成 [size]×[size] 的渐变 PNG 字节。 */
    fun png(size: Int): ByteArray {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        for (y in 0 until size) {
            for (x in 0 until size) {
                g.color = Color(x * 255 / size, y * 255 / size, 128, 255)
                g.fillRect(x, y, 1, 1)
            }
        }
        g.dispose()
        val bos = ByteArrayOutputStream()
        ImageIO.write(img, "png", bos)
        return bos.toByteArray()
    }

    /**
     * ID3v2.3 标签 + 单个 APIC 帧：
     * `编码(1) + "image/png"\0 + 图片类型(1) + 描述\0 + PNG 字节`。
     */
    fun mp3WithCover(png: ByteArray): ByteArray {
        val mime = "image/png".toByteArray(Charsets.ISO_8859_1)
        val payload = ByteArray(1 + mime.size + 1 + 1 + 1 + png.size)
        var p = 0
        payload[p++] = 0                      // ISO-8859-1
        mime.copyInto(payload, p); p += mime.size
        payload[p++] = 0                      // MIME 结尾
        payload[p++] = 3                      // 封面类型：front cover
        payload[p++] = 0                      // 空描述
        png.copyInto(payload, p)

        val body = ByteArray(10 + payload.size)
        "APIC".toByteArray(Charsets.ISO_8859_1).copyInto(body, 0)
        val fs = payload.size                 // v2.3 帧长：普通大端
        body[4] = (fs ushr 24).toByte()
        body[5] = (fs ushr 16).toByte()
        body[6] = (fs ushr 8).toByte()
        body[7] = fs.toByte()
        body[8] = 0
        body[9] = 0
        payload.copyInto(body, 10)

        val header = ByteArray(10)
        header[0] = 'I'.code.toByte()
        header[1] = 'D'.code.toByte()
        header[2] = '3'.code.toByte()
        header[3] = 3                         // v2.3.0
        header[4] = 0
        header[5] = 0                         // flags
        val n = body.size                     // syncsafe
        header[6] = ((n ushr 21) and 0x7F).toByte()
        header[7] = ((n ushr 14) and 0x7F).toByte()
        header[8] = ((n ushr 7) and 0x7F).toByte()
        header[9] = (n and 0x7F).toByte()
        return header + body
    }
}
