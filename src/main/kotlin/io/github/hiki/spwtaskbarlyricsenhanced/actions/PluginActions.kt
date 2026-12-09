package io.github.hiki.spwtaskbarlyricsenhanced.actions

import io.github.hiki.spwtaskbarlyricsenhanced.config.SettingsBackup
import javax.swing.filechooser.FileNameExtensionFilter
import javax.swing.SwingUtilities
import javax.swing.JFileChooser
import io.github.hiki.spwtaskbarlyricsenhanced.Diag
import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.PluginRuntime
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LrcExport
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.SongLyricFiles
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.SongOffsets
import com.xuncorp.spw.workshop.api.WorkshopApi

/**
 * 配置界面按钮的入口。
 *
 * preference_config.json 的 `on_click` 只能指向「公开、静态、无参」的方法，
 * 所以这里用伴生对象配合 @JvmStatic 暴露真正的静态方法。
 */
class PluginActions {
    companion object {

        @JvmStatic
        fun restartRenderer() {
            if (PluginRuntime.restart()) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESTART_DONE) + PluginRuntime.describe(),
                    WorkshopApi.Ui.ToastType.Success
                )
            } else {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESTART_FAILED) + PluginRuntime.describe(),
                    WorkshopApi.Ui.ToastType.Error
                )
            }
        }

        @JvmStatic
        fun showStatus() {
            WorkshopApi.ui.toast(PluginRuntime.describe(), WorkshopApi.Ui.ToastType.Success)
        }

        /**
         * 把「当前状态 + 最近事件」复制到剪贴板。
         *
         * 排查时序类问题（切歌卡顿、加载慢、闪一下）靠口述没用——现场只发生一次。
         * 这里只读内存里的环形缓冲，不写任何文件、不发网络。
         */
        @JvmStatic
        fun copyDiagnostics() {
            val configs = runCatching {
                PluginRuntime.settingsObject()?.configFileDiagnostics()
            }.getOrNull()
            val text = PluginRuntime.describe() + "\n" + (configs ?: "") + "\n" + Diag.dump()
            val ok = setClipboard(text)
            WorkshopApi.ui.toast(
                I18n.t(if (ok) Str.DIAG_COPIED else Str.DIAG_COPY_FAILED),
                if (ok) WorkshopApi.Ui.ToastType.Success else WorkshopApi.Ui.ToastType.Error
            )
            // 剪贴板不可用时至少把内容打到宿主控制台，用户仍能拿到
            if (!ok) {
                println(text)
            }
        }

        /** 把当前歌词按 LRC 导出到剪贴板：带时间戳，双语会写成同时间戳的两行。 */
        @JvmStatic
        fun copyLyrics() {
            val (song, lines, _) = LyricsStore.contentSnapshot()
            if (song == null || lines.isEmpty()) {
                WorkshopApi.ui.toast(I18n.t(Str.LYRICS_EMPTY), WorkshopApi.Ui.ToastType.Error)
                return
            }
            val text = LrcExport.format(lines, song.title, song.artist)
            val ok = setClipboard(text)
            WorkshopApi.ui.toast(
                I18n.t(if (ok) Str.LYRICS_COPIED else Str.CLIPBOARD_FAILED),
                if (ok) WorkshopApi.Ui.ToastType.Success else WorkshopApi.Ui.ToastType.Error
            )
            if (!ok) {
                println(text)
            }
        }

        /**
         * 把当前设置的「歌词偏移」记成这首歌的专属偏移。
         *
         * 记录之后换曲会自动套用，不再需要每次手动拖滑块；
         * 与全局偏移的关系见 [SongOffsets] 的说明（本曲记录优先，不叠加）。
         */
        @JvmStatic
        fun rememberSongOffset() {
            val song = LyricsStore.song
            if (song == null) {
                WorkshopApi.ui.toast(I18n.t(Str.OFFSET_NO_SONG), WorkshopApi.Ui.ToastType.Error)
                return
            }
            val offset = PluginRuntime.effectiveSettings().lyricOffsetMs
            SongOffsets.put(song.key, offset)
            WorkshopApi.ui.toast(
                I18n.t(Str.OFFSET_REMEMBERED, offset),
                WorkshopApi.Ui.ToastType.Success
            )
        }

        /** 把当前全部设置导出成一份纯文本备份。 */
        @JvmStatic
        fun exportSettings() {
            val settings = PluginRuntime.settingsObject()
            if (settings == null) {
                WorkshopApi.ui.toast(I18n.t(Str.SEARCH_NOT_ACTIVE), WorkshopApi.Ui.ToastType.Warning)
                return
            }
            SwingUtilities.invokeLater {
                val chooser = JFileChooser()
                chooser.dialogTitle = I18n.t(Str.BACKUP_EXPORT_TITLE)
                chooser.fileSelectionMode = JFileChooser.FILES_ONLY
                chooser.fileFilter = FileNameExtensionFilter(I18n.t(Str.BACKUP_FILTER), "txt")
                chooser.selectedFile = java.io.File("spw-taskbar-lyrics-settings.txt")
                if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return@invokeLater
                val target = chooser.selectedFile ?: return@invokeLater
                val ok = runCatching {
                    target.writeText(SettingsBackup.exportText(settings), Charsets.UTF_8)
                }.isSuccess
                WorkshopApi.ui.toast(
                    I18n.t(if (ok) Str.BACKUP_EXPORTED else Str.BACKUP_FAILED, target.name),
                    if (ok) WorkshopApi.Ui.ToastType.Success else WorkshopApi.Ui.ToastType.Warning
                )
            }
        }

        /** 打开主题预设窗（保存/应用/删除/导入/导出）。 */
        @JvmStatic
        fun openThemePresets() {
            io.github.hiki.spwtaskbarlyricsenhanced.ui.ThemePresetsDialog.open()
        }

        /** 从文本备份恢复设置（会覆盖当前七组设置）。 */
        @JvmStatic
        fun importSettings() {
            val settings = PluginRuntime.settingsObject()
            if (settings == null) {
                WorkshopApi.ui.toast(I18n.t(Str.SEARCH_NOT_ACTIVE), WorkshopApi.Ui.ToastType.Warning)
                return
            }
            SwingUtilities.invokeLater {
                val chooser = JFileChooser()
                chooser.dialogTitle = I18n.t(Str.BACKUP_IMPORT_TITLE)
                chooser.fileSelectionMode = JFileChooser.FILES_ONLY
                chooser.fileFilter = FileNameExtensionFilter(I18n.t(Str.BACKUP_FILTER), "txt")
                if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@invokeLater
                val source = chooser.selectedFile ?: return@invokeLater
                val confirm = javax.swing.JOptionPane.showConfirmDialog(
                    null,
                    I18n.t(Str.BACKUP_IMPORT_CONFIRM),
                    I18n.t(Str.BACKUP_IMPORT_TITLE),
                    javax.swing.JOptionPane.YES_NO_OPTION
                )
                if (confirm != javax.swing.JOptionPane.YES_OPTION) return@invokeLater
                val applied = runCatching {
                    SettingsBackup.importText(settings, source.readText(Charsets.UTF_8))
                }.getOrDefault(0)
                if (applied > 0) PluginRuntime.reloadSettings()
                WorkshopApi.ui.toast(
                    I18n.t(
                        if (applied > 0) Str.BACKUP_IMPORTED else Str.BACKUP_FAILED,
                        applied.toString()
                    ),
                    if (applied > 0) WorkshopApi.Ui.ToastType.Success else WorkshopApi.Ui.ToastType.Warning
                )
            }
        }

        /** 给当前歌曲选一份歌词文件（优先级最高，压过内嵌与同名 .lrc）。 */
        @JvmStatic
        fun chooseLyricFile() {
            val song = LyricsStore.song
            if (song == null) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.OFFSET_NO_SONG),
                    WorkshopApi.Ui.ToastType.Warning
                )
                return
            }
            SwingUtilities.invokeLater {
                val chooser = JFileChooser()
                chooser.dialogTitle = I18n.t(Str.LYRIC_FILE_TITLE)
                chooser.fileSelectionMode = JFileChooser.FILES_ONLY
                chooser.fileFilter = FileNameExtensionFilter(
                    I18n.t(Str.LYRIC_FILE_FILTER), "lrc", "txt"
                )
                LyricsStore.currentManualLyricFile()?.let { chooser.selectedFile = it }
                if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@invokeLater
                val chosen = chooser.selectedFile ?: return@invokeLater
                SongLyricFiles.put(song.key, chosen)
                LyricsStore.reloadCurrentLyrics()
                WorkshopApi.ui.toast(
                    I18n.t(Str.LYRIC_FILE_SET, chosen.name),
                    WorkshopApi.Ui.ToastType.Success
                )
            }
        }

        /** 清除当前歌曲手动指定的歌词文件，回到内嵌 / 同名 .lrc。 */
        @JvmStatic
        fun clearLyricFile() {
            val song = LyricsStore.song
            if (song == null) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.OFFSET_NO_SONG),
                    WorkshopApi.Ui.ToastType.Warning
                )
                return
            }
            if (SongLyricFiles.rawPath(song.key) == null) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.LYRIC_FILE_NONE),
                    WorkshopApi.Ui.ToastType.Warning
                )
                return
            }
            SongLyricFiles.remove(song.key)
            LyricsStore.reloadCurrentLyrics()
            WorkshopApi.ui.toast(
                I18n.t(Str.LYRIC_FILE_CLEARED),
                WorkshopApi.Ui.ToastType.Success
            )
        }

        /** 清掉所有歌曲的专属偏移。 */
        @JvmStatic
        fun clearAllSongOffsets() {
            val count = SongOffsets.count()
            SongOffsets.clearAll()
            WorkshopApi.ui.toast(
                I18n.t(Str.OFFSET_ALL_CLEARED, count),
                WorkshopApi.Ui.ToastType.Success
            )
        }

        /** 清掉这首歌的专属偏移，回到全局设置。 */
        @JvmStatic
        fun clearSongOffset() {
            val song = LyricsStore.song
            if (song == null) {
                WorkshopApi.ui.toast(I18n.t(Str.OFFSET_NO_SONG), WorkshopApi.Ui.ToastType.Error)
                return
            }
            SongOffsets.remove(song.key)
            WorkshopApi.ui.toast(I18n.t(Str.OFFSET_CLEARED), WorkshopApi.Ui.ToastType.Success)
        }

        private fun setClipboard(text: String): Boolean = try {
            val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
            true
        } catch (_: Throwable) {
            false
        }

        /**
         * 重置所有设置。把全部六组配置写回默认值，然后重建窗口。
         *
         * 没有二次确认的入口可用（宿主的按钮点击没有再弹窗的能力），
         * 所以界面上那句说明里写了「立即生效、不可撤销」。
         *
         * ⚠️ 宿主配置页不会自动刷新：它在打开时把值读进自己的状态，之后既不订阅
         * 配置变更（全宿主只有 ConfigManager 接口/实现引用 addConfigChangeListener），
         * 也不会重新 reload（JsonConfigHelper 只在构造时 reload 一次）。
         * 所以这里**必须**在提示里让用户关掉再打开，否则看起来像"点了没反应"。
         */
        @JvmStatic
        fun resetToDefaults() {
            val ok = PluginRuntime.resetSettings()
            if (ok) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESET_DONE) + PluginRuntime.defaultsSummary() + I18n.t(Str.RESET_TAIL),
                    WorkshopApi.Ui.ToastType.Success
                )
            } else {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESET_FAILED),
                    WorkshopApi.Ui.ToastType.Error
                )
            }
        }
    }
}
