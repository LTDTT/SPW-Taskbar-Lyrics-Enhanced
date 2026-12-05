package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * 纵向任务栏用的整幅位图旋转。
 *
 * 这里最容易错的是**索引映射**（画布 长×厚 → 窗口 厚×长），
 * 所以用 2×3 这种一眼能算出结果的尺寸，逐像素核对两个方向。
 */
class BitmapRotationTest {

    /** 2 宽 3 高：值为 (y*10 + x)，便于肉眼核对。 */
    private val width = 2
    private val height = 3
    private val src = IntArray(width * height) { idx ->
        val y = idx / width
        val x = idx % width
        y * 10 + x
    }

    private fun dump(px: IntArray, w: Int, h: Int): String = buildString {
        for (y in 0 until h) {
            for (x in 0 until w) {
                append(px[y * w + x]).append(' ')
            }
            append('\n')
        }
    }

    @Test
    fun `clockwise rotation maps correctly`() {
        val dst = IntArray(width * height)
        BitmapRotation.rotateInto(src, width, height, dst, clockwise = true)

        // 源：
        //   0 1
        //  10 11
        //  20 21
        // 顺时针（目标 3 宽 2 行，行宽 = height = 3）：
        //  20 10 0
        //  21 11 1
        assertEquals(
            "20 10 0 \n21 11 1 \n",
            dump(
                dst,
                BitmapRotation.rotatedWidth(width, height),
                BitmapRotation.rotatedHeight(width, height)
            )
        )
    }

    @Test
    fun `counter clockwise rotation maps correctly`() {
        val dst = IntArray(width * height)
        BitmapRotation.rotateInto(src, width, height, dst, clockwise = false)

        // 逆时针：
        //  1 11 21
        //  0 10 20
        assertEquals(
            "1 11 21 \n0 10 20 \n",
            dump(
                dst,
                BitmapRotation.rotatedWidth(width, height),
                BitmapRotation.rotatedHeight(width, height)
            )
        )
    }

    @Test
    fun `rotated dimensions are swapped`() {
        assertEquals(3, BitmapRotation.rotatedWidth(2, 3))
        assertEquals(2, BitmapRotation.rotatedHeight(2, 3))
    }

    @Test
    fun `rotation is a bijection`() {
        val w = 7
        val h = 5
        val source = IntArray(w * h) { it }
        val expected = source.toList().sorted()
        for (clockwise in listOf(true, false)) {
            val dst = IntArray(w * h)
            BitmapRotation.rotateInto(source, w, h, dst, clockwise)
            assertEquals(expected, dst.toList().sorted(), "顺时针=$clockwise 时像素必须一一对应")
        }
    }

    @Test
    fun `invalid sizes are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            BitmapRotation.rotateInto(IntArray(1), 0, 1, IntArray(1), true)
        }
        assertFailsWith<IllegalArgumentException> {
            BitmapRotation.rotateInto(IntArray(2), 3, 1, IntArray(3), true)
        }
        assertFailsWith<IllegalArgumentException> {
            BitmapRotation.rotateInto(IntArray(3), 3, 1, IntArray(2), true)
        }
    }
}
