package io.github.hiki.spwtaskbarlyricsenhanced.config

/**
 * 配置版本迁移的纯逻辑部分（文件读写在 [PluginSettings.migrateConfigsIfNeeded]）。
 */
internal object ConfigMigration {

    /**
     * 修复 v1.13.0 的迁移事故：那一版在清理未知键时把封面迁移标记
     * `cover.sizeMode` / `cover.cornerRadiusMode` 一起删了，导致旧迁移逻辑把
     * 已经存成百分比的值又当像素换算——尺寸被顶到 100、圆角被顶到 50（正圆），
     * 且看起来"改了也没用"。
     *
     * 只对「从 1.13.0 升级上来」且值已被顶到上限的情况做一次复位，避免误伤
     * 真正想要 100 / 50 的用户配置。
     *
     * @return 修复后的 (size, corner)；无需修复返回 null
     */
    fun repairCoverAfterBrokenPrune(
        previousVersion: String,
        size: Int,
        corner: Int,
        defaultSize: Int,
        defaultCorner: Int,
        maxSize: Int,
        maxCorner: Int
    ): Pair<Int, Int>? {
        if (previousVersion != BROKEN_VERSION) return null
        val fixedSize = if (size >= maxSize) defaultSize else size
        val fixedCorner = if (corner >= maxCorner) defaultCorner else corner
        return if (fixedSize != size || fixedCorner != corner) fixedSize to fixedCorner else null
    }

    /** 出过事故的版本号（清理未知键误删迁移标记）。 */
    const val BROKEN_VERSION = "1.13.0"

    /**
     * 配置是否已由 1.13+ 管理（有版本号记录）。
     *
     * 这些配置里的封面尺寸/圆角**已经是百分比**，不管迁移标记在不在都不能再换算。
     * 旧版（没有版本号）才需要按像素→百分比迁移。
     */
    fun configManagedByVersion(storedVersion: String): Boolean = storedVersion.isNotBlank()

    /**
     * 比较两个版本号（按 `.` 分段、逐段数字比较；非数字段按字符串比）。
     *
     * 用途：**降级保护**——用户装回旧版本时，配置里可能有新版本才有的键，
     * 旧版的清理逻辑不该把它们删掉（删了就真丢了）。
     */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.', '-', '_')
        val pb = b.split('.', '-', '_')
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val sa = pa.getOrNull(i) ?: "0"
            val sb = pb.getOrNull(i) ?: "0"
            val na = sa.toLongOrNull()
            val nb = sb.toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else sa.compareTo(sb)
            if (cmp != 0) return cmp
        }
        return 0
    }

    /** 是否应该清理：只有「没有版本记录」或「比当前旧」才清理；降级时不动配置。 */
    fun shouldPrune(stored: String, current: String): Boolean {
        if (current.isBlank() || current == "unknown") return false
        if (stored.isBlank()) return true
        return compareVersions(stored, current) < 0
    }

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
    /**
     * 配置键改名表：`旧全键 -> 新全键`。
     *
     * 清理逻辑只删未知键；如果将来把某个键改名而不登记，用户设置会被当成旧键删掉。
     * 真改名时在这里加一条，迁移会先把旧值搬到新键（新键已有值时保留新值）。
     */
    val RENAMED_KEYS: Map<String, String> = emptyMap()

    /**
     * 按 [renames] 把旧键的值搬到新键，返回新 JSON；没有可迁移内容时返回 null。
     *
     * 只处理同分组内的改名；新键已存在时保留新键的值，只丢掉旧键。
     */
    fun renameKeys(json: String, renames: Map<String, String>): String? {
        if (renames.isEmpty()) return null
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
            val renamed = LinkedHashMap<String, Any?>()
            for ((rawKey, value) in inner) {
                val key = rawKey?.toString() ?: continue
                val short = key.substringAfterLast('.')
                val target = renames["$group.$short"]?.substringAfterLast('.')
                if (target != null && target != short) {
                    changed = true
                    // 新键已经存在：保留新值，旧键丢弃
                    if (!renamed.containsKey(target)) {
                        renamed[target] = value
                    }
                } else {
                    renamed[short] = value
                }
            }
            out[group] = renamed
        }
        return if (changed) MiniJson.write(out) else null
    }

    fun prune(json: String, knownKeys: Set<String>): String? {
        val root = MiniJson.parse(json) as? Map<*, *> ?: return null
        var changed = false
        val out = LinkedHashMap<String, Any?>()
        // 只裁剪「已知配置分组」（general/display/...）；其他顶层分组原样保留，
        // 避免误删宿主或未来版本放在同一个文件里的额外数据。
        val knownGroups = knownKeys.mapTo(HashSet()) { it.substringBefore('.') }
        for ((rawGroup, rawValue) in root) {
            val group = rawGroup?.toString() ?: continue
            val inner = rawValue as? Map<*, *>
            if (inner == null || group !in knownGroups) {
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
