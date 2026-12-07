package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 点击 / 手势是否应该在这一拍被忽略。
 *
 * 三个条件任一成立都不该响应：
 * - 歌词窗口当前没有真的显示（任务栏缩回、父窗口隐藏、插件重建窗口期间）；
 * - 光标不在窗口矩形内（坐标是旧的，或者用户根本点的是别处）；
 * - 光标所在位置被全屏的前台窗口盖住（全屏游戏 / 全屏视频，任务栏实际不可点）。
 */
internal fun pointerBlocked(
    windowShown: Boolean,
    overWindow: Boolean,
    fullscreenCovered: Boolean
): Boolean = !windowShown || !overWindow || fullscreenCovered
