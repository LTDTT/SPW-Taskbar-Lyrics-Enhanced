package io.github.hiki.spwtaskbarlyricsenhanced

import java.util.Locale

/**
 * 插件文本的显示语言。
 *
 * 只影响**插件自己产生的文本**（提示、状态、无歌词提示等）；
 * 配置界面的文字由播放器按 `preference_config.json` 渲染，宿主 schema 没有
 * 本地化字段，不随此设置切换。
 */
enum class AppLanguage(val value: String) {
    /** 跟随系统：按 JVM 默认语言环境判定。 */
    SYSTEM("system"),

    /** 简体中文 */
    ZH_CN("zh-cn"),

    /** 繁體中文 */
    ZH_TW("zh-tw"),

    /** English */
    EN("en");

    companion object {
        /** 解析配置里的取值；不认识的回落到 [SYSTEM]。 */
        fun of(value: String?): AppLanguage = when (value?.trim()?.lowercase()) {
            "zh-cn", "zh_cn", "zhcn", "zh-hans" -> ZH_CN
            "zh-tw", "zh_tw", "zhtw", "zh-hk", "zh_hk", "zh-mo", "zh-hant" -> ZH_TW
            "en", "en-us", "en_us", "en-gb" -> EN
            else -> SYSTEM
        }

        /**
         * 从语言环境判定（跟随系统用）：
         * zh-TW / zh-HK / zh-MO → 繁體中文，其余 zh → 简体中文，其他 → English。
         */
        fun of(locale: Locale): AppLanguage {
            val lang = locale.language.lowercase()
            val country = locale.country.uppercase()
            return when {
                lang == "zh" && (country == "TW" || country == "HK" || country == "MO") -> ZH_TW
                lang == "zh" -> ZH_CN
                else -> EN
            }
        }
    }
}

/**
 * 三语字符串表。新文本一律加进来，不要在业务代码里写死任何一种语言。
 *
 * 占位符写成 `{0}`、`{1}`……由 [I18n.t] 按参数顺序替换。
 */
enum class Str(val zhCN: String, val zhTW: String, val en: String) {
    NO_LYRICS_HINT("无歌词", "無歌詞", "No lyrics"),

    STARTED("任务栏歌词已启动", "任務欄歌詞已啟動", "Taskbar lyrics started"),
    DISABLED_IN_SETTINGS("任务栏歌词：已在设置中关闭", "任務欄歌詞：已在設定中關閉", "Taskbar lyrics: disabled in settings"),
    START_FAILED("任务栏歌词插件启动异常：", "任務欄歌詞插件啟動異常：", "Taskbar lyrics plugin failed to start: "),

    RESTART_DONE("任务栏歌词已重启；", "任務欄歌詞已重新啟動；", "Taskbar lyrics restarted; "),
    RESTART_FAILED("重启失败：", "重新啟動失敗：", "Restart failed: "),
    RESET_DONE("已重置所有设置（", "已重設所有設定（", "All settings reset ("),
    RESET_TAIL("）。本页仍显示打开时的旧值，关闭后重新打开即可看到", "）。本頁仍顯示開啟時的舊值，關閉後重新開啟即可看到", "). This page still shows old values; close and reopen to refresh"),
    RESET_FAILED("重置所有设置时部分项写入失败，请检查配置目录权限", "重設所有設定時部分項目寫入失敗，請檢查設定目錄權限", "Failed to write some settings; check permissions on the config folder"),

    STATUS_NOT_STARTED("未启动", "未啟動", "Not started"),
    STATUS_NO_TASKBAR("找不到任务栏", "找不到工作列", "Taskbar not found"),
    STATUS_DISABLED("已在设置中关闭", "已在設定中關閉", "Disabled in settings"),
    STATUS_NO_SLOT("任务栏上没有足够宽的空闲区（需要 {0}px）", "工作列上沒有足夠寬的可用區（需要 {0}px）", "Not enough free taskbar space (need {0}px)"),
    STATUS_SIDEWAYS_TASKBAR(
        "任务栏在屏幕侧边，当前版本只支持水平任务栏",
        "工作列在螢幕側邊，目前版本只支援水平工作列",
        "Taskbar is on a screen edge; only a horizontal taskbar is supported"
    ),
    STATUS_CREATE_FAILED("创建窗口失败：", "建立視窗失敗：", "Failed to create window: "),
    STATUS_THREAD_ERROR("渲染线程异常：", "繪圖執行緒異常：", "Render thread error: "),
    STATUS_JOIN("；", "；", "; "),

    BACKUP_EXPORT_TITLE("导出设置备份", "匯出設定備份", "Export settings"),
    BACKUP_IMPORT_TITLE("从备份恢复设置", "從備份還原設定", "Restore settings"),
    BACKUP_FILTER("设置备份（文本）", "設定備份（文字）", "Settings backup (text)"),
    BACKUP_EXPORTED("已导出到 {0}", "已匯出到 {0}", "Exported to {0}"),
    BACKUP_IMPORTED("已恢复 {0} 项设置", "已還原 {0} 項設定", "Restored {0} settings"),
    BACKUP_IMPORT_CONFIRM("导入会覆盖当前全部七组设置，确定继续吗？", "匯入會覆蓋目前全部七組設定，確定繼續嗎？", "This overwrites all settings. Continue?"),
    BACKUP_FAILED("操作失败，请检查文件", "操作失敗，請檢查檔案", "Failed, check the file"),
    SEARCH_TITLE("设置搜索 / 快速修改", "設定搜尋 / 快速修改", "Search & tweak settings"),
    SEARCH_HINT("输入关键词过滤设置…", "輸入關鍵字過濾設定…", "Type to filter settings..."),
    SEARCH_APPLY("应用", "套用", "Apply"),
    SEARCH_ENABLED("已开启", "已開啟", "Enabled"),
    SEARCH_SAVED("已保存，立即生效", "已儲存，立即生效", "Saved"),
    SEARCH_SAVE_FAILED("保存失败，请到设置页修改", "儲存失敗，請到設定頁修改", "Save failed"),
    SEARCH_NOT_ACTIVE("插件未激活，只能查看", "外掛未啟用，只能檢視", "Plugin inactive: view only"),
    SEARCH_NOT_EDITABLE("这一项只能在播放器设置页里操作", "這一項只能在播放器設定頁裡操作", "Use the player settings page for this item"),

    THEME_TITLE("主题预设", "主題預設", "Theme presets"),
    THEME_HINT(
        "选中一个主题后点「应用」；主题只包含外观类设置，不会动语言/手势/歌词源。",
        "選中一個主題後點「套用」；主題只包含外觀類設定，不會動語言/手勢/歌詞源。",
        "Select a theme and press Apply. Themes only cover look settings."
    ),
    THEME_APPLY("应用", "套用", "Apply"),
    THEME_SAVE("保存当前为主题…", "儲存目前為主題…", "Save current as theme..."),
    THEME_DELETE("删除", "刪除", "Delete"),
    THEME_EXPORT("导出主题文件…", "匯出主題檔案…", "Export theme file..."),
    THEME_IMPORT("导入主题文件…", "匯入主題檔案…", "Import theme file..."),
    THEME_NAME_HINT("主题名称（例如：深色紧凑）", "主題名稱（例如：深色緊湊）", "Theme name"),
    THEME_APPLIED("已应用主题，写入 {0} 项设置", "已套用主題，寫入 {0} 項設定", "Theme applied: {0} settings"),
    THEME_DELETE_CONFIRM("删除主题「{0}」？", "刪除主題「{0}」？", "Delete theme {0}?"),


    PANE_PRIMARY("主屏：", "主顯示器：", "Main: "),
    PANE_SECONDARY("副屏{0}：", "副顯示器{0}：", "Display {0}: "),

    MODE_EMBED("嵌入任务栏", "內嵌工作列", "Embedded in taskbar"),
    MODE_FLOATING("浮动条", "浮動列", "Floating bar"),
    STATE_FMT("{0} @ x={1} 段宽={2} 窗口={3}×{4} dpi={5} 歌词来源={6}", "{0} @ x={1} 區寬={2} 視窗={3}×{4} dpi={5} 歌詞來源={6}", "{0} @ x={1} free={2} win={3}x{4} dpi={5} lyrics={6}"),

    DESCRIBE_FMT("位置={0}，字号={1}，背景={2}，封面={3}，副屏={4}", "位置={0}，字型大小={1}，背景={2}，封面={3}，副顯示器={4}", "pos={0}, size={1}, bg={2}, cover={3}, extra displays={4}"),
    SUMMARY_FMT("宽度 {0}% · 字号 {1} · 笔画补偿 {2}", "寬度 {0}% · 字型大小 {1} · 筆畫補償 {2}", "width {0}% · size {1} · stroke {2}"),

    ON("开", "開", "on"),
    OFF("关", "關", "off"),
    LYRICS_COPIED(
        "已复制当前歌词（LRC 格式，含时间戳）",
        "已複製目前歌詞（LRC 格式，含時間戳）",
        "Lyrics copied (LRC with timestamps)"
    ),
    LYRICS_EMPTY("当前没有可复制的歌词", "目前沒有可複製的歌詞", "No lyrics to copy"),
    CLIPBOARD_FAILED("无法访问剪贴板", "無法存取剪貼簿", "Clipboard unavailable"),
    OFFSET_REMEMBERED(
        "已为这首歌记住偏移 {0}ms",
        "已為這首歌記住偏移 {0}ms",
        "Saved an offset of {0} ms for this song"
    ),
    OFFSET_CLEARED(
        "已清除这首歌的专属偏移，改为跟随全局设置",
        "已清除這首歌的專屬偏移，改為跟隨全域設定",
        "Cleared this song's offset; it follows the global setting again"
    ),
    OFFSET_NO_SONG("还没开始播放，无法记录偏移", "還沒開始播放，無法記錄偏移", "Nothing is playing yet"),
    LYRIC_FILE_TITLE("选择歌词文件", "選擇歌詞檔案", "Choose lyric file"),
    LYRIC_FILE_FILTER("歌词文件", "歌詞檔案", "Lyric files"),
    LYRIC_FILE_SET("已改用 {0}", "已改用 {0}", "Now using {0}"),
    LYRIC_FILE_CLEARED("已清除手动歌词，回到内嵌 / 同名 .lrc", "已清除手動歌詞，回到內嵌 / 同名 .lrc", "Manual lyric cleared"),
    LYRIC_FILE_NONE("这首歌没有手动指定的歌词", "這首歌沒有手動指定的歌詞", "No manual lyric for this song"),
    OFFSET_ALL_CLEARED(
        "已清除全部 {0} 首歌的专属偏移",
        "已清除全部 {0} 首歌的專屬偏移",
        "Cleared the per-song offsets of all {0} songs"
    ),
    DIAG_COPIED(
        "诊断信息已复制到剪贴板（只读内存，不落盘、不上传）",
        "診斷資訊已複製到剪貼簿（唯讀記憶體，不落盤、不上傳）",
        "Diagnostics copied to clipboard (memory only, nothing written or uploaded)"
    ),
    DIAG_COPY_FAILED(
        "无法访问剪贴板，诊断信息已打印到宿主控制台",
        "無法存取剪貼簿，診斷資訊已列印到宿主主控台",
        "Clipboard unavailable; diagnostics printed to the host console"
    ),
    NONE("无", "無", "none");

    fun text(lang: AppLanguage): String = when (lang) {
        AppLanguage.ZH_CN -> zhCN
        AppLanguage.ZH_TW -> zhTW
        AppLanguage.EN -> en
        AppLanguage.SYSTEM -> text(AppLanguage.of(Locale.getDefault()))
    }
}

/** 取文本用的入口：[language] 由设置快照写入，[t] 按当前生效语言取字符串。 */
object I18n {

    @Volatile
    var language: AppLanguage = AppLanguage.SYSTEM

    /** 实际生效语言（把 SYSTEM 解析成系统语言）。 */
    fun effective(): AppLanguage {
        val l = language
        return if (l == AppLanguage.SYSTEM) AppLanguage.of(Locale.getDefault()) else l
    }

    fun t(str: Str): String = str.text(effective())

    /** 带占位符版本：`{0}`、`{1}`…… 按 [args] 顺序替换。 */
    fun t(str: Str, vararg args: Any): String {
        var s = str.text(effective())
        for ((i, a) in args.withIndex()) {
            s = s.replace("{$i}", a.toString())
        }
        return s
    }
}