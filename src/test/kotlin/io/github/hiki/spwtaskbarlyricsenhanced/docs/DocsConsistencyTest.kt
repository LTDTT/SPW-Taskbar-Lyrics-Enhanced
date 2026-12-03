package io.github.hiki.spwtaskbarlyricsenhanced.docs

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 文档与代码的**一致性检查**。
 *
 * 这类漂移在本仓库真实发生过，而且都是 README 一侧过时：
 * - 「配置参考」表整张用的是**旧项目**的键名（`text.textSize`、`align.horizontalAlign`…），
 *   而实际键是 `typography.fontSize`、`general.anchor`…；
 * - 逐字歌词声称支持 **TTML**，但代码里没有任何 TTML 解析器；
 * - 测试数量写着 121，实际已经 201。
 *
 * 这个测试把三件事钉住：键名必须真实存在、测试数量必须与实际的 `@Test` 一致、
 * 不能再出现没有实现的说法。
 */
class DocsConsistencyTest {

    private val root = File(".")

    private val readmes = listOf(
        "README.md",
        "docs/i18n/README.en.md",
        "docs/i18n/README.zh-TW.md",
        "docs/i18n/README.ja.md"
    )

    private fun read(name: String): String = File(root, name).readText()

    /** `preference_config.json` 里所有真实的键。 */
    private fun configKeys(): Set<String> {
        val text = File(root, "src/main/resources/preference_config.json").readText()
        return Regex(""""key":\s*"([^"]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .toSet()
    }

    /** 源码里实际的测试数量。 */
    private fun actualTestCount(): Int {
        val dir = File(root, "src/test")
        return dir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .sumOf { file -> Regex("""@Test\b""").findAll(file.readText()).count() }
    }

    @Test
    fun `every config key mentioned in the READMEs really exists`() {
        val keys = configKeys()
        assertTrue(keys.size > 40, "解析出的配置键太少（${keys.size}），检查 JSON 结构是否变了")

        val problems = ArrayList<String>()
        for (name in readmes) {
            val text = read(name)
            for (line in text.lines()) {
                // 只看表格行；只取形如 group.key 的反引号标识，跳过 *.json
                if (!line.trimStart().startsWith("|")) continue
                for (m in Regex("""`([a-z][A-Za-z0-9]*\.[A-Za-z0-9]+)`""").findAll(line)) {
                    val key = m.groupValues[1]
                    if (key.endsWith(".json")) continue
                    if (key !in keys) problems.add("$name: `$key`")
                }
            }
        }
        assertEquals(emptyList(), problems, "README 里出现了不存在的配置键（键名漂移）：$problems")
    }

    @Test
    fun `test count claims match the real number of tests`() {
        val actual = actualTestCount()
        val problems = ArrayList<String>()
        for (name in readmes) {
            val m = Regex("""\*\*(\d+)\s*(?:项测试|項測試|tests|項目のテスト)\*\*""").find(read(name))
            assertTrue(m != null, "$name 里找不到测试数量的声明（格式变了？）")
            val claimed = m!!.groupValues[1].toInt()
            if (claimed != actual) problems.add("$name 写的是 $claimed，实际 $actual")
        }
        assertEquals(emptyList(), problems, "测试数量声明与实际不一致：$problems")
    }

    @Test
    fun `no README claims a format that has no implementation`() {
        // 这条曾经抓到一个真问题：README 声称支持 TTML，而代码里根本没有解析器。
        // 现在 TTML 已实现（TtmlParser），规则改成「声称就得有实现」：
        // 以后谁再写一个没有代码支撑的格式名，这里就红。
        val claimsToImpl = mapOf(
            "TTML" to "src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/lyrics/TtmlParser.kt",
            "YRC" to "src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/lyrics/LyricsSource.kt",
            "APEv2" to "src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/lyrics/ApeTags.kt",
            "Ogg" to "src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/lyrics/OggTags.kt"
        )
        for (name in readmes) {
            val text = read(name)
            for ((claim, impl) in claimsToImpl) {
                if (!text.contains(claim)) continue
                assertTrue(
                    File(impl).isFile,
                    "$name 声称支持 $claim，但实现文件不存在：$impl"
                )
            }
        }
    }

    @Test
    fun `group table lists every config file`() {
        val files = listOf(
            "general.json", "display.json", "typography.json",
            "appearance.json", "cover.json", "viz.json", "secondary.json"
        )
        for (name in readmes) {
            val text = read(name)
            // 只检查「配置总览」那张表：它应当引用全部 7 个配置文件
            val section = text.substringAfter("general.json", "")
            for (f in files) {
                assertTrue(
                    section.contains(f) || text.substringBefore("## 🏗️").contains(f) ||
                        text.substringBefore("## ✨").contains(f),
                    "$name 的配置总览表没有提到 $f"
                )
            }
        }
    }
}
