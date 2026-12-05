package io.github.hiki.spwtaskbarlyricsenhanced.ui

/**
 * 从 `preference_config.json` 抽出的设置目录（搜索窗的数据源）。
 *
 * 宿主的设置页是播放器自己渲染的，插件插不进搜索栏，所以这边解析同一份 JSON，
 * 做一个「搜索 + 直接改」的小窗：搜索只是入口，真正有用的是能在窗口里看到
 * 当前值并就地修改，不用再去七组里翻。
 *
 * 解析刻意保持**无依赖的正则**（不引 JSON 库）：文件是插件自己打包的资源，
 * 结构固定；真正的完整性由 `PreferenceConfigContractTest` 兜底。
 */
data class SettingEntry(
    val group: String,
    val key: String,
    val type: String,
    val title: String,
    val summary: String,
    val default: String,
    /** list 类型的选项显示名。 */
    val entries: List<String> = emptyList(),
    /** list 类型的选项值（与 [entries] 一一对应）。 */
    val entryValues: List<String> = emptyList()
) {
    /** 是否可以在窗口里直接改（按钮类不行）。 */
    val editable: Boolean get() = type != "button"
}

object SettingsCatalog {

    /** 组标题 + 组内设置的扁平列表。 */
    fun parse(raw: String): List<SettingEntry> {
        val groupRegex =
            Regex("\"title\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"config\"\\s*:\\s*\"([^\"]+)\"")
        val groups = groupRegex.findAll(raw).map { it.range.first to it.groupValues[1] }.toList()
        val objRegex = Regex("\\{[^{}]*\\}")
        val out = ArrayList<SettingEntry>()
        for (m in objRegex.findAll(raw)) {
            val body = m.value
            val type = field(body, "type") ?: continue
            if (type !in SETTING_TYPES) continue
            val title = field(body, "title") ?: continue
            val group = groups.lastOrNull { it.first < m.range.first }?.second ?: ""
            val key = field(body, "key") ?: ""
            val entries = stringArray(body, "entries")
            val values = stringArray(body, "entry_values").ifEmpty { entries }
            out.add(
                SettingEntry(
                    group = group,
                    key = key,
                    type = type,
                    title = title,
                    summary = field(body, "summary") ?: "",
                    default = field(body, "default_value") ?: "",
                    entries = entries,
                    entryValues = values
                )
            )
        }
        return out
    }

    /**
     * 关键词过滤：标题命中优先，其次说明，最后组名；空关键词返回全部。
     */
    fun search(entries: List<SettingEntry>, query: String): List<SettingEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries
        return entries
            .mapNotNull { entry ->
                val title = entry.title.lowercase()
                val score = when {
                    title.contains(q) -> 3
                    entry.summary.lowercase().contains(q) -> 2
                    entry.group.lowercase().contains(q) -> 1
                    else -> 0
                }
                if (score == 0) null else entry to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private val SETTING_TYPES = setOf("switch", "list", "seekbar", "edittext", "button")

    private fun field(body: String, name: String): String? {
        // 字符串值
        Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(body)?.let { return it.groupValues[1] }
        // 数字/布尔值
        Regex("\"$name\"\\s*:\\s*([-\\d.]+|true|false)").find(body)?.let { return it.groupValues[1] }
        return null
    }

    /** 只取单层字符串数组（entries / entry_values）。 */
    private fun stringArray(body: String, name: String): List<String> {
        val raw = Regex("\"$name\"\\s*:\\s*\\[([^\\]]*)]").find(body)?.groupValues?.get(1)
            ?: return emptyList()
        return Regex("\"([^\"]*)\"").findAll(raw).map { it.groupValues[1] }.toList()
    }
}
