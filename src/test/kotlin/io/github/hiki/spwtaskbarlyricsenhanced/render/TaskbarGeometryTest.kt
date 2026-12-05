package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 任务栏方向/厚度判定。
 *
 * 背景：把任务栏拖到屏幕左侧或右侧是 Windows 的常规操作，而本插件的几何模型
 * 是按水平任务栏写的。最糟的不是"不支持"，而是**算出一个荒谬的窗口**：
 * 纵向任务栏的高度等于整屏高度，按 `高度/48` 算缩放会得到 20 倍以上，
 * 于是窗口和任务栏一样长、字号放大二十倍。
 */
class TaskbarGeometryTest {

    @Test
    fun `horizontal taskbar is recognised`() {
        // 常见：1920x48、2560x40（小任务栏）、3840x72（175% 缩放）
        assertEquals(TaskbarOrientation.HORIZONTAL, TaskbarGeometry.orientation(1920, 48))
        assertEquals(TaskbarOrientation.HORIZONTAL, TaskbarGeometry.orientation(2560, 40))
        assertEquals(TaskbarOrientation.HORIZONTAL, TaskbarGeometry.orientation(3840, 72))
    }

    @Test
    fun `vertical taskbar is recognised`() {
        // 任务栏在左侧/右侧：宽度是厚度，高度是整屏
        assertEquals(TaskbarOrientation.VERTICAL, TaskbarGeometry.orientation(48, 1080))
        assertEquals(TaskbarOrientation.VERTICAL, TaskbarGeometry.orientation(62, 1440))
    }

    @Test
    fun `thickness is the short side`() {
        assertEquals(48, TaskbarGeometry.thicknessPx(1920, 48))
        assertEquals(48, TaskbarGeometry.thicknessPx(48, 1080))
        // 正方形（极不可能）按水平处理，厚度取边长
        assertEquals(40, TaskbarGeometry.thicknessPx(40, 40))
    }

    @Test
    fun `scale is based on thickness not height`() {
        // 水平 48 厚 = 1.0 倍；96 厚 = 2.0 倍
        assertEquals(1.0, TaskbarGeometry.scale(1920, 48))
        assertEquals(2.0, TaskbarGeometry.scale(3840, 96))

        // 纵向 48 宽、1080 高：必须还是 1.0，而不是 22.5
        assertEquals(1.0, TaskbarGeometry.scale(48, 1080))
        // 纵向 60 宽 = 1.25 倍，同样不受高度影响
        assertEquals(1.25, TaskbarGeometry.scale(60, 1440))
    }

    @Test
    fun `scale never goes below a floor`() {
        // 极小的厚度（截图工具类的迷你任务栏）也不能把字号压到 0
        assertEquals(0.5, TaskbarGeometry.scale(1920, 2))
    }

    @Test
    fun `degenerate thickness is rejected`() {
        assertFalse(TaskbarGeometry.isUsableThickness(1920, 0))
        assertFalse(TaskbarGeometry.isUsableThickness(1920, 4))
        assertFalse(TaskbarGeometry.isUsableThickness(1920, 400))  // 拿错了窗口
        assertTrue(TaskbarGeometry.isUsableThickness(1920, 48))
        assertTrue(TaskbarGeometry.isUsableThickness(1920, 96))
    }

    @Test
    fun `both orientations are supported as long as thickness is sane`() {
        assertTrue(TaskbarGeometry.isSupported(1920, 48))
        assertTrue(TaskbarGeometry.isSupported(3840, 96))

        // 纵向任务栏自 v1.4.0 起支持（整幅旋转 90°）
        assertTrue(TaskbarGeometry.isSupported(48, 1080))
        assertTrue(TaskbarGeometry.isSupported(62, 1440))

        // 只有厚度异常才拒绝
        assertFalse(TaskbarGeometry.isSupported(1920, 2))
        assertFalse(TaskbarGeometry.isSupported(400, 1080))
    }

    @Test
    fun `reading direction maps to rotation direction`() {
        assertTrue(TaskbarGeometry.clockwiseFor(VerticalTextDirection.TOP_TO_BOTTOM))
        assertFalse(TaskbarGeometry.clockwiseFor(VerticalTextDirection.BOTTOM_TO_TOP))
    }
}
