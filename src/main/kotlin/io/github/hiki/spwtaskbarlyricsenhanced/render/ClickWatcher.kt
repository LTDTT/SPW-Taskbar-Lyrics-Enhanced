package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.Diag
import io.github.hiki.spwtaskbarlyricsenhanced.actions.ClickActions
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore

/**
 * 点击 / 手势监听线程。
 *
 * 从 [TaskbarRenderer] 里拆出来的独立组件：渲染循环只负责画，指针轮询、命中测试、
 * 手势识别与动作派发都在这里。这样渲染器能专注于帧调度，指针逻辑也能单独演进。
 *
 * 线程以 10ms（按下）/20ms（空闲）轮询，窗口始终点击穿透、不挡任务栏。
 */
internal class ClickWatcher(
    private val win: TaskbarLayerWindow,
    private val painter: LyricsPainter,
    private val settingsProvider: () -> RenderSettings,
    private val isActive: () -> Boolean,
    private val isSecondaryPane: Boolean,
    /** 请求一次切歌推屏：方向、触发时的歌曲 key、指定样式（垂直手势固定上推）。 */
    private val requestPush: (dir: Int, oldSongKey: String?, style: SwipeAnimation?) -> Unit,
    private val verticalThresholdFor: (Int) -> Int
) {

    fun start() {
        val thread = Thread {
            var threshold = settingsProvider().gestureThresholdPx
            var gesture = PointerGesture(
                swipeThresholdPx = threshold,
                verticalThresholdPx = verticalThresholdFor(threshold)
            )
            // 线程启动时按键若已经按下，这次不算（按下可能发生在窗口之前）
            gesture.prime(Win32.leftButtonDown())
            var s = settingsProvider()
            var tick = 0
            // 全屏遮挡检测缓存（光标不动时复用）
            var fullscreenCovers = false
            var fullscreenX = Int.MIN_VALUE
            var fullscreenY = Int.MIN_VALUE
            var fullscreenCheckedAt = 0L

            while (isActive() && win.isAlive()) {
                if (tick % 8 == 0) {
                    s = settingsProvider()
                }
                tick++
                val effectiveTextClick = s.effectiveClickText()
                val effectiveCoverClick = s.effectiveClickCover()
                val effectiveVizClick = s.effectiveClickViz()
                val clickActive = effectiveTextClick != ClickAction.NONE ||
                    effectiveCoverClick != ClickAction.NONE ||
                    effectiveVizClick != ClickAction.NONE
                val gestureActive = s.gestureEnabled &&
                    (s.swipeRight != ClickAction.NONE || s.swipeLeft != ClickAction.NONE ||
                        s.swipeUp != ClickAction.NONE || s.swipeDown != ClickAction.NONE)
                val on = (clickActive || gestureActive) && win.lastWindowAlpha() > 8
                if (!on) {
                    gesture.reset()
                    Thread.sleep(120L)
                    continue
                }
                if (s.gestureThresholdPx != threshold) {
                    threshold = s.gestureThresholdPx
                    gesture = PointerGesture(
                        swipeThresholdPx = threshold,
                        verticalThresholdPx = verticalThresholdFor(threshold)
                    )
                }

                val down = Win32.leftButtonDown()
                val cursor = Win32.cursorPos()
                val live = runCatching { Win32.rectOf(win.handle()) }.getOrNull()
                val overWindow = cursor != null && live != null &&
                    Win32.pointIn(live, cursor.x, cursor.y)
                // 全屏检测要枚举前台窗口 + 显示器信息：光标不动时 250ms 内复用结果
                val nowMs = System.currentTimeMillis()
                if (cursor != null &&
                    (nowMs - fullscreenCheckedAt >= 250L ||
                        kotlin.math.abs(cursor.x - fullscreenX) > 16 ||
                        kotlin.math.abs(cursor.y - fullscreenY) > 16)
                ) {
                    fullscreenCovers = Win32.coveredByFullscreenForeground(cursor.x, cursor.y)
                    fullscreenX = cursor.x
                    fullscreenY = cursor.y
                    fullscreenCheckedAt = nowMs
                }
                val blockedByFullscreen = cursor != null && fullscreenCovers
                if (!win.isShown() || blockedByFullscreen) {
                    if (blockedByFullscreen) Diag.count("pointer.blocked.fullscreen")
                    else Diag.count("pointer.blocked.hidden")
                    gesture.reset()
                    Thread.sleep(100L)
                    continue
                }
                if (!overWindow) {
                    // 垂直拖动时指针很快离开矮窗口：手势从歌词区域开始就继续跟踪
                    if (!gesture.tracking()) {
                        Diag.count("pointer.blocked.outside")
                        gesture.reset()
                        Thread.sleep(100L)
                        continue
                    }
                }
                // 用实时窗口矩形换算局部坐标：任务栏移动/缩放后旧坐标会偏
                val localX = cursor!!.x - live!!.left
                val localY = cursor.y - live.top
                val regionNow = painter.lastHitRegions()?.regionAt(localX, localY)
                val event = gesture.onPoll(
                    nowMs, down, localX, localY, regionNow, clickActive, gestureActive
                )
                when (event) {
                    is PointerEvent.Click -> {
                        Diag.mark("click", event.region.name)
                        ClickActions.dispatch(
                            when (event.region) {
                                HitRegion.COVER -> effectiveCoverClick
                                HitRegion.VIZ -> effectiveVizClick
                                HitRegion.TEXT -> effectiveTextClick
                            }
                        )
                    }

                    is PointerEvent.Swipe -> {
                        val resolved = GestureActionResolver.horizontal(event.direction, s)
                        if (resolved == null) {
                            // 该方向设置为「不响应」：不动画、不派发
                            requestPush(0, null, null)
                        } else {
                            Diag.mark(
                                "swipe",
                                (if (event.direction > 0) "right:" else "left:") +
                                    resolved.action.name
                            )
                            requestPush(resolved.pushDir, LyricsStore.song?.key, resolved.style)
                            ClickActions.dispatch(resolved.action)
                        }
                    }

                    is PointerEvent.VerticalSwipe -> {
                        val up = event.direction < 0
                        val resolved = GestureActionResolver.vertical(up, s)
                        if (resolved == null) {
                            requestPush(0, null, null)
                        } else {
                            Diag.mark("swipe", (if (up) "up:" else "down:") + resolved.action.name)
                            requestPush(resolved.pushDir, LyricsStore.song?.key, resolved.style)
                            ClickActions.dispatch(resolved.action)
                        }
                    }

                    null -> Unit
                }
                // 空闲时降低轮询频率；按下期间保持 10ms 保证手势跟手
                Thread.sleep(if (down) 10L else 20L)
            }
        }
        thread.isDaemon = true
        thread.name = if (isSecondaryPane) "spw-click-watch-2" else "spw-click-watch"
        thread.start()
    }
}
