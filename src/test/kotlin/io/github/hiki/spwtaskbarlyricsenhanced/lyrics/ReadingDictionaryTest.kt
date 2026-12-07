package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 内置读音表（JMdict 精简版）。
 *
 * 这是「完整罗马音」的数据来源：22 万条含汉字的词条，运行时以紧凑字节表 + 二分查找
 * 读取，不展开成 String 对象。
 */
class ReadingDictionaryTest {

    @BeforeTest
    fun setUp() {
        ReadingDictionary.resetForTest()
    }

    @AfterTest
    fun tearDown() {
        ReadingDictionary.resetForTest()
    }

    @Test
    fun `packaged table loads with full coverage`() {
        assertTrue(ReadingDictionary.isAvailable(), "内置读音表应能加载")
        assertTrue(
            ReadingDictionary.entryCount > 200_000,
            "词条数异常：${ReadingDictionary.entryCount}"
        )
    }

    @Test
    fun `looks up kanji words`() {
        assertEquals("おんがく", ReadingDictionary.lookup("音楽"))
        assertNotNull(ReadingDictionary.lookup("空"))
        assertNull(ReadingDictionary.lookup("これは存在しない語"))
    }

    @Test
    fun `annotates kanji and keeps kana`() {
        val annotated = ReadingDictionary.annotate("この空の青さ")
        // 单字读音来自 KANJIDIC2 的首选训读：空 → そら
        assertTrue(annotated.startsWith("このそら"), "应把「空」读成そら：$annotated")
        assertTrue(annotated.contains("の"), "假名应原样保留：$annotated")
        assertTrue(!annotated.contains('空'), "查到的汉字不应残留：$annotated")
    }

    @Test
    fun `constant words are looked up as whole words`() {
        // 「所為」在 JMdict 里是一个词，读音可能与单字不同；整词查得到就不拆
        val reading = ReadingDictionary.lookup("所為")
        assertNotNull(reading)
        assertEquals(reading, ReadingDictionary.annotate("所為"))
    }

    @Test
    fun `per char annotation splits readings across kanji`() {
        val annotations = ReadingDictionary.perCharAnnotations("所為")
        assertNotNull(annotations)
        assertEquals(2, annotations!!.size)
        assertNotNull(annotations[0])
        assertNotNull(annotations[1])
        assertEquals(ReadingDictionary.lookup("所為"), annotations.joinToString(""))
    }

    @Test
    fun `kana words are not dictionary targets`() {
        val annotations = ReadingDictionary.perCharAnnotations("そらのあお")
        assertNotNull(annotations)
        assertEquals("そらのあお", annotations.joinToString(""))
    }
}
