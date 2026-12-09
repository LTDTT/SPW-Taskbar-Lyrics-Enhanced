package io.github.hiki.spwtaskbarlyricsenhanced

import com.xuncorp.spw.workshop.api.WorkshopApi

/**
 * 宿主能力探测（兼容旧版本宿主）。
 *
 * `Playback.isPlaying()` 是 API dev25（宿主 1.20.x）新增的：能给插件一个**权威**的
 * 播放状态，补上偶发漏掉的 `onIsPlayingChanged`。旧宿主没有这个方法，直接在接口上
 * 调用会抛 `AbstractMethodError`——这里反射探测一次并缓存结果，旧宿主自动退回原逻辑。
 */
object HostCapabilities {

    @Volatile
    private var playStateSupported: Boolean? = null

    /** 测试注入：非 null 时直接返回，不碰真实宿主。 */
    @Volatile
    internal var probeOverride: (() -> Boolean?)? = null

    internal fun setProbeForTest(probe: (() -> Boolean?)?) {
        probeOverride = probe
    }

    /** 宿主当前是否在播放；旧宿主或调用失败返回 null。 */
    fun hostIsPlaying(): Boolean? {
        probeOverride?.let { return it() }
        if (playStateSupported == false) {
            return null
        }
        val supported = playStateSupported ?: runCatching {
            WorkshopApi.playback.isPlaying()
        }.isSuccess.also { playStateSupported = it }
        if (!supported) {
            return null
        }
        return runCatching { WorkshopApi.playback.isPlaying() }.getOrNull()
    }

    /** 供诊断：是否检测到宿主支持 isPlaying。 */
    fun supportsPlayState(): Boolean = playStateSupported == true
}
