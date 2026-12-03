package io.github.hiki.spwtaskbarlyricsenhanced

import com.sun.jna.ptr.IntByReference

/**
 * Windows 无障碍设置：系统「显示动画」开关（减少动效）。
 *
 * 为什么值得读：前庭功能障碍 / 晕动症用户会在系统里关掉动画，好的应用应当尊重它。
 * 我们这边对应的就是三处持续动效——显示/隐藏淡入淡出、换行滚动、入场淡入。
 * 关掉之后一律**瞬切**：内容照常更新，只是不再有过渡。
 *
 * 读取的是 `SPI_GETCLIENTAREAANIMATION`（"在 Windows 中显示动画"），
 * 而不是 `SPI_GETHIGHCONTRAST`：高对比度模式要的是配色，不是去掉动效。
 */
object WindowsA11y {

    /** `SPI_GETCLIENTAREAANIMATION`：返回值 0 表示用户关闭了动画。 */
    private const val SPI_GETCLIENTAREAANIMATION = 0x1042

    /** 系统设置不会一帧一变；缓存 5 秒，避免每次读设置都进一次 user32。 */
    private const val CACHE_MS = 5_000L

    @Volatile private var cached = false
    @Volatile private var cachedAtMs = 0L

    /**
     * 用户是否要求「减少动效」。
     *
     * 读不到（非 Windows、JNA 未加载）时返回 false —— 保持默认动画，
     * 不能因为一次探测失败就把所有人的动效关掉。
     */
    fun reduceMotion(): Boolean {
        val now = System.currentTimeMillis()
        if (cachedAtMs != 0L && now - cachedAtMs < CACHE_MS) {
            return cached
        }
        cachedAtMs = now
        cached = query()
        return cached
    }

    private fun query(): Boolean = try {
        val user32 = io.github.hiki.spwtaskbarlyricsenhanced.render.Win32.U
        if (user32 == null) {
            false
        } else {
            val enabled = IntByReference(1)
            val ok = user32.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, enabled, 0)
            // 只有调用成功、且系统明确说"动画关闭"时才认为是减少动效
            ok && enabled.value == 0
        }
    } catch (_: Throwable) {
        false
    }

    /** 测试用：写入缓存值，避免测试真的改系统设置。 */
    internal fun overrideForTest(value: Boolean) {
        cached = value
        cachedAtMs = System.currentTimeMillis()
    }
}
