package top.wenmo.arena.di

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.wenmo.arena.ui.theme.BackAnimStyle
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.ThemeMode
import top.wenmo.arena.ui.theme.ThemePalette
import top.wenmo.arena.ui.theme.UiSettings

/** 界面外观设置仓库：同步读取 + StateFlow 通知，保证启动首帧即使用正确主题 */
class SettingsRepository(mContext: Context) {

    private val mPrefs: SharedPreferences =
        mContext.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mState = MutableStateFlow(load())
    val settings: StateFlow<UiSettings> = mState.asStateFlow()

    fun setThemeMode(mValue: ThemeMode) = update { it.copy(themeMode = mValue) }

    fun setPalette(mValue: ThemePalette) = update { it.copy(paletteId = mValue.id) }

    fun setCustomHue(mValue: Float) = update {
        it.copy(paletteId = ThemePalette.CUSTOM.id, customHue = mValue.coerceIn(0f, 360f))
    }

    fun setCustomSaturation(mValue: Float) = update {
        it.copy(paletteId = ThemePalette.CUSTOM.id, customSaturation = mValue.coerceIn(0f, 1f))
    }

    fun setAmoledDark(mValue: Boolean) = update { it.copy(isAmoledDark = mValue) }

    fun setFloatingNav(mValue: Boolean) = update { it.copy(isFloatingNav = mValue) }

    fun setBackAnimStyle(mValue: BackAnimStyle) = update { it.copy(backAnimStyle = mValue) }

    fun setReduceMotion(mValue: Boolean) = update { it.copy(isReduceMotion = mValue) }

    fun setSystemNotify(mValue: Boolean) = update { it.copy(isSystemNotify = mValue) }

    fun setDesignStyle(mValue: DesignStyle) = update {
        // 切到 Material You 时默认开启系统动态取色；切回 MIUI 不动主题色设置
        if (mValue == DesignStyle.MATERIAL_YOU && it.designStyle != DesignStyle.MATERIAL_YOU) {
            it.copy(designStyle = mValue, isDynamicColor = true)
        } else {
            it.copy(designStyle = mValue)
        }
    }

    fun setDynamicColor(mValue: Boolean) = update { it.copy(isDynamicColor = mValue) }

    fun setHapticFeedback(mValue: Boolean) = update { it.copy(isHapticFeedback = mValue) }

    fun setErrorReport(mValue: Boolean) = update { it.copy(isErrorReport = mValue) }

    fun isErrorReportNoticeShown(): Boolean = mPrefs.getBoolean(KEY_ERROR_REPORT_NOTICE, false)

    fun markErrorReportNoticeShown() {
        mPrefs.edit().putBoolean(KEY_ERROR_REPORT_NOTICE, true).apply()
    }

    fun reset() {
        val mErrorReport = mState.value.isErrorReport
        val mNoticeShown = isErrorReportNoticeShown()
        mPrefs.edit()
            .clear()
            .putBoolean(KEY_ERROR_REPORT, mErrorReport)
            .putBoolean(KEY_ERROR_REPORT_NOTICE, mNoticeShown)
            .apply()
        mState.value = UiSettings(isErrorReport = mErrorReport)
    }

    private fun update(mTransform: (UiSettings) -> UiSettings) {
        val mNext = mTransform(mState.value)
        mState.value = mNext
        save(mNext)
    }

    private fun load(): UiSettings = UiSettings(
        themeMode = runCatching { ThemeMode.valueOf(mPrefs.getString(KEY_THEME_MODE, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM),
        paletteId = mPrefs.getString(KEY_PALETTE, null) ?: ThemePalette.MINT.id,
        customHue = mPrefs.getFloat(KEY_CUSTOM_HUE, 200f),
        customSaturation = mPrefs.getFloat(KEY_CUSTOM_SAT, 0.60f),
        isAmoledDark = mPrefs.getBoolean(KEY_AMOLED, false),
        isFloatingNav = mPrefs.getBoolean(KEY_FLOATING_NAV, true),
        backAnimStyle = runCatching { BackAnimStyle.valueOf(mPrefs.getString(KEY_BACK_ANIM, null) ?: "") }
            .getOrDefault(BackAnimStyle.MIUIX),
        isReduceMotion = mPrefs.getBoolean(KEY_REDUCE_MOTION, false),
        isSystemNotify = mPrefs.getBoolean(KEY_SYSTEM_NOTIFY, true),
        designStyle = runCatching { DesignStyle.valueOf(mPrefs.getString(KEY_DESIGN_STYLE, null) ?: "") }
            .getOrDefault(DesignStyle.MIUI),
        isDynamicColor = mPrefs.getBoolean(KEY_DYNAMIC_COLOR, true),
        isHapticFeedback = mPrefs.getBoolean(KEY_HAPTIC_FEEDBACK, true),
        isErrorReport = mPrefs.getBoolean(KEY_ERROR_REPORT, true)
    )

    private fun save(mValue: UiSettings) {
        mPrefs.edit()
            .putString(KEY_THEME_MODE, mValue.themeMode.name)
            .putString(KEY_PALETTE, mValue.paletteId)
            .putFloat(KEY_CUSTOM_HUE, mValue.customHue)
            .putFloat(KEY_CUSTOM_SAT, mValue.customSaturation)
            .putBoolean(KEY_AMOLED, mValue.isAmoledDark)
            .putBoolean(KEY_FLOATING_NAV, mValue.isFloatingNav)
            .putString(KEY_BACK_ANIM, mValue.backAnimStyle.name)
            .putBoolean(KEY_REDUCE_MOTION, mValue.isReduceMotion)
            .putBoolean(KEY_SYSTEM_NOTIFY, mValue.isSystemNotify)
            .putString(KEY_DESIGN_STYLE, mValue.designStyle.name)
            .putBoolean(KEY_DYNAMIC_COLOR, mValue.isDynamicColor)
            .putBoolean(KEY_HAPTIC_FEEDBACK, mValue.isHapticFeedback)
            .putBoolean(KEY_ERROR_REPORT, mValue.isErrorReport)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "wenmo_ui_settings"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_PALETTE = "palette"
        const val KEY_CUSTOM_HUE = "custom_hue"
        const val KEY_CUSTOM_SAT = "custom_sat"
        const val KEY_AMOLED = "amoled"
        const val KEY_FLOATING_NAV = "glass_nav"
        const val KEY_BACK_ANIM = "back_anim"
        const val KEY_REDUCE_MOTION = "reduce_motion"
        const val KEY_SYSTEM_NOTIFY = "system_notify"
        const val KEY_DESIGN_STYLE = "design_style"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        const val KEY_ERROR_REPORT = "error_report"
        const val KEY_ERROR_REPORT_NOTICE = "error_report_notice_shown"
    }
}
