package io.github.hiki.spwtaskbarlyricsenhanced.actions

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.PluginRuntime
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import com.xuncorp.spw.workshop.api.WorkshopApi

/**
 * 配置界面按钮的入口。
 *
 * preference_config.json 的 `on_click` 只能指向「公开、静态、无参」的方法，
 * 所以这里用伴生对象配合 @JvmStatic 暴露真正的静态方法。
 */
class PluginActions {
    companion object {

        @JvmStatic
        fun restartRenderer() {
            if (PluginRuntime.restart()) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESTART_DONE) + PluginRuntime.describe(),
                    WorkshopApi.Ui.ToastType.Success
                )
            } else {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESTART_FAILED) + PluginRuntime.describe(),
                    WorkshopApi.Ui.ToastType.Error
                )
            }
        }

        @JvmStatic
        fun showStatus() {
            WorkshopApi.ui.toast(PluginRuntime.describe(), WorkshopApi.Ui.ToastType.Success)
        }

        /**
         * 重置所有设置。把全部六组配置写回默认值，然后重建窗口。
         *
         * 没有二次确认的入口可用（宿主的按钮点击没有再弹窗的能力），
         * 所以界面上那句说明里写了「立即生效、不可撤销」。
         *
         * ⚠️ 宿主配置页不会自动刷新：它在打开时把值读进自己的状态，之后既不订阅
         * 配置变更（全宿主只有 ConfigManager 接口/实现引用 addConfigChangeListener），
         * 也不会重新 reload（JsonConfigHelper 只在构造时 reload 一次）。
         * 所以这里**必须**在提示里让用户关掉再打开，否则看起来像"点了没反应"。
         */
        @JvmStatic
        fun resetToDefaults() {
            val ok = PluginRuntime.resetSettings()
            if (ok) {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESET_DONE) + PluginRuntime.defaultsSummary() + I18n.t(Str.RESET_TAIL),
                    WorkshopApi.Ui.ToastType.Success
                )
            } else {
                WorkshopApi.ui.toast(
                    I18n.t(Str.RESET_FAILED),
                    WorkshopApi.Ui.ToastType.Error
                )
            }
        }
    }
}
