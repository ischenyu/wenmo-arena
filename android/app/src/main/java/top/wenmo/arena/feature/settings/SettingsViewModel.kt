package top.wenmo.arena.feature.settings

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.di.SettingsRepository
import top.wenmo.arena.report.ErrorReporter
import top.wenmo.arena.ui.theme.BackAnimStyle
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.ThemeMode
import top.wenmo.arena.ui.theme.ThemePalette
import top.wenmo.arena.ui.theme.UiSettings

/** 外观设置：读写外观偏好并暴露给界面 */
class SettingsViewModel(
    private val mRepo: SettingsRepository = ServiceLocator.settings
) : ViewModel() {

    val settings: StateFlow<UiSettings> = mRepo.settings

    fun setThemeMode(mValue: ThemeMode) = mRepo.setThemeMode(mValue)

    fun setPalette(mValue: ThemePalette) = mRepo.setPalette(mValue)

    fun setCustomHue(mValue: Float) = mRepo.setCustomHue(mValue)

    fun setCustomSaturation(mValue: Float) = mRepo.setCustomSaturation(mValue)

    fun setAmoledDark(mValue: Boolean) = mRepo.setAmoledDark(mValue)

    fun setFloatingNav(mValue: Boolean) = mRepo.setFloatingNav(mValue)

    fun setBackAnimStyle(mValue: BackAnimStyle) = mRepo.setBackAnimStyle(mValue)

    fun setReduceMotion(mValue: Boolean) = mRepo.setReduceMotion(mValue)

    fun setSystemNotify(mValue: Boolean) = mRepo.setSystemNotify(mValue)

    fun setDesignStyle(mValue: DesignStyle) = mRepo.setDesignStyle(mValue)

    fun setDynamicColor(mValue: Boolean) = mRepo.setDynamicColor(mValue)

    fun setHapticFeedback(mValue: Boolean) = mRepo.setHapticFeedback(mValue)

    fun setErrorReport(mValue: Boolean) {
        mRepo.setErrorReport(mValue)
        if (!mValue) ErrorReporter.clearPending()
    }

    fun reset() = mRepo.reset()
}
