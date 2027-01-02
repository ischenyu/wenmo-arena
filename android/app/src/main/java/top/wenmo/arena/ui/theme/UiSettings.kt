package top.wenmo.arena.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 深浅色模式 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

/** 界面设计体系：决定整套组件来源，绝不混用 */
enum class DesignStyle(val label: String, val summary: String) {
    MIUI("MIUI 风格", "全套 Miuix 组件 · HyperOS 大圆角与毛玻璃"),
    MATERIAL_YOU("Material You", "全套 Material 3 组件 · 动态取色与药丸导航")
}

/** 页面返回/转场动画风格 */
enum class BackAnimStyle(val label: String, val summary: String) {
    MIUIX("MIUIX 默认", "柔和滑入 + 缩放回弹返回"),
    SLIDE("滑动", "页面左右推入推出，带视差"),
    SCALE("缩放", "页面由远及近缩放过渡"),
    FADE("淡入淡出", "页面柔和淡入淡出"),
    NONE("关闭动画", "无转场动画，直接切换")
}

/** 预设主题色板 */
enum class ThemePalette(val id: String, val label: String, val hue: Float, val saturation: Float) {
    MINT("mint", "薄荷绿", 139f, 0.44f),
    OCEAN("ocean", "晴空蓝", 215f, 0.72f),
    SAKURA("sakura", "樱花粉", 342f, 0.68f),
    AMBER("amber", "琥珀橙", 32f, 0.78f),
    VIOLET("violet", "紫藤", 258f, 0.62f),
    JADE("jade", "青碧", 178f, 0.62f),
    CUSTOM("custom", "自定义", 200f, 0.60f);

    companion object {
        fun fromId(mId: String?): ThemePalette = entries.firstOrNull { it.id == mId } ?: MINT
    }
}

/** 界面外观设置 */
data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteId: String = ThemePalette.MINT.id,
    val customHue: Float = 200f,
    val customSaturation: Float = 0.60f,
    val isAmoledDark: Boolean = false,
    val isFloatingNav: Boolean = true,
    val backAnimStyle: BackAnimStyle = BackAnimStyle.MIUIX,
    val isReduceMotion: Boolean = false,
    /** 应用在后台时，收到对局/聊天事件是否发系统通知 */
    val isSystemNotify: Boolean = true,
    /** 设计体系：MIUI（Miuix）或 Material You（Material 3） */
    val designStyle: DesignStyle = DesignStyle.MIUI,
    /** Material You 风格下是否使用系统壁纸动态取色（Android 12+） */
    val isDynamicColor: Boolean = true,
    /** 点击、开关、作答等触感振动反馈 */
    val isHapticFeedback: Boolean = true,
    /** 崩溃时上报设备信息与错误堆栈，默认开启 */
    val isErrorReport: Boolean = true
) {
    val palette: ThemePalette get() = ThemePalette.fromId(paletteId)
    val hue: Float get() = if (palette == ThemePalette.CUSTOM) customHue else palette.hue
    val saturation: Float get() = if (palette == ThemePalette.CUSTOM) customSaturation else palette.saturation
}

/** Miuix 色板之外的语义扩展色 */
data class WenmoColors(
    val card: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val gold: Color,
    val outline: Color,
    val divider: Color,
    val isDark: Boolean
)

/** 纯色令牌：不依赖组件库，可直接单元测试 */
data class WenmoTone(
    val primary: Color,
    val onPrimary: Color,
    val primaryVariant: Color,
    val primaryContainer: Color,
    val page: Color,
    val card: Color,
    val variant: Color,
    val high: Color,
    val highest: Color,
    val onSurface: Color,
    val onSurfaceSecondary: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val divider: Color,
    val disabledPrimary: Color,
    val outlineSkeleton: Color
)

/** 由设置推导出的完整配色 */
data class WenmoThemeSpec(
    val colors: top.yukonga.miuix.kmp.theme.Colors,
    val wenmo: WenmoColors
)

/** HSL 转 Compose 颜色 */
fun hslColor(mHue: Float, mSaturation: Float, mLightness: Float, mAlpha: Float = 1f): Color {
    val mH = ((mHue % 360f) + 360f) % 360f
    val mS = mSaturation.coerceIn(0f, 1f)
    val mL = mLightness.coerceIn(0f, 1f)
    val mC = (1f - abs(2f * mL - 1f)) * mS
    val mX = mC * (1f - abs((mH / 60f) % 2f - 1f))
    val mM = mL - mC / 2f
    val (mR, mG, mB) = when {
        mH < 60f -> Triple(mC, mX, 0f)
        mH < 120f -> Triple(mX, mC, 0f)
        mH < 180f -> Triple(0f, mC, mX)
        mH < 240f -> Triple(0f, mX, mC)
        mH < 300f -> Triple(mX, 0f, mC)
        else -> Triple(mC, 0f, mX)
    }
    return Color(mR + mM, mG + mM, mB + mM, mAlpha)
}

/** 由色相、饱和度与深浅色状态推导纯色令牌 */
fun deriveTone(mHue: Float, mSaturation: Float, mIsDark: Boolean, mIsAmoled: Boolean): WenmoTone {
    val mS = mSaturation.coerceIn(0f, 1f)
    if (mIsDark) {
        val mPrimary = hslColor(mHue, min(mS * 0.85f + 0.05f, 0.80f), 0.68f)
        val mCard = if (mIsAmoled) hslColor(mHue, 0.10f, 0.065f) else hslColor(mHue, 0.22f * mS, 0.115f)
        val mPage = if (mIsAmoled) Color.Black else hslColor(mHue, 0.24f * mS, 0.072f)
        val mVariant = if (mIsAmoled) hslColor(mHue, 0.08f, 0.11f) else hslColor(mHue, 0.20f * mS, 0.16f)
        val mHigh = if (mIsAmoled) hslColor(mHue, 0.06f, 0.15f) else hslColor(mHue, 0.18f * mS, 0.20f)
        val mHighest = hslColor(mHue, 0.14f * mS, 0.25f)
        val mOnSurface = hslColor(mHue, 0.10f, 0.93f)
        val mOnSurfaceVariant = hslColor(mHue, 0.08f, 0.68f)
        return WenmoTone(
            primary = mPrimary,
            onPrimary = hslColor(mHue, 0.45f, 0.10f),
            primaryVariant = mPrimary,
            primaryContainer = hslColor(mHue, 0.36f, 0.24f),
            page = mPage,
            card = mCard,
            variant = mVariant,
            high = mHigh,
            highest = mHighest,
            onSurface = mOnSurface,
            onSurfaceSecondary = mOnSurface.copy(alpha = 0.82f),
            onSurfaceVariant = mOnSurfaceVariant,
            outline = hslColor(mHue, 0.10f, 0.28f),
            divider = if (mIsAmoled) hslColor(mHue, 0.06f, 0.17f) else hslColor(mHue, 0.12f, 0.21f),
            disabledPrimary = hslColor(mHue, 0.24f, 0.38f),
            outlineSkeleton = hslColor(mHue, 0.06f, 0.40f)
        )
    }
    val mPrimary = hslColor(mHue, mS.coerceIn(0.28f, 0.86f), 0.40f)
    val mOnSurface = hslColor(mHue, 0.18f, 0.13f)
    val mOnSurfaceVariant = hslColor(mHue, 0.10f, 0.42f)
    return WenmoTone(
        primary = mPrimary,
        onPrimary = Color.White,
        primaryVariant = hslColor(mHue, mS, 0.33f),
        primaryContainer = hslColor(mHue, max(mS * 0.6f, 0.34f), 0.90f),
        page = hslColor(mHue, 0.32f * mS, 0.962f),
        card = Color.White,
        variant = hslColor(mHue, 0.24f * mS, 0.925f),
        high = hslColor(mHue, 0.22f * mS, 0.885f),
        highest = hslColor(mHue, 0.20f * mS, 0.830f),
        onSurface = mOnSurface,
        onSurfaceSecondary = mOnSurface.copy(alpha = 0.8f),
        onSurfaceVariant = mOnSurfaceVariant,
        outline = hslColor(mHue, 0.14f, 0.840f),
        divider = hslColor(mHue, 0.16f, 0.885f),
        disabledPrimary = hslColor(mHue, 0.32f, 0.80f),
        outlineSkeleton = Color(0xFFB8BDB8)
    )
}

/** 由设置推导 Miuix 色板与扩展语义色 */
fun buildThemeSpec(mHue: Float, mSaturation: Float, mIsDark: Boolean, mIsAmoled: Boolean): WenmoThemeSpec {
    val mTone = deriveTone(mHue, mSaturation, mIsDark, mIsAmoled)
    return if (mIsDark) buildDarkSpec(mHue, mTone) else buildLightSpec(mHue, mTone)
}

private fun buildLightSpec(mHue: Float, mTone: WenmoTone): WenmoThemeSpec {
    val mColors = top.yukonga.miuix.kmp.theme.lightColorScheme(
        primary = mTone.primary,
        onPrimary = mTone.onPrimary,
        primaryVariant = mTone.primaryVariant,
        onPrimaryVariant = hslColor(mHue, 0.5f, 0.84f),
        error = Color(0xFFD93A2F),
        onError = Color.White,
        errorContainer = Color(0xFFFDF3F1),
        onErrorContainer = Color(0xFF410002),
        disabledPrimary = mTone.disabledPrimary,
        disabledOnPrimary = Color.White,
        disabledPrimaryButton = mTone.disabledPrimary,
        disabledOnPrimaryButton = Color.White,
        disabledPrimarySlider = hslColor(mHue, 0.30f, 0.74f),
        primaryContainer = mTone.primaryContainer,
        onPrimaryContainer = Color.White,
        secondary = hslColor(mHue, 0.10f, 0.90f),
        onSecondary = Color.White,
        secondaryVariant = hslColor(mHue, 0.12f, 0.94f),
        onSecondaryVariant = hslColor(mHue, 0.10f, 0.28f),
        secondaryContainer = mTone.variant,
        onSecondaryContainer = mTone.onSurfaceVariant,
        secondaryContainerVariant = mTone.high,
        onSecondaryContainerVariant = mTone.onSurfaceVariant,
        tertiaryContainer = mTone.primaryContainer,
        onTertiaryContainer = mTone.primary,
        tertiaryContainerVariant = mTone.primaryContainer,
        background = mTone.card,
        onBackground = mTone.onSurface,
        onBackgroundVariant = mTone.onSurfaceVariant,
        surface = mTone.page,
        onSurface = mTone.onSurface,
        surfaceVariant = mTone.card,
        onSurfaceSecondary = mTone.onSurfaceSecondary,
        onSurfaceVariantSummary = mTone.onSurfaceVariant,
        onSurfaceVariantActions = mTone.onSurfaceVariant.copy(alpha = 0.7f),
        disabledOnSurface = mTone.outlineSkeleton,
        surfaceContainer = mTone.card,
        onSurfaceContainer = mTone.onSurface,
        onSurfaceContainerVariant = mTone.onSurfaceVariant,
        surfaceContainerHigh = mTone.high,
        onSurfaceContainerHigh = mTone.onSurfaceVariant,
        surfaceContainerHighest = mTone.highest,
        onSurfaceContainerHighest = mTone.onSurface,
        outline = mTone.outline,
        dividerLine = mTone.divider,
        sliderBackground = Color(0x0F000000)
    )
    val mWenmo = WenmoColors(
        card = mTone.card,
        surfaceVariant = mTone.variant,
        onSurfaceVariant = mTone.onSurfaceVariant,
        success = Color(0xFF2E7D4F),
        warning = Color(0xFFE8930C),
        danger = Color(0xFFD0453A),
        info = Color(0xFF3B82F6),
        gold = Color(0xFFD9A441),
        outline = mTone.outline,
        divider = mTone.divider,
        isDark = false
    )
    return WenmoThemeSpec(mColors, mWenmo)
}

private fun buildDarkSpec(mHue: Float, mTone: WenmoTone): WenmoThemeSpec {
    val mColors = top.yukonga.miuix.kmp.theme.darkColorScheme(
        primary = mTone.primary,
        onPrimary = mTone.onPrimary,
        primaryVariant = mTone.primaryVariant,
        onPrimaryVariant = hslColor(mHue, 0.45f, 0.30f),
        error = Color(0xFFF28B82),
        onError = Color(0xFF3B0A07),
        errorContainer = Color(0xFF3A1512),
        onErrorContainer = Color(0xFFFFDAD6),
        disabledPrimary = mTone.disabledPrimary,
        disabledOnPrimary = hslColor(mHue, 0.15f, 0.62f),
        disabledPrimaryButton = mTone.disabledPrimary,
        disabledOnPrimaryButton = hslColor(mHue, 0.15f, 0.62f),
        disabledPrimarySlider = hslColor(mHue, 0.25f, 0.34f),
        primaryContainer = mTone.primaryContainer,
        onPrimaryContainer = hslColor(mHue, 0.45f, 0.86f),
        secondary = hslColor(mHue, 0.14f, 0.24f),
        onSecondary = mTone.onSurface,
        secondaryVariant = hslColor(mHue, 0.14f, 0.30f),
        onSecondaryVariant = mTone.onSurface,
        secondaryContainer = mTone.variant,
        onSecondaryContainer = mTone.onSurfaceVariant,
        secondaryContainerVariant = mTone.high,
        onSecondaryContainerVariant = mTone.onSurfaceVariant,
        tertiaryContainer = mTone.primaryContainer,
        onTertiaryContainer = mTone.primary,
        tertiaryContainerVariant = mTone.primaryContainer,
        background = mTone.page,
        onBackground = mTone.onSurface,
        onBackgroundVariant = mTone.onSurfaceVariant,
        surface = mTone.page,
        onSurface = mTone.onSurface,
        surfaceVariant = mTone.card,
        onSurfaceSecondary = mTone.onSurfaceSecondary,
        onSurfaceVariantSummary = mTone.onSurfaceVariant,
        onSurfaceVariantActions = mTone.onSurfaceVariant.copy(alpha = 0.7f),
        disabledOnSurface = mTone.outlineSkeleton,
        surfaceContainer = mTone.card,
        onSurfaceContainer = mTone.onSurface,
        onSurfaceContainerVariant = mTone.onSurfaceVariant,
        surfaceContainerHigh = mTone.high,
        onSurfaceContainerHigh = mTone.onSurfaceVariant,
        surfaceContainerHighest = mTone.highest,
        onSurfaceContainerHighest = mTone.onSurface,
        outline = mTone.outline,
        dividerLine = mTone.divider,
        windowDimming = Color.Black.copy(alpha = 0.55f),
        sliderBackground = Color(0x1FFFFFFF)
    )
    val mWenmo = WenmoColors(
        card = mTone.card,
        surfaceVariant = mTone.variant,
        onSurfaceVariant = mTone.onSurfaceVariant,
        success = Color(0xFF6FC98F),
        warning = Color(0xFFF2B04D),
        danger = Color(0xFFE8837A),
        info = Color(0xFF7CA9F5),
        gold = Color(0xFFEFC26B),
        outline = mTone.outline,
        divider = mTone.divider,
        isDark = true
    )
    return WenmoThemeSpec(mColors, mWenmo)
}

/** 主题色预览色块 */
fun previewColor(mPalette: ThemePalette, mIsDark: Boolean): Color {
    val mHue = mPalette.hue
    val mSat = mPalette.saturation
    return if (mIsDark) hslColor(mHue, min(mSat * 0.85f + 0.05f, 0.80f), 0.68f)
    else hslColor(mHue, mSat.coerceIn(0.28f, 0.86f), 0.40f)
}

/** 颜色亮度，用于判断深色/浅色文字 */
fun isLightColor(mColor: Color): Boolean = mColor.luminance() > 0.55f
