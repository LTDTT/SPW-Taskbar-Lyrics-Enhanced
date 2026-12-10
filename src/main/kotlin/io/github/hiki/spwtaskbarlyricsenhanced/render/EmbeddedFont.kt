package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Font

/**
 * 插件内置的 MiSans VF（可变字体）。
 *
 * ## 为什么内置
 *
 * 插件的排版参数（字号档位、行高、字重、描边补偿、逐字扫描的墨迹宽度）都是按
 * MiSans VF 调校的；用系统里随意一种字体，观感会和设计不一致。内置后默认就是
 * 设计时的字体，换机器、没装字体也不会变。
 *
 * ## 许可
 *
 * MiSans 采用小米的《MiSans 字体知识产权许可协议》：允许**嵌入式使用**
 * （官方 FAQ：「是否可以用作嵌入式字体？可以。但您应在软件中特别注明使用了
 * MiSans 字体。」），禁止单独再分发字体文件。本插件把字体文件打在插件包内
 * 作为嵌入式资源，并在 `THIRD-PARTY-NOTICES.md`、README 与设置说明中注明
 * 使用了 MiSans；字体文件未做任何修改。
 *
 * 可变字体在 Java2D 里按默认实例（Regular）使用；`deriveFont(Font.BOLD)`
 * 会得到加粗实例。
 */
object EmbeddedFont {

    private const val RESOURCE = "/fonts/MiSansVF.ttf"

    /** 设置里代表「内置 MiSans VF」的名字。 */
    const val FAMILY = "MiSans VF"

    @Volatile
    private var base: Font? = null

    @Volatile
    private var loadFailed = false

    /** 是不是内置字体请求（空字符串、内置名、大小写/空格变体都算）。 */
    fun isEmbedded(family: String): Boolean {
        val first = family.split(',').firstOrNull()?.trim()?.trim('"', '\'') ?: ""
        return first.isEmpty() ||
            first.equals(FAMILY, ignoreCase = true) ||
            first.equals("MiSans", ignoreCase = true) ||
            first.equals("MiSansVF", ignoreCase = true) ||
            first.equals("MiSans VF", ignoreCase = true)
    }

    @Volatile
    private var preloadThread: Thread? = null

    /**
     * 后台预加载字体（20MB 可变字体，首次读取 + 解析约一两百毫秒）。
     *
     * 在插件 attach 阶段就开线程加载，和宿主自己的启动过程重叠；渲染线程随后
     * 调 [preload] 时如果已经加载完就直接拿到，缩短"开始播放到歌词出现"的时间。
     */
    fun preloadAsync() {
        synchronized(this) {
            if (preloadThread != null || base != null) return
            preloadThread = Thread({
                runCatching { preload() }
            }, "spw-font-preload").apply {
                isDaemon = true
                start()
            }
        }
    }

    /** 内置字体是否能显示整段文本（false = 需要系统字体兜底，例如韩文）。 */
    fun canDisplay(text: String): Boolean {
        if (text.isEmpty()) return true
        val f = load() ?: return false
        return f.canDisplayUpTo(text) == -1
    }

    /** 能显示指定文本的系统字体（找不到返回 null）。结果按脚本缓存，避免每帧扫描字体列表。 */
    private val fallbackCache = HashMap<String, String?>()

    fun fallbackFamilyFor(text: String): String? {
        if (text.isEmpty()) return null
        val key = scriptKey(text)
        synchronized(fallbackCache) {
            if (fallbackCache.containsKey(key)) return fallbackCache[key]
        }
        // 先试常见多文种字体，再扫描系统字体列表
        val candidates = listOf(
            "Malgun Gothic", "Noto Sans KR", "Noto Sans CJK KR",
            "Microsoft YaHei", "Segoe UI", "Arial"
        )
        var found: String? = null
        for (name in candidates) {
            val f = runCatching { javax.swing.UIManager.getFont("Label.font") }.getOrNull()
            val test = runCatching { java.awt.Font(name, java.awt.Font.PLAIN, 16) }.getOrNull() ?: continue
            if (test.canDisplayUpTo(text) == -1) { found = name; break }
        }
        if (found == null) {
            val env = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
            for (name in env.availableFontFamilyNames) {
                val test = runCatching { java.awt.Font(name, java.awt.Font.PLAIN, 16) }.getOrNull()
                    ?: continue
                if (test.canDisplayUpTo(text) == -1) { found = name; break }
            }
        }
        synchronized(fallbackCache) { fallbackCache[key] = found }
        return found
    }

    /** 采样文本所属脚本块（用于缓存回退字体）。 */
    private fun scriptKey(text: String): String = when {
        text.any { it.code in 0xAC00..0xD7A3 || it.code in 0x1100..0x11FF } -> "hangul"
        text.any { it.code in 0x0400..0x04FF } -> "cyrillic"
        text.any { it.code in 0x0E00..0x0E7F } -> "thai"
        text.any { it.code in 0x0900..0x0DFF } -> "indic"
        else -> "other"
    }

    /** 供测试/诊断：字体是否成功加载。 */
    val loaded: Boolean
        get() = load() != null

    /** 实际家族名（加载失败时为回退名）。 */
    val familyName: String
        get() = load()?.family ?: Font.SANS_SERIF

    fun derive(sizePx: Float, bold: Boolean): Font {
        val b = load()
        if (b == null) {
            return Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, sizePx.toInt())
        }
        return b.deriveFont(if (bold) Font.BOLD else Font.PLAIN, sizePx)
    }

    /** 提前加载（20MB 字体解析一次要一点时间，别卡在第一帧中间）。 */
    fun preload() {
        load()
    }

    private fun load(): Font? {
        base?.let { return it }
        if (loadFailed) return null
        synchronized(this) {
            base?.let { return it }
            if (loadFailed) return null
            base = runCatching {
                EmbeddedFont::class.java.getResourceAsStream(RESOURCE)?.use { stream ->
                    Font.createFont(Font.TRUETYPE_FONT, stream)
                }
            }.getOrNull()
            if (base == null) {
                loadFailed = true
            }
            return base
        }
    }
}
