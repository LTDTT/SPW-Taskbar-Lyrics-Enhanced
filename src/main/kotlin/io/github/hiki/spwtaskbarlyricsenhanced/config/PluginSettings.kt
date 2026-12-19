@file:OptIn(UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.config

import io.github.hiki.spwtaskbarlyricsenhanced.AppLanguage
import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.WindowsA11y
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricSourcePreference
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import io.github.hiki.spwtaskbarlyricsenhanced.render.AnimationFrameRate
import io.github.hiki.spwtaskbarlyricsenhanced.render.CoverSide
import io.github.hiki.spwtaskbarlyricsenhanced.render.ForegroundMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.LineChangeAnimation
import io.github.hiki.spwtaskbarlyricsenhanced.render.RenderSettings
import io.github.hiki.spwtaskbarlyricsenhanced.render.SwipeAnimation
import io.github.hiki.spwtaskbarlyricsenhanced.render.ClickAction
import io.github.hiki.spwtaskbarlyricsenhanced.render.RomajiMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.SecondaryAnchorMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.SecondLineMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.TaskbarAnchor
import io.github.hiki.spwtaskbarlyricsenhanced.render.VizColorMode
import io.github.hiki.spwtaskbarlyricsenhanced.render.VizStyle
import io.github.hiki.spwtaskbarlyricsenhanced.render.VizSlot
import io.github.hiki.spwtaskbarlyricsenhanced.render.TextAlign
import com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi
import com.xuncorp.spw.workshop.api.WorkshopApi
import com.xuncorp.spw.workshop.api.config.ConfigHelper
import io.github.hiki.spwtaskbarlyricsenhanced.Diag
import com.xuncorp.spw.workshop.api.config.ConfigManager
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.function.Consumer

/**
 * 插件设置的读取封装。
 *
 * 设置按六组拆分，每组对应 `preference_config.json` 里的一个配置组、
 * 以及插件数据目录下的一个 json 文件。这样配置界面会有清晰的分节，
 * 也避免把几十个键挤在同一个文件里。
 *
 * 取值用 `ConfigHelper.get(key, default)`：**当键缺失或类型不符时返回默认值**，
 * 所以即使界面把类型写错也不会抛异常，最差是回落成默认值。
 */
class PluginSettings private constructor(private val manager: ConfigManager) {

    private val general: ConfigHelper = manager.getConfig(FILE_GENERAL)
    private val display: ConfigHelper = manager.getConfig(FILE_DISPLAY)
    private val typography: ConfigHelper = manager.getConfig(FILE_TYPOGRAPHY)
    private val appearance: ConfigHelper = manager.getConfig(FILE_APPEARANCE)
    private val cover: ConfigHelper = manager.getConfig(FILE_COVER)
    private val secondary: ConfigHelper = manager.getConfig(FILE_SECONDARY)
    private val viz: ConfigHelper = manager.getConfig(FILE_VIZ)

    /**
     * 更新后校验配置版本，并清掉当前版本已不认识的键。
     *
     * 宿主是文件型配置：插件新版本不再声明的旧键会一直留在 json 里（实测升级后
     * `cover.sizeMode`、`typography.wrapLongLines` 这类已移除功能的键都还在）。
     * 这里在插件启动时对比「上次运行写入的插件版本」，不一致就：
     * 1. 逐个配置文件删掉不在当前 schema 里的键；
     * 2. 写回当前版本号。
     *
     * 直接改文件后立刻 `reload()`，让宿主内存里的副本和磁盘一致——否则宿主在
     * 设置页保存时会用旧副本把删掉的键写回来。
     */
    fun migrateConfigsIfNeeded(currentVersion: String) {
        val stored = storedConfigVersion()
        if (!ConfigMigration.shouldMigrate(stored, currentVersion)) {
            return
        }
        // 降级保护：装回旧版本时配置里可能有新版本的键，不能当未知键删掉
        if (!ConfigMigration.shouldPrune(stored, currentVersion)) {
            Diag.mark("config.downgrade", stored + " > " + currentVersion)
            return
        }
        // v1.13.0 曾误删封面迁移标记：先把被顶到上限的封面值复位，
        // 再走正常清理（否则用户怎么改圆角都看不出变化）
        runCatching {
            val fixed = ConfigMigration.repairCoverAfterBrokenPrune(
                previousVersion = stored,
                size = int(cover, KEY_COVER_SIZE, 80, MIN_COVER_SIZE..MAX_COVER_SIZE),
                corner = int(cover, KEY_COVER_CORNER, 18, 0..MAX_COVER_CORNER),
                defaultSize = 80,
                defaultCorner = 18,
                maxSize = MAX_COVER_SIZE,
                maxCorner = MAX_COVER_CORNER
            )
            if (fixed != null) {
                cover.set(KEY_COVER_SIZE, fixed.first)
                cover.set(KEY_COVER_CORNER, fixed.second)
                cover.save()
                Diag.mark("config.repair.cover", "size=${fixed.first} corner=${fixed.second}")
            }
        }.onFailure {
            Diag.mark("config.repair.cover.fail", it.toString())
        }

        val known = knownConfigKeys()
        val helpers = listOf(general, display, typography, appearance, cover, secondary, viz)
        var prunedFiles = 0
        for (helper in helpers) {
            runCatching {
                val path = helper.getConfigPath()
                if (!Files.exists(path)) return@runCatching
                val text = Files.readString(path, StandardCharsets.UTF_8)
                // 先按改名表把旧键搬到新键，再清理未知键；否则改名后的旧键会被
                // 当成"已移除功能"直接删掉，用户设置就丢了。
                val renamed = ConfigMigration.renameKeys(text, ConfigMigration.RENAMED_KEYS)
                val base = renamed ?: text
                val pruned = ConfigMigration.prune(base, known)
                if (pruned == null && renamed == null) return@runCatching
                val next = pruned ?: base
                // 原子替换：宿主可能与插件同时读写同一批配置；直接截断重写会让
                // 它读到半截 JSON，进而把整组配置当成空的（表现为"这组设置改不动"）。
                val tmp = path.resolveSibling(path.fileName.toString() + ".tmp")
                Files.writeString(
                    tmp, next, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
                )
                try {
                    Files.move(
                        tmp, path,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Throwable) {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
                }
                if (!helper.reload()) {
                    Diag.mark("config.reload.fail", path.fileName.toString())
                }
                prunedFiles++
                Diag.mark("config.prune", path.fileName.toString())
            }.onFailure {
                Diag.mark("config.prune.fail", it.toString())
            }
        }
        runCatching {
            general.set(KEY_CONFIG_VERSION, currentVersion)
            general.save()
            Diag.mark("config.version", (stored.ifEmpty { "<none>" }) + " -> " + currentVersion)
        }.onFailure {
            Diag.mark("config.version.fail", it.toString())
        }
        if (prunedFiles > 0) {
            Diag.mark("config.pruned.files", prunedFiles.toString())
        }
    }

    /**
     * 诊断用：每个配置文件的时间戳 + 插件侧读到的关键值。
     *
     * 用来区分「宿主没写盘」和「插件没重载/没读到」——两类问题在界面上都表现为
     * "设置改了没反应"，但修法完全不同。
     */
    fun configFileDiagnostics(): String = buildString {
        val pairs = listOf(
            "general" to general, "display" to display, "typography" to typography,
            "appearance" to appearance, "cover" to cover, "secondary" to secondary,
            "viz" to viz
        )
        for ((name, helper) in pairs) {
            val path = runCatching { helper.getConfigPath() }.getOrNull()
            val mtime = path?.let {
                runCatching { java.nio.file.Files.getLastModifiedTime(it).toMillis() }
                    .getOrNull()
            }
            appendLine("file $name mtime=$mtime")
        }
        appendLine(
            "read cover.size=" + runCatching { cover.get("cover.size", -1) }.getOrDefault(-1) +
                " cover.cornerRadius=" +
                runCatching { cover.get("cover.cornerRadius", -1) }.getOrDefault(-1) +
                " cover.show=" + runCatching { cover.get("cover.show", true) }.getOrDefault(true)
        )
        appendLine(
            "read appearance.cornerRadius=" +
                runCatching { appearance.get("appearance.cornerRadius", -1) }.getOrDefault(-1) +
                " typography.fontSize=" +
                runCatching { typography.get("typography.fontSize", -1) }.getOrDefault(-1)
        )
    }

    /** 已记录的配置版本；空串表示还没有记录过。 */
    fun storedConfigVersion(): String =
        runCatching { general.get(KEY_CONFIG_VERSION, "") }.getOrDefault("")

    /** 当前版本认识的所有键：schema 里的全部设置 + 插件内部键。 */
    fun knownConfigKeys(): Set<String> {
        val keys = HashSet<String>()
        for ((key, _) in defaultSettingValues()) keys.add(key)
        keys.addAll(INTERNAL_CONFIG_KEYS)
        return keys
    }

    /**
     * 所有数值设置的取值范围，与 `preference_config.json` 的 min/max **逐项一致**。
     *
     * 宿主的 seekbar 是连续浮点，滑一下会得到 13.025173 这种值；它的 JSON schema
     * 里没有 step 字段（官方示例只有 min/max/default_value），改不了它的步进，
     * 所以这里反过来做：值一落盘就把它四舍五入写回自身（见 [snapNumericSettings]），
     * 界面上的数字也就跟着吸附到整数了。
     */
    private val numberKeys: List<NumberKey> by lazy {
        NUMERIC_KEYS.map { (key, range) -> NumberKey(helperOf(key), key, range) }
    }

    /** 任一配置文件的路径（用于定位配置目录，例如主题预设目录）。 */
    internal fun generalConfigPath(): java.nio.file.Path? =
        runCatching { general.getConfigPath() }.getOrNull()

    /** 按 key 的分组前缀找它所在的配置文件（`viz.bars` → viz.json）。 */
    private fun helperOf(key: String): ConfigHelper = when (key.substringBefore('.')) {
        "general" -> general
        "display" -> display
        "typography" -> typography
        "appearance" -> appearance
        "cover" -> cover
        "secondary" -> secondary
        else -> viz
    }

    /** 一次数值键的定义：[helper] 是它所在的分组，[range] 取自配置界面的 min/max。 */
    private class NumberKey(
        val helper: ConfigHelper,
        val key: String,
        val range: IntRange
    )

    /** 插件数据目录（日志等放这里）。六组配置在同一目录，取任意一个都行。 */
    val dataDir: File
        get() {
            // 注意：getConfigPath() 返回 java.nio.file.Path，不是 String；
            // 而且 ConfigHelper 是 Kotlin 接口，必须显式调用方法，不能当属性访问
            val parent = general.getConfigPath().parent
            return parent?.toFile()
                ?: File(System.getProperty("java.io.tmpdir"), "spw-taskbar-lyrics")
        }

    /**
     * 直接从 `typography.json` 读 `bold`。
     *
     * 宿主的 `ConfigHelper.reload()` 不会刷新插件侧实例里的嵌套值：文件已经写成
     * `false`，`get("typography.bold")` 仍返回旧值——表现就是改加粗必须重启客户端
     * （重启时新建的 ConfigManager 在构造阶段重新读文件）。文件本身是实时写盘的，
     * 所以这一个布尔值直接读文件，绕过那层陈旧缓存。
     *
     * 解析失败（文件正在写、格式异常）返回 null，调用方回退到 helper 的旧值；
     * 下一个 250ms 周期会再试一次。
     */
    private fun boldFromDisk(): Boolean? {
        // 只在 typography.json 的 mtime 变了之后才真读文件。
        // 以前每取一次快照就读一遍——而快照在每次配置变更后的
        // 每个渲染线程上都会跑一次（拖动滑块 = 每步 4 次磁盘读）。
        val path = typography.getConfigPath()
        val mtime = try {
            java.nio.file.Files.getLastModifiedTime(path).toMillis()
        } catch (_: Throwable) {
            -1L
        }
        if (mtime <= 0) {
            // 读不到 mtime（文件缺失/被占用）：沿用上一次结果，绝不把错误态缓存进 mtime
            return boldCacheValue
        }
        if (mtime == boldCacheMtime) {
            return boldCacheValue
        }
        val value = try {
            val text = java.nio.file.Files.readString(path)
            BOLD_PATTERN.find(text)?.groupValues?.get(1)?.trim('"')?.toBooleanStrictOrNull()
        } catch (_: Throwable) {
            null
        }
        boldCacheMtime = mtime
        boldCacheValue = value
        return value
    }

    /** [boldFromDisk] 的缓存：文件 mtime + 解析结果（null = 读失败，下次重试）。 */
    @Volatile
    private var boldCacheMtime: Long = -2L
    @Volatile
    private var boldCacheValue: Boolean? = null

    /** 取一份渲染设置快照。每次重绘前取一次，避免绘制中配置变化导致状态撕裂。 */
    fun snapshot(): RenderSettings = RenderSettings(
        // 总开关不再作为设置暴露：不想用时在工坊里停用/卸载插件即可，
        // 再放一个"启用"开关只是多一层容易忘的中间态。恒为 true。
        enabled = true,
        // 显示方式不再作为设置暴露，恒为嵌入任务栏。这里**不读** general.mode：
        // 老配置里存着 floating 的用户升级后也一并回到嵌入，否则界面上没有开关、
        // 行为却还是浮动条，用户没法改回来。
        embed = true,
        anchor = enumOf(general.get(KEY_ANCHOR, DEFAULT_ANCHOR), TaskbarAnchor.CENTER),
        autoHideWhenNoPlayback = general.get(KEY_AUTO_HIDE, true),
        showNoLyricsHint = general.get(KEY_NO_LYRICS_HINT, true),
        clickEnabled = general.get(KEY_CLICK_ENABLED, true),
        gestureEnabled = general.get(KEY_GESTURE_ENABLED, false),
        gestureThresholdPx = int(
            general, KEY_GESTURE_THRESHOLD, 60, MIN_GESTURE_THRESHOLD..MAX_GESTURE_THRESHOLD
        ),
        swipeRight = enumOf(
            general.get(KEY_SWIPE_RIGHT, "previous").replace('-', '_'), ClickAction.PREVIOUS
        ),
        swipeLeft = enumOf(
            general.get(KEY_SWIPE_LEFT, "next").replace('-', '_'), ClickAction.NEXT
        ),
        swipeUp = enumOf(
            general.get(KEY_SWIPE_UP, "next").replace('-', '_'), ClickAction.NEXT
        ),
        swipeDown = enumOf(
            general.get(KEY_SWIPE_DOWN, "previous").replace('-', '_'), ClickAction.PREVIOUS
        ),
        swipeAnimation = enumOf(
            general.get(KEY_SWIPE_ANIMATION, "slide").replace('-', '_'),
            SwipeAnimation.SLIDE
        ),
        clickCover = enumOf(general.get(KEY_CLICK_COVER, "none").replace('-', '_'), ClickAction.NONE),
        clickText = enumOf(general.get(KEY_CLICK_TEXT, "none").replace('-', '_'), ClickAction.NONE),
        clickViz = enumOf(general.get(KEY_CLICK_VIZ, "none").replace('-', '_'), ClickAction.NONE),
        // 歌词来源优先级：同步给 LyricsStore，解析时按它决定先读内嵌还是先读 .lrc
        lyricSourcePreference = enumOf(
            general.get(KEY_LYRIC_SOURCE, "auto").replace("-", "_"),
            LyricSourcePreference.AUTO
        ).also {
            if (LyricsStore.lyricSourcePreference != it) LyricsStore.lyricSourcePreference = it
        },
        language = AppLanguage.of(general.get(KEY_LANGUAGE, "system")),
        // 淡入淡出 / 换行滚动 / 动画帧率不再作为开关暴露给用户，固定用默认值（开 / 自动）。
        // 不删 RenderSettings 里对应的字段：渲染器还按它分支，留常量比散落魔法值清楚。
        // 数值项一律先取整再夹范围：界面写进来可能是 13.025173，
        // 直接用的话字号、圆角、偏移量都会带着一串没意义的小数
        xOffset = int(general, KEY_X_OFFSET, 0, MIN_X_OFFSET..MAX_X_OFFSET),
        yOffset = int(general, KEY_Y_OFFSET, 0, MIN_Y_OFFSET..MAX_Y_OFFSET),

        widthPercent = int(display, KEY_WIDTH_PERCENT, 100, MIN_WIDTH_PERCENT..MAX_WIDTH_PERCENT),
        fixedWidthDp = int(display, KEY_FIXED_WIDTH, 0, 0..MAX_FIXED_WIDTH),
        layoutScalePercent = int(display, KEY_LAYOUT_SCALE, 100, MIN_LAYOUT_SCALE..MAX_LAYOUT_SCALE),
        secondLine = enumOf(display.get(KEY_SECOND_LINE, "auto"), SecondLineMode.AUTO),
        // 动效档位：以前固定 AUTO，现在由用户选（低性能模式还会再封顶 30fps）
        animationFrameRate = AnimationFrameRate.of(display.get(KEY_FRAME_RATE, "auto")),
        lowPerformance = display.get(KEY_LOW_PERF, false),
        // 无障碍：系统里关掉「在 Windows 中显示动画」时，淡入淡出与换行滚动一律瞬切
        animateAutoHide = !WindowsA11y.reduceMotion(),
        animateLineChange = !WindowsA11y.reduceMotion(),
        // 换句动画档位（标准 / 快速 / 关闭）；系统「减少动效」始终优先（瞬切）
        lineChangeAnimation = if (WindowsA11y.reduceMotion()) {
            LineChangeAnimation.OFF
        } else {
            LineChangeAnimation.of(display.get(KEY_LINE_CHANGE_ANIM, "normal"))
        },

        fontFamily = typography.get(KEY_FONT_FAMILY, RenderSettings.DEFAULT_FONT_FAMILY)
            .takeIf { it.isNotBlank() } ?: RenderSettings.DEFAULT_FONT_FAMILY,
        fontSize = int(typography, KEY_FONT_SIZE, 14, MIN_FONT_SIZE..MAX_FONT_SIZE).toFloat(),
        bold = boldFromDisk() ?: typography.get(KEY_BOLD, true),
        // 文字抗锯齿的 gamma 补偿：Java2D 的线性混合比 Chromium 的 gamma 校正偏细，
        // 130 是与 Chromium 实测对齐的值（见 RenderSettings.textGammaPercent 的说明）
        textGammaPercent = int(typography, KEY_TEXT_GAMMA, 130, MIN_TEXT_GAMMA..MAX_TEXT_GAMMA),
        textAlign = enumOf(typography.get(KEY_ALIGN, "left"), TextAlign.LEFT),
        wordScanning = typography.get(KEY_WORD_SCAN, true),
        adaptiveWordTiming = typography.get(KEY_ADAPTIVE_WORD_TIMING, true)
            .also { if (LyricsStore.adaptiveWordTiming != it) LyricsStore.adaptiveWordTiming = it },
        lyricOffsetMs = int(typography, KEY_LYRIC_OFFSET, 0, MIN_LYRIC_OFFSET..MAX_LYRIC_OFFSET),
        wordLeadMs = int(typography, KEY_WORD_LEAD, 0, MIN_WORD_LEAD..MAX_WORD_LEAD),
        romajiMode = enumOf(typography.get(KEY_ROMAJI, "off"), RomajiMode.OFF),
        translationGapPercent = int(
            typography, KEY_TRANSLATION_GAP, 40,
            MIN_TRANSLATION_GAP..MAX_TRANSLATION_GAP
        ),

        foregroundMode = enumOf(appearance.get(KEY_FG_MODE, "system").replace('-', '_'), ForegroundMode.SYSTEM),
        foregroundColor = appearance.get(KEY_FG_COLOR, "#FFFFFF"),
        // 下面这几个默认值必须与 preference_config.json 的 default_value **一致**，
        // 否则用户没打开过配置页时，落到这里的默认值会和界面上显示的不一样：
        // get() 在键不存在时返回这里的默认值，于是"界面上关着、实际开着"。
        // showBackground 原来写的是 true（原版是 false），会凭空多画一个背景胶囊。
        showBackground = appearance.get(KEY_SHOW_BG, false),
        backgroundOpacity = int(appearance, KEY_BG_OPACITY, 55, 0..100),
        backgroundColor = appearance.get(KEY_BG_COLOR, "#121218"),
        showBorder = appearance.get(KEY_SHOW_BORDER, false),
        showTextShadow = appearance.get(KEY_SHADOW, true),
        cornerRadius = int(appearance, KEY_CORNER, 8, 0..MAX_CORNER),
        bgWidthPercent = int(appearance, KEY_BG_WIDTH, 100, MIN_BG_WIDTH..100),
        bgHeightPercent = int(appearance, KEY_BG_HEIGHT, 100, MIN_BG_HEIGHT..MAX_BG_HEIGHT),

        showCover = cover.get(KEY_SHOW_COVER, true),
        coverSizePercent = int(cover, KEY_COVER_SIZE, 80, MIN_COVER_SIZE..MAX_COVER_SIZE),
        coverGap = int(cover, KEY_COVER_GAP, 8, 0..MAX_COVER_GAP),
        coverRadiusPercent = int(cover, KEY_COVER_CORNER, 18, 0..MAX_COVER_CORNER),
        coverSide = enumOf(cover.get(KEY_COVER_SIDE, "left"), CoverSide.LEFT),

        // 副屏组：开关 + 自定义位置/微调。默认值必须与 preference_config.json 一致
        secondaryEnabled = secondary.get(KEY_SECONDARY_ENABLED, true),
        secondaryAnchor = enumOf(secondary.get(KEY_SECONDARY_ANCHOR, "follow"), SecondaryAnchorMode.FOLLOW),
        secondaryXOffset = int(secondary, KEY_SECONDARY_X, 0, MIN_X_OFFSET..MAX_X_OFFSET),
        secondaryYOffset = int(secondary, KEY_SECONDARY_Y, 0, MIN_Y_OFFSET..MAX_Y_OFFSET),
        bgShrink = appearance.get(KEY_BG_SHRINK, true),
        vizLive = viz.get(KEY_VIZ_LIVE, true),
        vizBars = int(viz, KEY_VIZ_BARS, 4, 1..9),
        vizStyle = enumOf(viz.get(KEY_VIZ_STYLE, "bars"), VizStyle.BARS),
        vizBarWidthPercent = int(
            viz, KEY_VIZ_BAR_WIDTH, 100,
            MIN_VIZ_BAR_WIDTH..MAX_VIZ_BAR_WIDTH
        ),
        vizPeakCaps = viz.get(KEY_VIZ_PEAK, true),
        vizGlow = viz.get(KEY_VIZ_GLOW, false),

        // 音频可视化小组件（模拟律动，见 VizSource 的说明）
        vizEnabled = viz.get(KEY_VIZ_ENABLED, false),
        vizSlot = enumOf(
            viz.get(KEY_VIZ_POSITION, "cover-text").replace('-', '_'),
            VizSlot.COVER_TEXT
        ),
        vizSensitivity = int(viz, KEY_VIZ_SENSITIVITY, 100, MIN_VIZ..MAX_VIZ),
        vizSizePercent = int(viz, KEY_VIZ_SIZE, 100, MIN_VIZ..MAX_VIZ),
        vizColorMode = enumOf(viz.get(KEY_VIZ_COLOR_MODE, "theme").replace('-', '_'), VizColorMode.THEME),
        vizColor = viz.get(KEY_VIZ_COLOR, "#4CC2FF")
    )

    /**
     * 把所有数值设置吸附到整数，必要时写回宿主。
     *
     * 宿主的 seekbar 拖出来是浮点（实测存成 `"fontSize": 13.025173`），
     * 界面也就跟着显示一长串没意义的小数。这里在每次配置变更后把它抹平：
     * 先 [round] 再按 min/max 夹一下，写回同一个键。宿主的监听器会收到自己的写入，
     * 但那时值已经是整数了，第二轮直接跳过，不会来回抖。
     *
     * @return 实际写回了几个键（正常是 0：只在用户刚拖过滑块时才不是 0）
     */
    @Volatile
    private var snapping = false

    @Synchronized
    fun snapNumericSettings(): Int {
        // 写回会触发自己的监听器，监听器又会回调到这里（@Synchronized 是可重入的，
        // 挡不住自己）。认出一轮就够：嵌套的那次直接返回，让外层把整轮走完。
        if (snapping) {
            return 0
        }
        snapping = true
        var written = 0
        try {
            for (key in numberKeys) {
                if (snap(key)) {
                    written++
                }
            }
        } finally {
            snapping = false
        }
        return written
    }


    /** 吸附单个键；返回是否发生了写入。 */
    private fun snap(key: NumberKey): Boolean {        // NaN 当哨兵：键不存在、或值的类型不是数字时 get 都会返回这个默认值，
        // 两种情况都不能写——写了等于凭空造出一个键
        // 滑块的拖动值是连续浮点（13.025173），落盘前收成整数；
        // 字符串形态是列表/输入框时期存过的旧值，一并转回数字（滑块只认数字）。
        // 已经是整数的数字值不动：写回会再触发监听，形成死循环。
        val raw = key.helper.get(key.key, Float.NaN)
        if (!raw.isNaN()) {
            val normalized = normalizeSliderValue(raw, key.range)
            if (normalized != raw) {
                Diag.mark("cfg.fraction", key.key + "=" + raw + " -> " + normalized)
            }
            val snapped = snapValue(normalized, key.range) ?: return false
            writeNumber(key.helper, key.key, snapped)
            return true
        }
        // 字符串形态：1.5.18 控件时期存过的旧值，转回数字（滑块只认数字）
        val text = key.helper.get(key.key, "")
        val parsed = text?.toFloatOrNull() ?: return false
        val normalized = normalizeSliderValue(parsed, key.range)
        val snapped = snapValue(normalized, key.range) ?: kotlin.math.round(normalized).toInt()
        writeNumber(key.helper, key.key, snapped)
        return true
    }

    /**
     * 写回一个整数值。
     *
     * 优先按 **整数** 写，这样界面上显示的是 `130` 而不是 `130.0`；
     * 写完立刻读回来核对——如果宿主从头到尾只认浮点（`get` 会返回默认值），
     * 就退一步按浮点再写一次，保证读到的值一定是对的。
     */
    /** 数值读取容错：字符串与数字两种存法都认（读取必须带类型默认值）。 */
    private fun readNum(helper: ConfigHelper, key: String, default: Float): Float {
        val range = NUMERIC_KEYS.firstOrNull { it.first == key }?.second
        val text = helper.get(key, "")
        val parsed = text?.toFloatOrNull()
        if (parsed != null) {
            return range?.let { normalizeSliderValue(parsed, it) } ?: parsed
        }
        val value = helper.get(key, default)
        return range?.let { normalizeSliderValue(value, it) } ?: value
    }

    private fun writeNumber(helper: ConfigHelper, key: String, value: Int) {
        // 写数字（滑块按数字读取）；写完读回核对，宿主只认浮点就退回浮点写
        val ok = write(helper, key, value) && helper.get(key, Float.NaN) == value.toFloat()
        if (!ok) {
            write(helper, key, value.toFloat())
        }
    }

    private fun write(helper: ConfigHelper, key: String, value: Any): Boolean = try {
        helper.set(key, value)
        helper.save()
        true
    } catch (t: Throwable) {
        // 写不回去不影响功能：读取侧本来就会取整，最坏是界面上继续显示小数
        false
    }

    /**
     * 老配置迁移：显示位置以前有四档（多了一个"最宽的一段" = `widest`），
     * 现在只剩 左侧 / 居中 / 右侧。
     *
     * 不改的话，列表控件在 `entry_values` 里找不到 `widest`，那一行会显示成空白。
     * 启动时改写成 `center` 并落盘一次，之后就是空操作。
     *
     * @return 是否发生了迁移
     */
    /**
     * 封面尺寸从「逻辑像素」迁到「背景高度百分比」。
     *
     * 旧值是像素（12~200），超过盒高就被钳住——滑块后半段怎么拖都没变化。
     * 新值是背景高度的百分比（30~100），永远有效，并跟着背景高度/缩放走。
     * 用 sizeMode 标记迁移过，避免二次换算。
     */
    fun migrateLegacyCoverSize(): Boolean {
        if (cover.get(KEY_COVER_SIZE_MODE, "") == "percent") {
            return false
        }
        // 已经有 configVersion = 配置由 1.13+ 管理：值本来就是百分比，
        // 标记丢了也不能再按像素换算（v1.13.0 误删标记就是在这里翻车的）
        if (ConfigMigration.configManagedByVersion(storedConfigVersion())) {
            return write(cover, KEY_COVER_SIZE_MODE, "percent")
        }
        val raw = cover.get(KEY_COVER_SIZE, Float.NaN)
        val percent = if (raw.isNaN()) {
            // ⚠️ 键**根本不存在** = 全新安装（用户从没动过这一项）。
            // 以前这里拿 `readNum(…, 34f)` 的旧默认值当像素换算，
            // 34/44 → 77%，于是首装看到的封面比界面/代码默认的 80% 小一圈。
            RenderSettings().coverSizePercent
        } else {
            // 44 = 默认盒高（48 逻辑像素任务栏 - 上下留白）；两边都是逻辑像素，与 DPI 无关
            (raw / LEGACY_BOX_HEIGHT_LOGICAL * 100.0).toInt()
                .coerceIn(MIN_COVER_SIZE, MAX_COVER_SIZE)
        }
        cover.set(KEY_COVER_SIZE, percent)
        cover.set(KEY_COVER_SIZE_MODE, "percent")
        cover.save()
        return true
    }

    /**
     * 设置搜索窗用：读某个键的当前值（按控件类型转成字符串）。
     *
     * 数组类（list）读成字符串；数字优先按字符串解析，兼容旧版存成 `"75"` 的情况。
     */
    fun readRaw(key: String, type: String, default: String): String {
        val helper = helperOf(key)
        return runCatching {
            when (type) {
                "switch" -> helper.get(key, default.toBooleanStrictOrNull() ?: false).toString()
                "seekbar", "edittext" -> {
                    // 数值可能被存成数字，也可能被旧版本存成字符串：两种都试
                    val fallback = default.toIntOrNull()
                    val typed = if (fallback != null) {
                        runCatching { helper.get(key, fallback).toString() }.getOrNull()
                    } else {
                        null
                    }
                    val text = typed?.takeIf { it.isNotEmpty() } ?: helper.get(key, "")
                    text.ifEmpty { default }
                }
                else -> helper.get(key, default)
            }
        }.getOrDefault(default)
    }

    /**
     * 设置搜索窗用：写某个键并落盘。
     *
     * @param value switch 传 "true"/"false"，数值控件传数字字符串，list 传 entry_value
     */
    fun writeRaw(key: String, type: String, value: String): Boolean = runCatching {
        val helper = helperOf(key)
        when (type) {
            "switch" -> helper.set(key, value == "true")
            "seekbar", "edittext" -> {
                val number = value.trim().toIntOrNull()
                if (number != null) {
                    val range = NUMERIC_KEYS.firstOrNull { it.first == key }?.second
                    helper.set(key, range?.let { number.coerceIn(it) } ?: number)
                } else {
                    helper.set(key, value)
                }
            }
            else -> helper.set(key, value)
        }
        helper.save()
        true
    }.getOrDefault(false)

    /**
     * 封面圆角从「逻辑像素」迁到「封面大小百分比」。
     *
     * 旧值是像素，半径超过封面边长一半就饱和——滑块后半段无效。
     * 新值是封面边长的百分比（0~50，50 = 正圆），永远有效并跟着封面大小走。
     */
    fun migrateLegacyCoverCorner(): Boolean {
        if (cover.get(KEY_COVER_CORNER_MODE, "") == "percent") {
            return false
        }
        if (ConfigMigration.configManagedByVersion(storedConfigVersion())) {
            return write(cover, KEY_COVER_CORNER_MODE, "percent")
        }
        val radiusRaw = cover.get(KEY_COVER_CORNER, Float.NaN)
        val percent = if (radiusRaw.isNaN()) {
            // 键不存在 = 全新安装：直接落新默认值（18%），
            // 不要拿旧默认的 6px 去换算（会得到 17%，与界面默认不一致）
            RenderSettings().coverRadiusPercent
        } else {
            // 还原旧封面边长（尺寸迁移是 px -> 百分比，除以 44，反推即可）
            val sizeVal = readNum(cover, KEY_COVER_SIZE, 34f)
            val legacySizePx = if (cover.get(KEY_COVER_SIZE_MODE, "") == "percent") {
                sizeVal / 100f * LEGACY_BOX_HEIGHT_LOGICAL.toFloat()
            } else {
                sizeVal
            }
            (if (legacySizePx > 0f) {
                (radiusRaw / legacySizePx * 100f).toInt()
            } else {
                6
            }).coerceIn(0, MAX_COVER_CORNER)
        }
        cover.set(KEY_COVER_CORNER, percent)
        cover.set(KEY_COVER_CORNER_MODE, "percent")
        cover.save()
        return true
    }

    fun migrateLegacyAnchor(): Boolean {
        if (general.get(KEY_ANCHOR, DEFAULT_ANCHOR) != LEGACY_ANCHOR_WIDEST) {
            return false
        }
        return write(general, KEY_ANCHOR, DEFAULT_ANCHOR)
    }

    /**
     * 把所有设置写回默认值，供设置界面的「还原默认设置」按钮调用。
     *
     * 默认值取自 [RenderSettings] 的默认构造实例——那是代码侧的唯一出处，
     * `preference_config.json` 的 `default_value` 按约定与它逐项一致（见 README），
     * 所以这里**不再手抄一份表**，改了默认值也不会漏。
     *
     * 写法是「一个文件的键全部 set 完，再 save 一次」：逐键 save 会写盘二十多次，
     * 而且宿主每次 save 都会触发一轮配置变更回调。
     *
     * @return true 表示全部写成功
     */
    /**
     * 每个配置文件里的键 + 默认值（类型也从默认值推断）。
     *
     * 「重置全部」「导出设置」「导入设置」共用这一张表：默认值既提供重置值，
     * 也告诉导入端该把这个键写成布尔/数字/字符串。
     */
    internal fun defaultValueGroups(): List<Pair<ConfigHelper, List<Pair<String, Any>>>> {
        val grouped = LinkedHashMap<ConfigHelper, MutableList<Pair<String, Any>>>()
        for (entry in defaultSettingValues()) {
            grouped.getOrPut(helperOf(entry.first)) { mutableListOf() }.add(entry)
        }
        return grouped.map { it.key to it.value }
    }


    fun resetToDefaults(): Boolean {
        val d = RenderSettings()
        val groups = defaultValueGroups()
        var ok = true
        for ((helper, pairs) in groups) {
            for ((key, value) in pairs) {
                try {
                    helper.set(key, value)
                } catch (t: Throwable) {
                    ok = false
                }
            }
            ok = persist(helper) && ok
        }
        return ok
    }

    /** 只落盘、不改值；失败不抛，交给调用方汇总。 */
    private fun persist(helper: ConfigHelper): Boolean = try {
        helper.save()
    } catch (t: Throwable) {
        false
    }

    // ── 变更兜底 ────────────────────────────────────────────────────────

    /** 五个配置文件上次看到的修改时间（按 helper 身份区分，避免用哈希冲突）。 */
    private val lastStamps = java.util.IdentityHashMap<ConfigHelper, Long>()

    /** 刚写过的文件先等一会儿再读，避免读到写了一半的 JSON。 */
    private val freshWriteGuardMs = 20L

    /**
     * 文件时间戳变了就 `reload()`，**不依赖宿主的变更通知**。
     *
     * 宿主的 `VoxzenConfigManager` 确实带 WatchService，但它只在「该文件名有人注册了
     * 监听器」时才 reload，而且通知本身也可能丢（OVERFLOW、目录被重建、监听没起来）。
     * 一旦漏一次，插件的内存树就一直是旧的——表现就是**改了设置要重启客户端才生效**。
     *
     * 渲染线程每 250ms 取一次设置，这里顺带 stat 五个小文件（几十字节），成本可以忽略。
     *
     * @return 是否真的重载过（调用方据此让设置缓存失效）
     */
    fun reloadIfFilesChanged(): Boolean {
        var reloaded = false
        for (helper in listOf(general, display, typography, appearance, cover, secondary, viz)) {
            val path = helper.getConfigPath()
            val tag = runCatching { path.fileName.toString() }.getOrDefault("?")
            val mtime = try {
                java.nio.file.Files.getLastModifiedTime(path).toMillis()
            } catch (t: Throwable) {
                continue
            }
            val last = lastStamps.put(helper, mtime)
            if (last == null) {
                // 第一次见到这个文件：也重载一次。构造时那次 reload 可能早于文件写完
                // （插件启动瞬间正好有人在写配置），白白丢一次变更。
                if (helper.reload()) {
                    reloaded = true
                }
                continue
            }
            if (last == mtime) {
                continue
            }
            if (System.currentTimeMillis() - mtime < freshWriteGuardMs) {
                // 可能正在写。把旧时间戳放回去，下一轮再判断
                lastStamps[helper] = last
                Diag.count("cfg.fresh.skip")
                continue
            }
            if (helper.reload()) {
                reloaded = true
                // 诊断：哪个文件真的被重载了（设置不生效时用来分清是谁的问题）
                Diag.count("cfg.reload.$tag")
            }
        }
        return reloaded
    }

    /**
     * 几项最能看出差别的默认值，用于「还原默认设置」后的提示。
     *
     * 宿主的配置页在打开时读一次值、之后**不订阅配置变更**（`ModConfigViewModel`
     * 没有注册 `addConfigChangeListener`），所以插件写盘后当前页面仍显示旧值。
     * 提示里直接报出这几个数字，用户即使看不到控件变化也知道确实写进去了。
     */
    fun defaultsSummary(): String = RenderSettings().let {
        I18n.t(Str.SUMMARY_FMT, it.widthPercent, it.fontSize.toInt(), it.textGammaPercent)
    }

    /**
     * 监听六组配置文件的改动。
     *
     * 必须把返回的监听器**留着**，停用时交给 [stopObserving]，
     * 否则每次插件启停都会重复注册。
     */
    fun observe(onChange: () -> Unit): List<Consumer<ConfigHelper>> {
        val files = listOf(FILE_GENERAL, FILE_DISPLAY, FILE_TYPOGRAPHY, FILE_APPEARANCE, FILE_COVER, FILE_SECONDARY, FILE_VIZ)
        return files.map { file ->
            // 每个文件一个独立实例：removeConfigChangeListener 按实例匹配
            val listener = Consumer<ConfigHelper> { onChange() }
            manager.addConfigChangeListener(file, listener)
            listener
        }
    }

    fun stopObserving(listeners: List<Consumer<ConfigHelper>>) {
        listeners.forEach { manager.removeConfigChangeListener(it) }
    }

    /** 描述当前设置，供「显示状态」按钮使用。 */
    fun describe(): String = snapshot().let {
        I18n.t(
            Str.DESCRIBE_FMT,
            it.anchor.name.lowercase(),
            it.fontSize.toInt(),
            if (it.showBackground) "${it.backgroundOpacity}%" else I18n.t(Str.NONE),
            if (it.showCover) I18n.t(Str.ON) else I18n.t(Str.OFF),
            if (it.secondaryEnabled) I18n.t(Str.ON) else I18n.t(Str.OFF)
        )
    }

    /** 取数值设置：四舍五入到整数，再夹进界面上写的 min/max 之间。 */
    private fun int(helper: ConfigHelper, key: String, default: Int, range: IntRange): Int {
        // 兼容两种存法：字符串（1.5.18 控件时期存的 "75"）与数字（75 / 75.5）。
        // 两次读取都必须带非空类型默认值——get 靠它判断转换类型，传 null
        // 会一律返回默认值（1.5.19 所有设置失效的根因）。
        val text = helper.get(key, "")
        val parsed = text?.toFloatOrNull()
        if (parsed != null) {
            val normalized = normalizeSliderValue(parsed, range)
            return kotlin.math.round(normalized).toInt().coerceIn(range)
        }
        val value = helper.get(key, default.toFloat())
        val normalized = normalizeSliderValue(value, range)
        return kotlin.math.round(normalized).toInt().coerceIn(range)
    }

    private inline fun <reified T : Enum<T>> enumOf(value: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name.equals(value, ignoreCase = true) } ?: fallback

    companion object {
        /**
         * 所有设置键的默认值（纯数据，不依赖 ConfigHelper）。
         *
         * 单独放在 companion 里是为了能写契约测试：`preference_config.json`
         * 声明的键必须与这张表完全一致——少一个键，升级清理时就会被当成
         * 「未知键」删掉（v1.13.0 的封面迁移标记事故就是同类问题）。
         */
        internal fun defaultSettingValues(): List<Pair<String, Any>> {
            val d = RenderSettings()
            return listOf(
            KEY_ANCHOR to d.anchor.name.lowercase(),
            KEY_AUTO_HIDE to d.autoHideWhenNoPlayback,
            KEY_NO_LYRICS_HINT to d.showNoLyricsHint,
            KEY_CLICK_ENABLED to true,
            KEY_GESTURE_ENABLED to false,
            KEY_GESTURE_THRESHOLD to 60,
            KEY_SWIPE_RIGHT to "previous",
            KEY_SWIPE_LEFT to "next",
            KEY_CLICK_COVER to "none",
            KEY_CLICK_TEXT to "none",
            KEY_CLICK_VIZ to "none",
            KEY_LYRIC_SOURCE to "auto",
            // 语言以前漏了：点「还原默认设置」之后语言保持不变，提示却说全重置了
            KEY_LANGUAGE to d.language.value,
            KEY_X_OFFSET to d.xOffset,
            KEY_Y_OFFSET to d.yOffset,
            KEY_WIDTH_PERCENT to d.widthPercent,
            KEY_FIXED_WIDTH to d.fixedWidthDp,
            KEY_LAYOUT_SCALE to d.layoutScalePercent,
            KEY_SECOND_LINE to d.secondLine.name.lowercase(),
            KEY_FRAME_RATE to AnimationFrameRate.configValue(d.animationFrameRate),
            KEY_LOW_PERF to d.lowPerformance,
            KEY_LINE_CHANGE_ANIM to LineChangeAnimation.configValue(d.lineChangeAnimation),
            KEY_FONT_FAMILY to d.fontFamily,
            KEY_FONT_SIZE to d.fontSize,
            KEY_BOLD to d.bold,
            KEY_TEXT_GAMMA to d.textGammaPercent,
            KEY_ALIGN to d.textAlign.name.lowercase(),
            KEY_WORD_SCAN to d.wordScanning,
            KEY_LYRIC_OFFSET to d.lyricOffsetMs,
            KEY_WORD_LEAD to d.wordLeadMs,
            KEY_ROMAJI to "off",
            KEY_TRANSLATION_GAP to 40,
            // 键是 typography.adaptiveWordTiming，以前被放进了 general 组，
            // 于是重置写进了错的文件、typography.json 里那一项根本没被重置
            KEY_ADAPTIVE_WORD_TIMING to d.adaptiveWordTiming,
            KEY_BG_SHRINK to d.bgShrink,
            KEY_FG_MODE to d.foregroundMode.name.lowercase().replace('_', '-'),
            KEY_FG_COLOR to d.foregroundColor,
            KEY_SHOW_BG to d.showBackground,
            KEY_BG_OPACITY to d.backgroundOpacity,
            KEY_BG_COLOR to d.backgroundColor,
            KEY_SHOW_BORDER to d.showBorder,
            KEY_SHADOW to d.showTextShadow,
            KEY_CORNER to d.cornerRadius,
            KEY_BG_WIDTH to d.bgWidthPercent,
            KEY_BG_HEIGHT to d.bgHeightPercent,
            KEY_SHOW_COVER to d.showCover,
            KEY_COVER_SIZE to d.coverSizePercent,
            KEY_COVER_GAP to d.coverGap,
            KEY_COVER_CORNER to d.coverRadiusPercent,
            KEY_COVER_SIDE to d.coverSide.name.lowercase(),
            KEY_SECONDARY_ENABLED to d.secondaryEnabled,
            KEY_SECONDARY_ANCHOR to d.secondaryAnchor.name.lowercase(),
            KEY_SECONDARY_X to d.secondaryXOffset,
            KEY_SECONDARY_Y to d.secondaryYOffset,
            KEY_VIZ_ENABLED to d.vizEnabled,
            KEY_VIZ_LIVE to d.vizLive,
            KEY_VIZ_BARS to d.vizBars,
            KEY_SWIPE_UP to "next",
        KEY_SWIPE_DOWN to "previous",
        KEY_SWIPE_ANIMATION to "slide",
        KEY_VIZ_STYLE to "bars",
            KEY_VIZ_BAR_WIDTH to 100,
            KEY_VIZ_PEAK to d.vizPeakCaps,
            KEY_VIZ_GLOW to d.vizGlow,
            KEY_VIZ_POSITION to d.vizSlot.name.lowercase().replace('_', '-'),
            KEY_VIZ_SENSITIVITY to d.vizSensitivity,
            KEY_VIZ_SIZE to d.vizSizePercent,
            KEY_VIZ_COLOR_MODE to d.vizColorMode.name.lowercase().replace('_', '-'),
            KEY_VIZ_COLOR to d.vizColor
            )
        }


        /**
         * 收成整数并夹进范围（例如把 13.025173 收成 13）。
         * 返回 null 表示无需写回；否则返回收好的值。
         *
         * 宿主的 seekbar 是连续浮点，拖一下就留下一串没意义的小数。
         * 直接原样落盘，设置页就会显示 13.025173 这样的浮点垃圾。
         */
        /**
         * 规整滑块值。
         *
         * 宿主某些情况下会把滑块写成 **0..1 的归一化分数**（实测封面圆角被写成
         * `0.85999817`，对应的应该是 43%）。这里把 `(0, 1)` 之间、且范围上限 >= 10
         * 的值按比例换算回真实刻度，其余原样返回（只夹范围）。
         */
        internal fun normalizeSliderValue(raw: Float, range: IntRange): Float {
            val value = if (raw > 0f && raw < 1f && range.last >= 10) {
                raw * range.last
            } else {
                raw
            }
            return value.coerceIn(range.first.toFloat(), range.last.toFloat())
        }

        internal fun snapValue(raw: Float, range: IntRange): Int? {
            val snapped = kotlin.math.round(raw).toInt()
                .coerceIn(range)
            return if (kotlin.math.abs(raw - snapped) < EPS) {
                null
            } else {
                snapped
            }
        }
        /** 配置文件里记录的版本号（隐藏键，不出现在设置界面）。 */
        const val KEY_CONFIG_VERSION = "general.configVersion"

        /** 不属于设置界面、但必须保留的内部键。 */
        internal val INTERNAL_CONFIG_KEYS = setOf(
            KEY_CONFIG_VERSION,
            // 封面旧值迁移标记：删掉它们，迁移会把百分比当像素再换算一次
            KEY_COVER_SIZE_MODE,
            KEY_COVER_CORNER_MODE,
        )

        const val FILE_GENERAL = "general.json"
        const val FILE_DISPLAY = "display.json"
        const val FILE_TYPOGRAPHY = "typography.json"
        const val FILE_APPEARANCE = "appearance.json"
        const val FILE_COVER = "cover.json"

        /**
         * 需要吸附到整数的键 + 允许范围。
         *
         * **吸附逻辑与契约测试共用这一份**：以后在 preference_config.json 里加了
         * 滑块却忘了在这里登记，`PreferenceConfigContractTest` 会直接变红——
         * `viz.bars` 当年就是这样漏掉的（滑块浮点长期留在盘上，界面显示小数）。
         */
        internal val NUMERIC_KEYS: List<Pair<String, IntRange>> = listOf(
            KEY_GESTURE_THRESHOLD to (MIN_GESTURE_THRESHOLD..MAX_GESTURE_THRESHOLD),
            KEY_X_OFFSET to (MIN_X_OFFSET..MAX_X_OFFSET),
            KEY_Y_OFFSET to (MIN_Y_OFFSET..MAX_Y_OFFSET),
            KEY_WIDTH_PERCENT to (MIN_WIDTH_PERCENT..MAX_WIDTH_PERCENT),
            KEY_FIXED_WIDTH to (0..MAX_FIXED_WIDTH),
            KEY_LAYOUT_SCALE to (MIN_LAYOUT_SCALE..MAX_LAYOUT_SCALE),
            KEY_FONT_SIZE to (MIN_FONT_SIZE..MAX_FONT_SIZE),
            KEY_TEXT_GAMMA to (MIN_TEXT_GAMMA..MAX_TEXT_GAMMA),
            KEY_LYRIC_OFFSET to (MIN_LYRIC_OFFSET..MAX_LYRIC_OFFSET),
            KEY_WORD_LEAD to (MIN_WORD_LEAD..MAX_WORD_LEAD),
            KEY_TRANSLATION_GAP to (MIN_TRANSLATION_GAP..MAX_TRANSLATION_GAP),
            KEY_BG_OPACITY to (0..100),
            KEY_CORNER to (0..MAX_CORNER),
            KEY_BG_WIDTH to (MIN_BG_WIDTH..100),
            KEY_BG_HEIGHT to (MIN_BG_HEIGHT..MAX_BG_HEIGHT),
            KEY_COVER_SIZE to (MIN_COVER_SIZE..MAX_COVER_SIZE),
            KEY_COVER_GAP to (0..MAX_COVER_GAP),
            KEY_COVER_CORNER to (0..MAX_COVER_CORNER),
            KEY_SECONDARY_X to (MIN_X_OFFSET..MAX_X_OFFSET),
            KEY_SECONDARY_Y to (MIN_Y_OFFSET..MAX_Y_OFFSET),
            KEY_VIZ_SENSITIVITY to (MIN_VIZ..MAX_VIZ),
            KEY_VIZ_SIZE to (MIN_VIZ..MAX_VIZ),
            KEY_VIZ_BARS to (1..9),
            KEY_VIZ_BAR_WIDTH to (MIN_VIZ_BAR_WIDTH..MAX_VIZ_BAR_WIDTH)
        )

        private const val KEY_LANGUAGE = "general.language"
        private const val KEY_BG_SHRINK = "appearance.bgShrink"
        private const val KEY_ANCHOR = "general.anchor"

        /** 显示位置的默认值（与 preference_config.json 的 default_value 保持一致）。 */
        private const val DEFAULT_ANCHOR = "center"

        /** 旧版本的第四档取值，已从界面上撤掉，只用于迁移。 */
        private const val LEGACY_ANCHOR_WIDEST = "widest"
        private const val KEY_AUTO_HIDE = "general.autoHideWhenNoPlayback"
        private const val KEY_NO_LYRICS_HINT = "general.showNoLyricsHint"
        private const val KEY_CLICK_ENABLED = "general.clickEnabled"
        private const val KEY_GESTURE_ENABLED = "general.gestureEnabled"
        private const val KEY_GESTURE_THRESHOLD = "general.gestureThreshold"
        private const val KEY_SWIPE_RIGHT = "general.swipeRight"
        private const val KEY_SWIPE_LEFT = "general.swipeLeft"
        private const val KEY_CLICK_COVER = "general.clickCover"
        private const val KEY_CLICK_TEXT = "general.clickText"
        private const val KEY_CLICK_VIZ = "general.clickViz"
        private const val KEY_LYRIC_SOURCE = "general.lyricSource"
        private const val KEY_X_OFFSET = "general.xOffset"
        private const val KEY_Y_OFFSET = "general.yOffset"

        private const val KEY_WIDTH_PERCENT = "display.widthPercent"
        private const val KEY_FIXED_WIDTH = "display.fixedWidth"
        private const val KEY_LAYOUT_SCALE = "display.layoutScalePercent"
        private const val KEY_SECOND_LINE = "display.secondLine"
        private const val KEY_FRAME_RATE = "display.frameRate"
        private const val KEY_LOW_PERF = "display.lowPerformance"
        private const val KEY_LINE_CHANGE_ANIM = "display.lineChangeAnimation"

        private const val KEY_FONT_FAMILY = "typography.fontFamily"
        private const val KEY_FONT_SIZE = "typography.fontSize"
        private const val KEY_BOLD = "typography.bold"
        private const val KEY_TEXT_GAMMA = "typography.textGammaPercent"
        private const val KEY_ALIGN = "typography.textAlign"
        private const val KEY_WORD_SCAN = "typography.wordScanning"
        private const val KEY_LYRIC_OFFSET = "typography.lyricOffsetMs"
        private const val KEY_WORD_LEAD = "typography.wordLeadMs"
        private const val KEY_ROMAJI = "typography.romaji"
        private const val KEY_TRANSLATION_GAP = "typography.translationGap"
        private const val KEY_ADAPTIVE_WORD_TIMING = "typography.adaptiveWordTiming"

        private const val KEY_FG_MODE = "appearance.foregroundMode"
        private const val KEY_FG_COLOR = "appearance.foregroundColor"
        private const val KEY_SHOW_BG = "appearance.showBackground"
        private const val KEY_BG_OPACITY = "appearance.backgroundOpacity"
        private const val KEY_BG_COLOR = "appearance.backgroundColor"
        private const val KEY_SHOW_BORDER = "appearance.showBorder"
        private const val KEY_SHADOW = "appearance.showTextShadow"
        private const val KEY_CORNER = "appearance.cornerRadius"
        private const val KEY_BG_WIDTH = "appearance.bgWidthPercent"
        private const val KEY_BG_HEIGHT = "appearance.bgHeightPercent"

        private const val KEY_SHOW_COVER = "cover.show"
        private const val KEY_COVER_SIZE = "cover.size"
        private const val KEY_COVER_SIZE_MODE = "cover.sizeMode"

        /** 旧封面尺寸换算用的默认盒高（逻辑像素）。 */
        private const val LEGACY_BOX_HEIGHT_LOGICAL = 44.0

        private const val KEY_COVER_GAP = "cover.gap"
        private const val KEY_COVER_CORNER = "cover.cornerRadius"
        private const val KEY_COVER_CORNER_MODE = "cover.cornerRadiusMode"
        private const val KEY_COVER_SIDE = "cover.position"

        const val FILE_SECONDARY = "secondary.json"
        const val FILE_VIZ = "viz.json"
        private const val KEY_SECONDARY_ENABLED = "secondary.enabled"
        private const val KEY_SECONDARY_ANCHOR = "secondary.anchor"
        private const val KEY_SECONDARY_X = "secondary.xOffset"
        private const val KEY_SECONDARY_Y = "secondary.yOffset"

        private const val KEY_VIZ_ENABLED = "viz.enabled"
        private const val KEY_VIZ_LIVE = "viz.live"
        private const val KEY_VIZ_BARS = "viz.bars"
        private const val KEY_SWIPE_UP = "general.swipeUp"

        private const val KEY_SWIPE_DOWN = "general.swipeDown"

        private const val KEY_SWIPE_ANIMATION = "general.swipeAnimation"

        private const val KEY_VIZ_STYLE = "viz.style"
        private const val KEY_VIZ_BAR_WIDTH = "viz.barWidthPercent"
        private const val KEY_VIZ_PEAK = "viz.peakCaps"
        private const val KEY_VIZ_GLOW = "viz.glow"
        private const val KEY_VIZ_POSITION = "viz.position"
        private const val KEY_VIZ_SENSITIVITY = "viz.sensitivity"
        private const val KEY_VIZ_SIZE = "viz.size"
        private const val KEY_VIZ_COLOR_MODE = "viz.colorMode"
        private const val KEY_VIZ_COLOR = "viz.color"

        // 取值范围必须与 preference_config.json 的 min/max 一致：
        // 界面夹到哪，这里就得夹到哪，否则会出现"拖到底又被拉回来"的错位
        private const val MIN_X_OFFSET = -400
        private const val MAX_X_OFFSET = 400
        private const val MIN_Y_OFFSET = -200
        private const val MAX_Y_OFFSET = 200
        private const val MIN_WIDTH_PERCENT = 20
        private const val MAX_WIDTH_PERCENT = 100
        private const val MAX_FIXED_WIDTH = 3840
        private const val MIN_LAYOUT_SCALE = 25
        private const val MAX_LAYOUT_SCALE = 300
        private const val MIN_GESTURE_THRESHOLD = 20
        private const val MAX_GESTURE_THRESHOLD = 200
        private const val MIN_FONT_SIZE = 6
        private const val MAX_FONT_SIZE = 96
        private const val MIN_TEXT_GAMMA = 100
        private const val MAX_TEXT_GAMMA = 260
        private const val MIN_LYRIC_OFFSET = -5000
        private const val MAX_LYRIC_OFFSET = 5000
        private const val MIN_WORD_LEAD = -300
        private const val MAX_WORD_LEAD = 300
        private const val MIN_TRANSLATION_GAP = 0
        private const val MAX_TRANSLATION_GAP = 300
        private const val MAX_CORNER = 60
        private const val MIN_BG_WIDTH = 40
        private const val MIN_BG_HEIGHT = 40
        private const val MAX_BG_HEIGHT = 150
        private const val MIN_COVER_SIZE = 30
        private const val MAX_COVER_SIZE = 100
        private const val MAX_COVER_GAP = 240
        private const val MAX_COVER_CORNER = 50
        private const val MIN_VIZ_BAR_WIDTH = 60
        private const val MAX_VIZ_BAR_WIDTH = 200
        private const val MIN_VIZ = 50
        private const val MAX_VIZ = 200

        /** 判定"已经收好"的容差：保留一位小数，半格以内视为无需写回。 */
        // 只有"本来就是一位小数"才算干净：容差按浮点误差取，不能按半个步长取，
        // 否则 13.025173 距 13.0 差 0.025 会被当成"已经收好"而漏写。
        private const val EPS = 0.0005f

        /**
         * typography.json 的结构是 `{"typography":{...,"bold":true,...}}`。
         * 只抓这一个键；兼容带引号的 `"true"` / `"false"`。
         */
        private val BOLD_PATTERN = Regex("\"bold\"\\s*:\\s*(\"?(?:true|false)\"?)")

        /** 必须在插件运行期调用：它会向宿主识别当前插件。 */
        fun load(): PluginSettings =
            PluginSettings(WorkshopApi.manager.createConfigManager())
    }
}