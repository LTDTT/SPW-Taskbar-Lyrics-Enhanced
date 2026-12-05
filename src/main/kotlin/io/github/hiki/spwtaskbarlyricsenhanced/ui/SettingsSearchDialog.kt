package io.github.hiki.spwtaskbarlyricsenhanced.ui

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.PluginRuntime
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * 设置搜索 + 快速修改窗。
 *
 * 早先这里只是个「告诉你设置在哪一组」的只读列表——既然还得回设置页自己翻，
 * 那它就没有存在意义。现在：搜到之后直接**就地修改**，写回配置文件并立即生效，
 * 不用再去七组里逐项找。
 *
 * 宿主的设置页是播放器渲染的，插件插不进搜索栏，所以窗口自建。
 */
object SettingsSearchDialog {

    private var frame: JFrame? = null
    private var catalog: List<SettingEntry> = emptyList()
    private var filtered: List<SettingEntry> = emptyList()

    /** 供配置按钮 on_click 调用（必须是公开静态无参）。 */
    @JvmStatic
    fun open() {
        SwingUtilities.invokeLater { show() }
    }

    private fun currentValue(entry: SettingEntry): String {
        val settings = PluginRuntime.settingsObject() ?: return entry.default
        return settings.readRaw(entry.key, entry.type, entry.default)
    }

    private fun show() {
        frame?.let {
            it.toFront()
            return
        }
        catalog = loadCatalog()
        filtered = catalog

        val model = DefaultListModel<Int>()
        val list = JList(model)
        list.font = list.font.deriveFont(13f)

        val query = JTextField()
        query.toolTipText = I18n.t(Str.SEARCH_HINT)
        query.accessibleContext.accessibleName = I18n.t(Str.SEARCH_HINT)

        val status = JLabel(" ")
        status.font = status.font.deriveFont(12f)

        val summary = JLabel(" ")
        summary.font = summary.font.deriveFont(12f)

        val editorHost = JPanel(BorderLayout())
        val apply = JButton(I18n.t(Str.SEARCH_APPLY))
        apply.isEnabled = false

        var selected: SettingEntry? = null

        fun refreshList() {
            val q = query.text
            filtered = SettingsCatalog.search(catalog, q)
            model.clear()
            filtered.forEach { idx -> model.addElement(catalog.indexOf(idx)) }
            if (filtered.isNotEmpty()) {
                list.selectedIndex = 0
            } else {
                selected = null
                editorHost.removeAll()
                summary.text = " "
                apply.isEnabled = false
                editorHost.revalidate()
                editorHost.repaint()
            }
        }

        fun buildEditor(entry: SettingEntry) {
            editorHost.removeAll()
            // 每次重建编辑器都要清掉旧的监听：否则「应用」会依次触发历史上所有条目
            for (listener in apply.actionListeners) apply.removeActionListener(listener)
            summary.text = if (entry.summary.isEmpty()) entry.title else entry.summary
            apply.isEnabled = entry.editable && entry.key.isNotEmpty()
            if (!entry.editable) {
                editorHost.add(JLabel(I18n.t(Str.SEARCH_NOT_EDITABLE)), BorderLayout.CENTER)
            } else {
                when (entry.type) {
                    "switch" -> {
                        val box = JCheckBox(I18n.t(Str.SEARCH_ENABLED))
                        box.isSelected = currentValue(entry) == "true"
                        editorHost.add(box, BorderLayout.CENTER)
                        apply.addActionListener {
                            saved(entry, box.isSelected.toString(), status)
                            refreshList()
                        }
                    }

                    "list" -> {
                        val combo = JComboBox(entry.entries.toTypedArray())
                        val current = currentValue(entry)
                        val at = entry.entryValues.indexOf(current)
                        combo.selectedIndex = if (at >= 0) at else 0
                        editorHost.add(combo, BorderLayout.CENTER)
                        apply.addActionListener {
                            val value = entry.entryValues.getOrNull(combo.selectedIndex) ?: current
                            saved(entry, value, status)
                            refreshList()
                        }
                    }

                    else -> {
                        val input = JTextField(currentValue(entry))
                        editorHost.add(input, BorderLayout.CENTER)
                        apply.addActionListener {
                            saved(entry, input.text.trim(), status)
                            refreshList()
                        }
                    }
                }
            }
            editorHost.revalidate()
            editorHost.repaint()
        }

        list.addListSelectionListener {
            if (it.valueIsAdjusting) return@addListSelectionListener
            val idx = list.selectedIndex
            val entry = filtered.getOrNull(idx) ?: return@addListSelectionListener
            selected = entry
            buildEditor(entry)
        }

        query.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = refreshList()
            override fun removeUpdate(e: DocumentEvent) = refreshList()
            override fun changedUpdate(e: DocumentEvent) = refreshList()
        })
        query.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ESCAPE) frame?.dispose()
                if (e.keyCode == KeyEvent.VK_DOWN) {
                    list.selectedIndex = (list.selectedIndex + 1).coerceAtMost(model.size() - 1)
                }
                if (e.keyCode == KeyEvent.VK_UP) {
                    list.selectedIndex = (list.selectedIndex - 1).coerceAtLeast(0)
                }
            }
        })

        // 列表显示：组 · 标题 = 当前值
        list.cellRenderer = object : javax.swing.DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                l: JList<*>, value: Any?, index: Int, selected: Boolean, focused: Boolean
            ): java.awt.Component {
                val entry = catalog.getOrNull((value as? Int) ?: -1)
                val text = if (entry == null) {
                    ""
                } else {
                    val shown = when (entry.type) {
                        "switch" -> if (currentValue(entry) == "true") "开" else "关"
                        "list" -> {
                            val v = currentValue(entry)
                            entry.entries.getOrNull(entry.entryValues.indexOf(v)) ?: v
                        }
                        "button" -> ""
                        else -> currentValue(entry)
                    }
                    "${entry.group}  ·  ${entry.title}" + if (shown.isEmpty()) "" else "   [$shown]"
                }
                return super.getListCellRendererComponent(l, text, index, selected, focused)
            }
        }

        val detail = JPanel(BorderLayout())
        detail.border = BorderFactory.createEmptyBorder(6, 8, 6, 8)
        val bottom = JPanel(BorderLayout())
        bottom.add(editorHost, BorderLayout.CENTER)
        bottom.add(apply, BorderLayout.EAST)
        detail.add(summary, BorderLayout.NORTH)
        detail.add(bottom, BorderLayout.CENTER)
        detail.add(status, BorderLayout.SOUTH)

        val top = JPanel(FlowLayout(FlowLayout.LEFT, 6, 6))
        top.add(query)
        query.columns = 30

        refreshList()

        val f = JFrame(I18n.t(Str.SEARCH_TITLE))
        f.isAlwaysOnTop = true
        f.defaultCloseOperation = javax.swing.WindowConstants.DISPOSE_ON_CLOSE
        f.layout = BorderLayout()
        f.add(top, BorderLayout.NORTH)
        f.add(JScrollPane(list), BorderLayout.CENTER)
        f.add(detail, BorderLayout.SOUTH)
        f.size = Dimension(620, 520)
        f.setLocationRelativeTo(null)
        f.addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowClosed(e: java.awt.event.WindowEvent) {
                frame = null
            }
        })
        frame = f
        f.isVisible = true
        query.requestFocusInWindow()
    }

    private fun saved(entry: SettingEntry, value: String, status: JLabel) {
        val settings = PluginRuntime.settingsObject()
        if (settings == null) {
            status.text = I18n.t(Str.SEARCH_NOT_ACTIVE)
            return
        }
        val ok = settings.writeRaw(entry.key, entry.type, value)
        val applied = ok && PluginRuntime.reloadSettings()
        status.text = if (applied) I18n.t(Str.SEARCH_SAVED) else I18n.t(Str.SEARCH_SAVE_FAILED)
    }

    private fun loadCatalog(): List<SettingEntry> {
        val raw = SettingsSearchDialog::class.java
            .getResourceAsStream("/preference_config.json")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: return emptyList()
        return SettingsCatalog.parse(raw)
    }
}
