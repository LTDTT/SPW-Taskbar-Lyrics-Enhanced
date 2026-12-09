package io.github.hiki.spwtaskbarlyricsenhanced.config

import java.nio.file.Files
import java.nio.file.Path

/**
 * 主题预设：只挑「外观类」设置做导出 / 导入。
 *
 * 主题 = 显示布局 + 字体 + 背景/颜色 + 封面 + 频谱这几组；
 * 行为类设置（语言、点击手势、歌词源、工具）不属于主题，导入主题时不会动它们。
 *
 * 复用 [SettingsBackup] 的 `key=value` 文本格式，因此用户也可以手改文件。
 */
object ThemePresets {

    /** 主题包含的配置分组（对应 `xxx.json`）。 */
    val THEME_PREFIXES: Set<String> = linkedSetOf(
        "display", "typography", "appearance", "cover", "viz"
    )

    fun isThemeKey(key: String): Boolean = key.substringBefore('.') in THEME_PREFIXES

    /** 从完整备份文本里挑出主题相关的键值对。 */
    fun themeEntries(text: String): List<Pair<String, String>> =
        SettingsBackup.parse(text).filter { isThemeKey(it.first) }

    /** 导出当前主题（文本）。 */
    fun exportCurrent(settings: PluginSettings): String =
        SettingsBackup.format(themeEntries(SettingsBackup.exportText(settings)))

    /** 应用主题文本；返回实际写入的设置项数。未包含的主题键保持原样。 */
    fun apply(settings: PluginSettings, text: String): Int =
        SettingsBackup.importText(settings, SettingsBackup.format(themeEntries(text)))

    /** 主题目录（与配置文件同级），不存在时创建。 */
    fun themeDir(settings: PluginSettings): Path? = runCatching {
        val configPath = settings.generalConfigPath() ?: return null
        val dir = configPath.parent.resolve("themes")
        Files.createDirectories(dir)
        dir
    }.getOrNull()

    fun sanitizeName(raw: String): String = raw.trim()
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .take(60)
        .ifBlank { "theme" }
}
