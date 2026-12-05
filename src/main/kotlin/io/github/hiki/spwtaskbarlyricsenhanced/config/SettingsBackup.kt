@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.config

import com.xuncorp.spw.workshop.api.config.ConfigHelper

/**
 * 设置备份：把七个配置文件里的值导成一份纯文本，换机器/重装后一键恢复。
 *
 * ## 为什么是纯文本而不是直接拷 JSON
 *
 * 七个 JSON 由宿主维护，格式可能随版本变化；直接拷贝在不同宿主版本间不一定能吃。
 * 这里只导出**键值对**，导入时按「默认值的类型」写回（布尔/数字/字符串），
 * 既不依赖宿主的文件结构，也方便用户自己看和改。
 *
 * 格式：
 * ```
 * # 椒盐音乐任务栏歌词 设置备份 v1
 * general.anchor=center
 * display.widthPercent=37
 * viz.glow=true
 * ```
 */
object SettingsBackup {

    const val HEADER = "# 椒盐音乐任务栏歌词 设置备份 v1"

    /** 导出当前全部设置。 */
    fun exportText(settings: PluginSettings): String {
        val entries = ArrayList<Pair<String, String>>()
        for ((helper, keys) in settings.defaultValueGroups()) {
            for ((key, default) in keys) {
                entries.add(key to readTyped(helper, key, default))
            }
        }
        return format(entries)
    }

    /**
     * 从备份文本恢复设置。
     *
     * @return 实际写入的项数（未知键会跳过，不会覆盖别的东西）
     */
    fun importText(settings: PluginSettings, text: String): Int {
        val lookup = HashMap<String, Pair<ConfigHelper, Any>>()
        for ((helper, keys) in settings.defaultValueGroups()) {
            for ((key, default) in keys) lookup[key] = helper to default
        }
        val touched = LinkedHashSet<ConfigHelper>()
        var applied = 0
        for ((key, raw) in parse(text)) {
            val (helper, default) = lookup[key] ?: continue
            runCatching {
                val value = convert(raw, default)
                helper.set(key, if (value is Int) clampNumeric(key, value) else value)
            }.onSuccess {
                applied++
                touched.add(helper)
            }
        }
        for (helper in touched) runCatching { helper.save() }
        return applied
    }

    internal fun format(entries: List<Pair<String, String>>): String = buildString {
        appendLine(HEADER)
        appendLine("# 一行一项：key=value；导入时按默认值类型自动转换")
        for ((key, value) in entries) {
            append(key).append('=').append(value).append('\n')
        }
    }

    internal fun parse(text: String): List<Pair<String, String>> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val sep = line.indexOf('=')
            if (sep <= 0) null else line.substring(0, sep).trim() to line.substring(sep + 1).trim()
        }
        .toList()

    /** 数值键按代码登记的范围夹紧（导入/备份里手改过也不会写出越界值）。 */
    internal fun clampNumeric(key: String, value: Int): Int {
        val range = PluginSettings.NUMERIC_KEYS.firstOrNull { it.first == key }?.second
        return range?.let { value.coerceIn(it) } ?: value
    }

    /** 按默认值的类型把文本转回去。 */
    internal fun convert(raw: String, default: Any): Any {
        val value = raw.trim()
        return when (default) {
            is Boolean -> value.toBooleanStrictOrNull() ?: default
            is Int -> value.toIntOrNull() ?: default
            is Long -> value.toLongOrNull() ?: default
            is Float -> value.toFloatOrNull() ?: default
            is Double -> value.toDoubleOrNull() ?: default
            else -> raw
        }
    }

    private fun readTyped(helper: ConfigHelper, key: String, default: Any): String = runCatching {
        when (default) {
            is Boolean -> helper.get(key, default).toString()
            is Int -> helper.get(key, default).toString()
            is Long -> helper.get(key, default).toString()
            is Float -> helper.get(key, default).toString()
            is Double -> helper.get(key, default).toString()
            else -> helper.get(key, default.toString())
        }
    }.getOrDefault(default.toString())
}
