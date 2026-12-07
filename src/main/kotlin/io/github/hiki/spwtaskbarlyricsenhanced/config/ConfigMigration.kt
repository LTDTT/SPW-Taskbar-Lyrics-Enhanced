package io.github.hiki.spwtaskbarlyricsenhanced.config

/**
 * 配置版本迁移的纯逻辑部分（文件读写在 [PluginSettings.migrateConfigsIfNeeded]）。
 */
internal object ConfigMigration {

    /** 需要迁移：没记录过版本，或版本与当前不同。`unknown` 是拿不到版本号时的占位。 */
    fun shouldMigrate(stored: String?, current: String): Boolean {
        if (current.isBlank() || current == "unknown") return false
        return stored != current
    }

    /**
     * 删除配置 JSON 里当前版本已不认识的键。
     *
     * 文件形状与宿主一致：`{"general": {"anchor": "left", ...}, ...}`。
     * 顶层非对象值原样保留；分组内也兼容「键里带前缀」的写法。
     *
     * @return 修改后的 JSON；没有任何键被删除时返回 null（调用方就不必写文件）
     */
    fun prune(json: String, knownKeys: Set<String>): String? {
        val root = MiniJson.parse(json) as? Map<*, *> ?: return null
        var changed = false
        val out = LinkedHashMap<String, Any?>()
        for ((rawGroup, rawValue) in root) {
            val group = rawGroup?.toString() ?: continue
            val inner = rawValue as? Map<*, *>
            if (inner == null) {
                out[group] = rawValue
                continue
            }
            val kept = LinkedHashMap<String, Any?>()
            for ((rawKey, value) in inner) {
                val key = rawKey?.toString() ?: continue
                val full = if (key.contains('.')) key else "$group.$key"
                if (full in knownKeys) {
                    kept[key] = value
                } else {
                    changed = true
                }
            }
            out[group] = kept
        }
        if (!changed) return null
        return MiniJson.write(out)
    }
}
