package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.max
import kotlin.math.min

/**
 * 封面「莫奈取色」：从封面提取主色相，派生一组和谐的动态色（灵感来自
 * Material You / 灵动词岛的封面取色思路，算法独立实现）。
 *
 * - [Tones.accent]：高亮强调色（频谱、渐变端点）
 * - [Tones.lyric]：歌词色（亮色，饱和度受限保证可读）
 * - [Tones.deep]：深色基调
 * - [Tones.gradient]：渐变莫奈用的多档色阶（亮 → 浓）
 */
object Monet {

    data class Tones(
        val hue: Float,
        val accent: Color,
        val lyric: Color,
        val deep: Color,
        val gradient: List<Color>
    )

    private const val HUE_FAMILIES = 12

    // ── 取色缓存 ─────────────────────────────────────────────────────
    // 取色是**整图逐像素**扫描（512² 封面约 26 万次 getRGB + RGBtoHSB），
    // 每帧重算会让渲染线程直接跪掉。封面实例不变就复用上次结果。
    private var cachedCover: BufferedImage? = null
    private var cachedTones: Tones? = null
    private var cacheValid = false

    /** 从封面取色；无可取色（空白/灰度）返回 null，调用方回退默认配色。 */
    @Synchronized
    fun tones(cover: BufferedImage?): Tones? {
        if (cover == null) return null
        if (cacheValid && cover === cachedCover) return cachedTones
        val computed = computeTones(cover)
        cachedCover = cover
        cachedTones = computed
        cacheValid = true
        return computed
    }

    private fun computeTones(cover: BufferedImage): Tones? {
        val counts = IntArray(HUE_FAMILIES)
        val sums = LongArray(HUE_FAMILIES * 3)
        val hsb = FloatArray(3)
        var neutralCount = 0
        val neutralSum = LongArray(3)
        for (y in 0 until cover.height) {
            for (x in 0 until cover.width) {
                val argb = cover.getRGB(x, y)
                if ((argb ushr 24) < 128) continue
                val r = (argb shr 16) and 0xFF
                val g = (argb shr 8) and 0xFF
                val b = argb and 0xFF
                Color.RGBtoHSB(r, g, b, hsb)
                val sat = hsb[1]
                val bri = hsb[2]
                val nearBlack = bri < 0.08f
                val nearWhite = bri > 0.92f && sat < 0.12f
                if (!nearBlack && !nearWhite) {
                    neutralCount++
                    neutralSum[0] += r; neutralSum[1] += g; neutralSum[2] += b
                }
                if (sat >= 0.12f && !nearBlack && !nearWhite) {
                    val family = ((hsb[0] * HUE_FAMILIES + 0.5f).toInt()) % HUE_FAMILIES
                    counts[family]++
                    sums[family * 3] += r; sums[family * 3 + 1] += g; sums[family * 3 + 2] += b
                }
            }
        }
        var best = -1
        for (i in 0 until HUE_FAMILIES) if (counts[i] > (if (best < 0) 0 else counts[best])) best = i
        val base: Color = if (best >= 0 && counts[best] > 0) {
            val n = counts[best].toLong()
            Color((sums[best * 3] / n).toInt(), (sums[best * 3 + 1] / n).toInt(), (sums[best * 3 + 2] / n).toInt())
        } else if (neutralCount > 0) {
            val n = neutralCount.toLong()
            Color((neutralSum[0] / n).toInt(), (neutralSum[1] / n).toInt(), (neutralSum[2] / n).toInt())
        } else {
            return null
        }
        Color.RGBtoHSB(base.red, base.green, base.blue, hsb)
        val hue = hsb[0]
        val sat = hsb[1]
        if (sat < 0.10f) return null

        val accent = Color.getHSBColor(hue, min(0.55f, max(0.35f, sat)), 1f)
        val lyric = Color.getHSBColor(hue, min(0.42f, sat), 1f)
        val deep = Color.getHSBColor(hue, min(0.65f, max(0.30f, sat)), 0.11f)
        val gradient = listOf(
            Color.getHSBColor(hue, min(0.40f, sat), 1f),
            Color.getHSBColor(hue, min(0.55f, max(0.30f, sat)), 0.95f),
            Color.getHSBColor((hue + 0.045f) % 1f, min(0.62f, max(0.35f, sat)), 0.88f),
            Color.getHSBColor((hue + 0.09f) % 1f, min(0.70f, max(0.40f, sat)), 0.80f)
        )
        return Tones(hue, accent, lyric, deep, gradient)
    }

    /** 渐变端点（两端色），无取色时返回 null。 */
    fun gradientPair(cover: BufferedImage?): IntArray? {
        val t = tones(cover) ?: return null
        return intArrayOf(t.gradient.first().rgb, t.gradient.last().rgb)
    }
}