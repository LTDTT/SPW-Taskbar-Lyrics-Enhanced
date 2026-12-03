package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 采集源的启停状态机回归。
 *
 * 曾经的 bug：`stop()` 只把 `process` 置空，没有复位 `available`/`started`，
 * 而 `VizLevels` 是跨启停留存的单例——于是「重启任务栏歌词」「还原默认设置」
 * 或停用再启用插件之后，`ensureStarted()` 直接返回、`available` 仍为 true，
 * 既不重连也不回落模拟律动，**频谱永久是一条零线**，只能重启播放器。
 */
class RealSpectrumSourceStateTest {

    @Test
    fun `stop leaves the source restartable instead of permanently dead`() {
        val src = RealSpectrumSource()
        assertTrue(src.available, "初始状态应可用（尝试连接）")

        src.stop()
        assertTrue(src.available, "stop() 之后必须回到可重新启动的状态")

        // 重复 stop 必须幂等（插件可能反复停用）
        src.stop()
        assertTrue(src.available)
    }
}
