package io.github.hiki.spwtaskbarlyricsenhanced.ui

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import java.awt.Dimension
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.DefaultListModel
import javax.swing.JFrame
import javax.swing.JList
import javax.swing.JScrollPane
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * 设置搜索窗（宿主配置页是播放器渲染的、插件无法往里加搜索栏，所以自建
 * 一个小窗——与灵动词岛的字体选择窗同思路）。
 *
 * 从 preference_config.json 抽出全部设置项（组 / 名称 / 说明），
 * 输入关键词即时过滤，告诉你想调的东西在哪一组。只读不改值。
 */
object SettingsSearchDialog {

    private data class Item(val group: String, val title: String, val summary: String)

    private var frame: JFrame? = null

    /** 供配置按钮 on_click 调用（必须是公开静态无参）。 */
    @JvmStatic
    fun open() {
        SwingUtilities.invokeLater { show() }
    }

    private fun items(): List<Item> {
        val raw = SettingsSearchDialog::class.java
            .getResourceAsStream("/preference_config.json")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: return emptyList()
        // 组头位置（title + config 配对出现处）
        val groupRegex = Regex("\"title\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"config\"\\s*:\\s*\"[^\"]+\"")
        val groups = groupRegex.findAll(raw).map { it.range.first to it.groupValues[1] }.toList()
        // 扁平 preference 对象（无嵌套花括号），按出现位置归属到最近的组
        val objRegex = Regex("\\{[^{}]*\\}")
        val out = ArrayList<Item>()
        for (m in objRegex.findAll(raw)) {
            val body = m.value
            if (!body.contains("\"type\"")) continue
            val type = field(body, "type") ?: continue
            if (type != "switch" && type != "list" && type != "seekbar" && type != "edittext" && type != "button") continue
            val title = field(body, "title") ?: continue
            val summary = field(body, "summary") ?: ""
            val group = groups.lastOrNull { it.first < m.range.first }?.second ?: ""
            out.add(Item(group, title, summary))
        }
        return out
    }

    private fun field(body: String, name: String): String? =
        Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)

    private fun show() {
        frame?.let {
            it.toFront()
            return
        }
        val all = items()
        val model = DefaultListModel<String>()
        val list = JList(model)
        list.font = list.font.deriveFont(13f)

        val query = JTextField()
        query.toolTipText = I18n.t(Str.SEARCH_HINT)

        fun refresh() {
            val q = query.text.trim().lowercase()
            model.clear()
            for (item in all) {
                if (q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.summary.lowercase().contains(q) ||
                    item.group.lowercase().contains(q)
                ) {
                    model.addElement("${item.group}  →  ${item.title}" + if (item.summary.isNotEmpty()) "\n      ${item.summary}" else "")
                }
            }
        }
        query.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = refresh()
            override fun removeUpdate(e: DocumentEvent) = refresh()
            override fun changedUpdate(e: DocumentEvent) = refresh()
        })
        query.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ESCAPE) frame?.dispose()
            }
        })

        refresh()
        val f = JFrame(I18n.t(Str.SEARCH_TITLE))
        f.isAlwaysOnTop = true
        f.defaultCloseOperation = javax.swing.WindowConstants.DISPOSE_ON_CLOSE
        f.add(query, java.awt.BorderLayout.NORTH)
        f.add(JScrollPane(list), java.awt.BorderLayout.CENTER)
        f.size = Dimension(560, 460)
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
}