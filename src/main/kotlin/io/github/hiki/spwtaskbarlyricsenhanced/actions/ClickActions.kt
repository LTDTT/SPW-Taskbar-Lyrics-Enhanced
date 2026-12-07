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

    /**
     * 执行动作；返回是否成功。调用方是点击监听线程（不是渲染帧循环），
     * 所以这里直接同步调用，调用结果也能立刻记进诊断。
     */
    fun dispatch(action: ClickAction): Boolean {
        if (action == ClickAction.NONE) return false
        return runCatching {
            perform(action)
            Diag.count("click." + action.name.lowercase())
            true
        }.onFailure {
            Diag.mark("click.fail", action.name + ": " + it)
        }.getOrDefault(false)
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
