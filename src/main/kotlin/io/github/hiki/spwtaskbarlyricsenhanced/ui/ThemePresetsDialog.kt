package io.github.hiki.spwtaskbarlyricsenhanced.ui

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.PluginRuntime
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.config.ThemePresets
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import javax.swing.BorderFactory
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * 主题预设窗：外观类设置（布局/字体/背景/封面/频谱）存成命名预设，
 * 可应用、另存、删除，也可导入/导出 `.txt` 分享。
 *
 * 行为类设置（语言、点击手势、歌词源、工具）不属于主题，导入时不会被动到。
 */
object ThemePresetsDialog {

    private var frame: JFrame? = null
    private val model = DefaultListModel<String>()

    /** 供配置按钮 on_click 调用（必须是公开静态无参）。 */
    @JvmStatic
    fun open() {
        SwingUtilities.invokeLater { show() }
    }

    private fun settings() = PluginRuntime.settingsObject()

    private fun themeDir() = settings()?.let { ThemePresets.themeDir(it) }

    private fun refresh() {
        model.clear()
        val dir = themeDir() ?: return
        runCatching {
            Files.list(dir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".txt") }
                    .map { it.fileName.toString().removeSuffix(".txt") }
                    .sorted()
                    .forEach { model.addElement(it) }
            }
        }
    }

    private fun show() {
        frame?.let {
            it.toFront()
            return
        }
        val f = JFrame(I18n.t(Str.THEME_TITLE))
        f.defaultCloseOperation = JFrame.DISPOSE_ON_CLOSE
        f.contentPane.layout = BorderLayout(10, 10)
        (f.contentPane as JPanel).border =
            BorderFactory.createEmptyBorder(12, 12, 12, 12)

        f.add(JLabel(I18n.t(Str.THEME_HINT)), BorderLayout.NORTH)
        val list = JList(model)
        list.selectionMode = ListSelectionModel.SINGLE_SELECTION
        f.add(JScrollPane(list), BorderLayout.CENTER)

        val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
        fun add(text: String, action: () -> Unit) {
            val b = JButton(text)
            b.addActionListener { runCatching(action) }
            buttons.add(b)
        }
        add(I18n.t(Str.THEME_APPLY)) {
            val name = list.selectedValue ?: return@add
            val dir = themeDir() ?: return@add
            val s = settings() ?: return@add
            val text = Files.readString(dir.resolve("$name.txt"), StandardCharsets.UTF_8)
            val applied = ThemePresets.apply(s, text)
            if (applied > 0) PluginRuntime.reloadSettings()
            JOptionPane.showMessageDialog(
                f, I18n.t(Str.THEME_APPLIED, applied.toString()), f.title,
                JOptionPane.INFORMATION_MESSAGE
            )
        }
        add(I18n.t(Str.THEME_SAVE)) {
            val s = settings() ?: return@add
            val dir = themeDir() ?: return@add
            val raw = JOptionPane.showInputDialog(f, I18n.t(Str.THEME_NAME_HINT))
                ?: return@add
            val name = ThemePresets.sanitizeName(raw)
            Files.writeString(
                dir.resolve("$name.txt"), ThemePresets.exportCurrent(s),
                StandardCharsets.UTF_8
            )
            refresh()
        }
        add(I18n.t(Str.THEME_DELETE)) {
            val name = list.selectedValue ?: return@add
            val dir = themeDir() ?: return@add
            if (JOptionPane.showConfirmDialog(
                    f, I18n.t(Str.THEME_DELETE_CONFIRM, name), f.title,
                    JOptionPane.YES_NO_OPTION
                ) != JOptionPane.YES_OPTION
            ) return@add
            runCatching { Files.deleteIfExists(dir.resolve("$name.txt")) }
            refresh()
        }
        add(I18n.t(Str.THEME_EXPORT)) {
            val s = settings() ?: return@add
            val chooser = JFileChooser()
            chooser.dialogTitle = I18n.t(Str.THEME_EXPORT)
            chooser.fileFilter = FileNameExtensionFilter("theme (txt)", "txt")
            chooser.selectedFile = java.io.File("spw-taskbar-lyrics-theme.txt")
            if (chooser.showSaveDialog(f) != JFileChooser.APPROVE_OPTION) return@add
            val target = chooser.selectedFile ?: return@add
            target.writeText(ThemePresets.exportCurrent(s), StandardCharsets.UTF_8)
        }
        add(I18n.t(Str.THEME_IMPORT)) {
            val s = settings() ?: return@add
            val chooser = JFileChooser()
            chooser.dialogTitle = I18n.t(Str.THEME_IMPORT)
            chooser.fileFilter = FileNameExtensionFilter("theme (txt)", "txt")
            if (chooser.showOpenDialog(f) != JFileChooser.APPROVE_OPTION) return@add
            val source = chooser.selectedFile ?: return@add
            val applied = ThemePresets.apply(
                s, source.readText(StandardCharsets.UTF_8)
            )
            if (applied > 0) PluginRuntime.reloadSettings()
            JOptionPane.showMessageDialog(
                f, I18n.t(Str.THEME_APPLIED, applied.toString()), f.title,
                JOptionPane.INFORMATION_MESSAGE
            )
        }
        f.add(buttons, BorderLayout.SOUTH)
        f.minimumSize = Dimension(420, 320)
        f.pack()
        f.setLocationRelativeTo(null)
        f.isVisible = true
        f.addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowClosed(e: java.awt.event.WindowEvent?) {
                frame = null
            }
        })
        frame = f
        refresh()
    }
}
