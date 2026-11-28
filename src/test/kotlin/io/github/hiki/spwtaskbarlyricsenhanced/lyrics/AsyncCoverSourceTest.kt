package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.image.BufferedImage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AsyncCoverSourceTest {

    private fun image() = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)

    @Test
    fun `slow decode does not block the caller and caches the result`() {
        val release = CountDownLatch(1)
        val ready = CountDownLatch(1)
        val calls = AtomicInteger()
        val expected = image()
        val source = AsyncCoverSource({
            calls.incrementAndGet()
            release.await(3, TimeUnit.SECONDS)
            expected
        })
        source.start { ready.countDown() }
        try {
            assertNull(source.get("song"), "解码没完成前必须非阻塞返回 null")
            release.countDown()
            assertTrue(ready.await(3, TimeUnit.SECONDS), "解码完成应回调唤醒")
            assertEquals(expected, source.get("song"))
            assertEquals(1, calls.get(), "结果应缓存，不重复解码")
        } finally {
            release.countDown()
            source.clear()
        }
    }

    @Test
    fun `failed decode is throttled and retries later`() {
        val now = AtomicLong()
        val calls = AtomicInteger()
        val done = LinkedBlockingQueue<Boolean>()
        val expected = image()
        val source = AsyncCoverSource({
            if (calls.incrementAndGet() == 1) error("boom")
            expected
        }, now::get)
        source.start { done.add(true) }
        try {
            assertNull(source.get("song"))
            assertEquals(true, done.poll(3, TimeUnit.SECONDS))
            repeat(20) { assertNull(source.get("song"), "失败结果在重试窗口内不重试") }
            assertEquals(1, calls.get())
            now.set(6_000_000_000L) // 过了 5 秒重试窗口
            assertNull(source.get("song"))
            assertEquals(true, done.poll(3, TimeUnit.SECONDS))
            assertEquals(expected, source.get("song"))
            assertEquals(2, calls.get())
        } finally {
            source.clear()
        }
    }

    @Test
    fun `clear disables the source and invalidates in flight work`() {
        val calls = AtomicInteger()
        val source = AsyncCoverSource({
            calls.incrementAndGet()
            image()
        })
        source.clear()
        assertNull(source.get("song"))
        Thread.sleep(200)
        assertEquals(0, calls.get(), "停用后不应再有解码任务")
    }
}