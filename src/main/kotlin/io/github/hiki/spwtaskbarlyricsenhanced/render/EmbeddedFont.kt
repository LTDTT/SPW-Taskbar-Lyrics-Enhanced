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

    /** 内置字体缺字判断缓存：同一行文本每帧都会问一次，避免反复扫描字形表。 */
    private val canDisplayCache = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>) =
            size > 256
    }

    /** 内置字体是否能显示整段文本（false = 需要系统字体兜底，例如韩文）。 */
    fun canDisplay(text: String): Boolean {
        if (text.isEmpty()) return true
        synchronized(canDisplayCache) {
            canDisplayCache[text]?.let { return it }
        }
        val f = load() ?: return false
        val ok = f.canDisplayUpTo(text) == -1
        synchronized(canDisplayCache) { canDisplayCache[text] = ok }
        return ok
    }

    /** 文本片段 → 系统字体族名（含负结果），LRU 缓存避免每帧扫描字体。 */
    private val fallbackCache = object : LinkedHashMap<String, String?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>) =
            size > 256
    }
    private val systemFaces by lazy {
        runCatching {
            java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().allFonts.toList()
        }.getOrDefault(emptyList())
    }
    private val fileFaces = HashMap<java.nio.file.Path, List<java.awt.Font>>()
    /** 采样文本所属脚本块（用于缩小回退字体缓存键的范围）。 */
    private fun scriptKey(text: String): String = when {
        text.any { it.code in 0x3040..0x30FF } -> "japanese"
        text.any { it.code in 0xAC00..0xD7A3 || it.code in 0x1100..0x11FF } -> "hangul"
        text.any { it.code in 0x0400..0x04FF } -> "cyrillic"
        text.any { it.code in 0x0E00..0x0E7F } -> "thai"
        text.any { it.code in 0x0900..0x0DFF } -> "indic"
        text.any { it.code in 0x3400..0x4DBF || it.code in 0x4E00..0x9FFF || it.code in 0xF900..0xFAFF } -> "cjk"
        else -> "other"
    }

    /** 内置字体缺的字形（去重排序）；只有这些字形需要系统字体。 */
    private fun missingChars(text: String): String =
        text.asSequence().filter { !canDisplay(it.toString()) }.distinct().sorted().joinToString("")

    /**
     * 回退字体缓存键：脚本块 + 缺字集合。
     *
     * 不能只用脚本块：`other` 里既有 ♪/♡ 这类符号，也有 emoji 等；曾经用 "other"
     * 缓存过 ♪ 的回退字体后，后面 emoji 行也复用同一字体 → 缺字（方框）。
     * 也不能只用完整文本：歌词每行都不同，会每次都扫字体表。
     */
    internal fun fallbackCacheKey(text: String): String = scriptKey(text) + "|" + missingChars(text)

    /** 已扫描过字体目录、且没有可用字体的「缓存键」：避免重复扫盘。 */
    private val fileScanDone = HashSet<String>()

    /** 按「脚本块 + 缺字集合」缓存回退字体（含负结果）。 */
    private val keyFallback = HashMap<String, String?>()

    /**
     * 缓存的回退字体族是否真的覆盖当前整段文本（同键不同文本的兜底校验）。
     *
     * 优先用已经加载/注册的 face 来查（字体文件里加载、没注册进 AWT 的家族不能靠
     * `Font(family, …)` 重新解析，否则会误判为不覆盖、每帧重扫字体目录）。
     */
    private fun familyCovers(family: String, text: String): Boolean {
        val face = systemFaces.firstOrNull { it.family == family }
            ?: fileFaces.values.asSequence().flatten().firstOrNull { it.family == family }
            ?: return false
        return face.canDisplayUpTo(text) == -1
    }

    /** 能显示指定文本的物理字体族名（找不到返回 null）。 */
    fun fallbackFamilyFor(text: String): String? {
        if (text.isEmpty()) return null
        synchronized(fallbackCache) {
            if (fallbackCache.containsKey(text)) return fallbackCache[text]
        }
        val key = fallbackCacheKey(text)
        val (cached, hit) = synchronized(keyFallback) {
            if (keyFallback.containsKey(key)) true to keyFallback[key] else false to null
        }
        if (cached) {
            if (hit == null || familyCovers(hit, text)) {
                synchronized(fallbackCache) { fallbackCache[text] = hit }
                return hit
            }
            // 同一个「脚本块 + 缺字集合」下另一段文字覆盖不到：重新找
        }
        // 1) AWT 已注册字体（多数系统字体）
        var family = systemFaces.firstOrNull { it.canDisplayUpTo(text) == -1 }?.family
        // 2) AWT 看不到的字体文件（GDI 家族/字体子集）：扫描字体目录
        if (family == null) {
            family = scanFontFiles(text, key)
        }
        synchronized(keyFallback) { keyFallback[key] = family }
        synchronized(fallbackCache) { fallbackCache[text] = family }
        return family
    }

    private fun scanFontFiles(text: String, cacheKey: String): String? {
        synchronized(fileScanDone) {
            // 同一个缓存键已经扫过且没找到：不再重复扫盘
            if (cacheKey in fileScanDone) return null
        }
        val dirs = listOfNotNull(
            runCatching { java.nio.file.Path.of(System.getenv("WINDIR") ?: "C:\\Windows", "Fonts") }
                .getOrNull(),
            System.getenv("LOCALAPPDATA")?.let {
                runCatching {
                    java.nio.file.Path.of(it, "Microsoft", "Windows", "Fonts")
                }.getOrNull()
            }
        )
        val hints = listOf("malgun", "gulim", "batang", "noto", "unifont", "arial", "segoe")
        for (dir in dirs) {
            val files = runCatching {
                java.nio.file.Files.list(dir).use { s ->
                    s.filter { p ->
                        val n = p.fileName.toString().lowercase()
                        n.endsWith(".ttf") || n.endsWith(".ttc") || n.endsWith(".otf")
                    }.toList()
                }
            }.getOrDefault(emptyList())
            val ordered = files.sortedBy { f ->
                val n = f.fileName.toString().lowercase()
                hints.indexOfFirst { n.startsWith(it) }.let { if (it < 0) hints.size else it }
            }.take(80)
            for (f in ordered) {
                val faces = fileFaces.getOrPut(f) {
                    runCatching {
                        java.awt.Font.createFonts(f.toFile()).toList()
                    }.getOrDefault(emptyList())
                }
                faces.firstOrNull { it.canDisplayUpTo(text) == -1 }?.let { return it.family }
            }
        }
        synchronized(fileScanDone) { fileScanDone.add(cacheKey) }
        return null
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
