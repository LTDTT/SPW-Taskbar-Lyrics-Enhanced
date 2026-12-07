@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.actions

import io.github.hiki.spwtaskbarlyricsenhanced.Diag
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import io.github.hiki.spwtaskbarlyricsenhanced.render.ClickAction
import com.xuncorp.spw.workshop.api.WorkshopApi

/**
 * 任务栏上的「点一下就操作」。
 *
 * 触发区域由绘制端给出（封面 / 歌词 / 频谱），动作由设置决定。
 * 播放器 API 调用放到后台线程：窗口消息循环在渲染线程上跑，绝不能让
 * `pause()` / `next()` 这类跨进程调用把消息泵堵住。
 */
object ClickActions {

    /** 把动作派发到后台线程；返回是否真的执行了（NONE 返回 false）。 */
    fun dispatch(action: ClickAction): Boolean {
        if (action == ClickAction.NONE) return false
        Diag.mark("click", action.name)
        val thread = Thread {
            runCatching { perform(action) }
                .onFailure { Diag.mark("click.fail", it.toString()) }
        }
        thread.isDaemon = true
        thread.name = "spw-click-" + action.name.lowercase()
        thread.start()
        return true
    }

    private fun perform(action: ClickAction) {
        val playback = WorkshopApi.playback
        when (action) {
            ClickAction.PLAY_PAUSE -> if (LyricsStore.playing) playback.pause() else playback.play()
            ClickAction.PREVIOUS -> playback.previous()
            ClickAction.NEXT -> playback.next()
            ClickAction.NONE -> Unit
        }
    }
}
