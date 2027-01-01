package top.wenmo.arena.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wenmo.arena.di.ServiceLocator
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val mDefaultWenmo: WenmoColors = buildThemeSpec(139f, 0.44f, false, false).wenmo

val LocalWenmoColors = staticCompositionLocalOf { mDefaultWenmo }

/** 全局减弱动效开关（系统动画缩放为 0 或用户手动开启） */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** 当前界面设计体系：组件封装层据此严格选择 Miuix 或 Material 3，绝不混用 */
val LocalDesignStyle = staticCompositionLocalOf { DesignStyle.MIUI }

/** 是否开启振动触感反馈 */
val LocalHapticEnabled = staticCompositionLocalOf { true }

/** 间距令牌（4pt 网格） */
object WenmoDimens {
    const val xs = 4
    const val sm = 8
    const val md = 12
    const val lg = 16
    const val xl = 20
    const val xxl = 24
    const val xxxl = 32
    const val cardRadius = 20
    const val chipRadius = 999
    const val minTouch = 48
    const val pageMargin = 12
}

/** 统一动效规格：弹簧与时长，页面转场共用 */
object WenmoMotion {
    const val DURATION_FAST = 180
    const val DURATION_MEDIUM = 280
    const val DURATION_SLOW = 380

    fun <T> springBouncy() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> springSmooth() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** 进入：强调减速曲线，柔和不突兀 */
    private val mEaseOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** 页面转场：进入动画 */
    fun enterTransition(mStyle: BackAnimStyle, mIsPop: Boolean, mReduce: Boolean): EnterTransition {
        if (mReduce || mStyle == BackAnimStyle.NONE) return fadeIn(tween(1))
        return when (mStyle) {
            // 默认：Miuix 风格。进入时新页带轻微缩放从右侧滑入；返回时底层页面从 0.94 回弹淡入
            BackAnimStyle.MIUIX -> if (mIsPop) {
                scaleIn(tween(DURATION_MEDIUM, easing = mEaseOut), initialScale = 0.94f) +
                    fadeIn(tween(DURATION_MEDIUM, easing = mEaseOut))
            } else {
                slideInHorizontally(tween(DURATION_SLOW, easing = mEaseOut)) { it / 5 } +
                    scaleIn(tween(DURATION_SLOW, easing = mEaseOut), initialScale = 0.96f) +
                    fadeIn(tween(DURATION_MEDIUM, easing = mEaseOut))
            }
            BackAnimStyle.SLIDE -> if (mIsPop) {
                slideInHorizontally(tween(DURATION_MEDIUM, easing = mEaseOut)) { -it / 3 }
            } else {
                slideInHorizontally(tween(DURATION_MEDIUM, easing = mEaseOut)) { it }
            }
            BackAnimStyle.SCALE -> if (mIsPop) {
                scaleIn(tween(DURATION_MEDIUM, easing = mEaseOut), initialScale = 0.92f) +
                    fadeIn(tween(DURATION_MEDIUM, easing = mEaseOut))
            } else {
                scaleIn(spring(dampingRatio = 0.88f, stiffness = 360f), initialScale = 0.90f) +
                    fadeIn(tween(DURATION_MEDIUM, easing = mEaseOut))
            }
            BackAnimStyle.FADE -> fadeIn(tween(DURATION_MEDIUM, easing = mEaseOut))
            else -> fadeIn(tween(1))
        }
    }

    /** 页面转场：退出动画 */
    fun exitTransition(mStyle: BackAnimStyle, mIsPop: Boolean, mReduce: Boolean): ExitTransition {
        if (mReduce || mStyle == BackAnimStyle.NONE) return fadeOut(tween(1))
        return when (mStyle) {
            BackAnimStyle.MIUIX -> if (mIsPop) {
                // 返回：当前页向右滑出并轻微放大淡出，底层页同时回弹
                slideOutHorizontally(tween(DURATION_MEDIUM, easing = mEaseOut)) { it } +
                    scaleOut(tween(DURATION_MEDIUM, easing = mEaseOut), targetScale = 1.03f) +
                    fadeOut(tween(DURATION_FAST, easing = mEaseOut))
            } else {
                // 打开新页：旧页微缩让位并淡出，避免生硬切页
                scaleOut(tween(DURATION_MEDIUM, easing = mEaseOut), targetScale = 0.94f) +
                    fadeOut(tween(DURATION_MEDIUM, easing = mEaseOut))
            }
            BackAnimStyle.SLIDE -> if (mIsPop) {
                slideOutHorizontally(tween(DURATION_MEDIUM, easing = mEaseOut)) { it }
            } else {
                slideOutHorizontally(tween(DURATION_MEDIUM, easing = mEaseOut)) { -it / 3 }
            }
            BackAnimStyle.SCALE -> if (mIsPop) {
                scaleOut(tween(DURATION_MEDIUM, easing = mEaseOut), targetScale = 1.05f) +
                    fadeOut(tween(DURATION_FAST, easing = mEaseOut))
            } else {
                scaleOut(tween(DURATION_MEDIUM, easing = mEaseOut), targetScale = 0.92f) +
                    fadeOut(tween(DURATION_MEDIUM, easing = mEaseOut))
            }
            BackAnimStyle.FADE -> fadeOut(tween(DURATION_MEDIUM, easing = mEaseOut))
            else -> fadeOut(tween(1))
        }
    }
}

/** 读取系统「移除动画」缩放设置 */
@Composable
fun rememberSystemReducedMotion(): Boolean {
    val mContext = LocalContext.current
    return remember(mContext) {
        try {
            Settings.Global.getFloat(
                mContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            ) == 0f
        } catch (_: SecurityException) {
            false
        }
    }
}

/** 非动态取色时 Material You 的种子色配色 */
private fun buildSeedM3Scheme(mTone: WenmoTone, mWenmo: WenmoColors, mIsDark: Boolean): ColorScheme =
    if (mIsDark) {
        darkColorScheme(
            primary = mTone.primary,
            onPrimary = mTone.onPrimary,
            primaryContainer = mTone.primaryContainer,
            onPrimaryContainer = mTone.primary,
            secondaryContainer = mTone.variant,
            onSecondaryContainer = mTone.onSurface,
            surface = mTone.page,
            onSurface = mTone.onSurface,
            background = mTone.page,
            onBackground = mTone.onSurface,
            surfaceVariant = mTone.variant,
            onSurfaceVariant = mTone.onSurfaceVariant,
            surfaceContainerLowest = mTone.page,
            surfaceContainerLow = mTone.card,
            surfaceContainer = mTone.card,
            surfaceContainerHigh = mTone.high,
            surfaceContainerHighest = mTone.highest,
            outline = mTone.outline,
            outlineVariant = mWenmo.divider,
            error = mWenmo.danger
        )
    } else {
        lightColorScheme(
            primary = mTone.primary,
            onPrimary = mTone.onPrimary,
            primaryContainer = mTone.primaryContainer,
            onPrimaryContainer = mTone.primaryVariant,
            secondaryContainer = mTone.variant,
            onSecondaryContainer = mTone.onSurface,
            surface = mTone.page,
            onSurface = mTone.onSurface,
            background = mTone.page,
            onBackground = mTone.onSurface,
            surfaceVariant = mTone.variant,
            onSurfaceVariant = mTone.onSurfaceVariant,
            surfaceContainerLowest = mTone.card,
            surfaceContainerLow = mTone.card,
            surfaceContainer = mTone.card,
            surfaceContainerHigh = mTone.high,
            surfaceContainerHighest = mTone.highest,
            outline = mTone.outline,
            outlineVariant = mWenmo.divider,
            error = mWenmo.danger
        )
    }

/** 把 Material 3 色板映射给 Miuix 色板，保证所有读取 MiuixTheme.colorScheme 的颜色与 MD3 完全一致 */
private fun miuixColorsFromM3(mSpec: WenmoThemeSpec, m3: ColorScheme, mIsDark: Boolean): top.yukonga.miuix.kmp.theme.Colors {
    val mBase = mSpec.colors
    val mOnSurface = m3.onSurface
    val mOnSummary = m3.onSurfaceVariant
    val mCard = m3.surfaceContainer
    return if (mIsDark) {
        top.yukonga.miuix.kmp.theme.darkColorScheme(
            primary = m3.primary,
            onPrimary = m3.onPrimary,
            primaryVariant = mBase.primaryVariant,
            onPrimaryVariant = mBase.onPrimaryVariant,
            error = m3.error,
            onError = m3.onError,
            errorContainer = m3.errorContainer,
            onErrorContainer = m3.onErrorContainer,
            disabledPrimary = mBase.disabledPrimary,
            disabledOnPrimary = mBase.disabledOnPrimary,
            disabledPrimaryButton = mBase.disabledPrimaryButton,
            disabledOnPrimaryButton = mBase.disabledOnPrimaryButton,
            disabledPrimarySlider = mBase.disabledPrimarySlider,
            primaryContainer = m3.primaryContainer,
            onPrimaryContainer = m3.onPrimaryContainer,
            secondary = mBase.secondary,
            onSecondary = mBase.onSecondary,
            secondaryVariant = mBase.secondaryVariant,
            onSecondaryVariant = mBase.onSecondaryVariant,
            secondaryContainer = m3.surfaceContainerHigh,
            onSecondaryContainer = mOnSummary,
            secondaryContainerVariant = mBase.secondaryContainerVariant,
            onSecondaryContainerVariant = mOnSummary,
            tertiaryContainer = mBase.tertiaryContainer,
            onTertiaryContainer = mBase.onTertiaryContainer,
            tertiaryContainerVariant = mBase.tertiaryContainerVariant,
            background = m3.surface,
            onBackground = m3.onBackground,
            onBackgroundVariant = mOnSummary,
            surface = m3.surface,
            onSurface = mOnSurface,
            surfaceVariant = mCard,
            onSurfaceSecondary = mBase.onSurfaceSecondary,
            onSurfaceVariantSummary = mOnSummary,
            onSurfaceVariantActions = mBase.onSurfaceVariantActions,
            disabledOnSurface = mBase.disabledOnSurface,
            surfaceContainer = mCard,
            onSurfaceContainer = mOnSurface,
            onSurfaceContainerVariant = mOnSummary,
            surfaceContainerHigh = m3.surfaceContainerHigh,
            onSurfaceContainerHigh = mOnSummary,
            surfaceContainerHighest = m3.surfaceContainerHighest,
            onSurfaceContainerHighest = mOnSurface,
            outline = m3.outlineVariant,
            dividerLine = m3.outlineVariant,
            windowDimming = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
            sliderBackground = mBase.sliderBackground
        )
    } else {
        top.yukonga.miuix.kmp.theme.lightColorScheme(
            primary = m3.primary,
            onPrimary = m3.onPrimary,
            primaryVariant = mBase.primaryVariant,
            onPrimaryVariant = mBase.onPrimaryVariant,
            error = m3.error,
            onError = m3.onError,
            errorContainer = m3.errorContainer,
            onErrorContainer = m3.onErrorContainer,
            disabledPrimary = mBase.disabledPrimary,
            disabledOnPrimary = mBase.disabledOnPrimary,
            disabledPrimaryButton = mBase.disabledPrimaryButton,
            disabledOnPrimaryButton = mBase.disabledOnPrimaryButton,
            disabledPrimarySlider = mBase.disabledPrimarySlider,
            primaryContainer = m3.primaryContainer,
            onPrimaryContainer = m3.onPrimaryContainer,
            secondary = mBase.secondary,
            onSecondary = mBase.onSecondary,
            secondaryVariant = mBase.secondaryVariant,
            onSecondaryVariant = mBase.onSecondaryVariant,
            secondaryContainer = m3.surfaceContainerHigh,
            onSecondaryContainer = mOnSummary,
            secondaryContainerVariant = mBase.secondaryContainerVariant,
            onSecondaryContainerVariant = mOnSummary,
            tertiaryContainer = mBase.tertiaryContainer,
            onTertiaryContainer = mBase.onTertiaryContainer,
            tertiaryContainerVariant = mBase.tertiaryContainerVariant,
            background = m3.surface,
            onBackground = m3.onBackground,
            onBackgroundVariant = mOnSummary,
            surface = m3.surface,
            onSurface = mOnSurface,
            surfaceVariant = mCard,
            onSurfaceSecondary = mBase.onSurfaceSecondary,
            onSurfaceVariantSummary = mOnSummary,
            onSurfaceVariantActions = mBase.onSurfaceVariantActions,
            disabledOnSurface = mBase.disabledOnSurface,
            surfaceContainer = mCard,
            onSurfaceContainer = mOnSurface,
            onSurfaceContainerVariant = mOnSummary,
            surfaceContainerHigh = m3.surfaceContainerHigh,
            onSurfaceContainerHigh = mOnSummary,
            surfaceContainerHighest = m3.surfaceContainerHighest,
            onSurfaceContainerHighest = mOnSurface,
            outline = m3.outlineVariant,
            dividerLine = m3.outlineVariant,
            sliderBackground = mBase.sliderBackground
        )
    }
}

/** 应用主题：按外观设置提供 Miuix 或 Material 3 色板；两套令牌同时挂载，由适配层严格选用对应组件 */
@Composable
fun WenmoAppTheme(content: @Composable () -> Unit) {
    val mSettings by ServiceLocator.settings.settings.collectAsStateWithLifecycle()
    val mSystemDark = isSystemInDarkTheme()
    val mIsDark = when (mSettings.themeMode) {
        ThemeMode.SYSTEM -> mSystemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val mReduceMotion = rememberSystemReducedMotion() || mSettings.isReduceMotion
    val mSpec = remember(mSettings.hue, mSettings.saturation, mIsDark, mSettings.isAmoledDark) {
        buildThemeSpec(mSettings.hue, mSettings.saturation, mIsDark, mSettings.isAmoledDark)
    }
    val mContext = LocalContext.current
    val mIsMD3 = mSettings.designStyle == DesignStyle.MATERIAL_YOU
    val mUseDynamic = mIsMD3 && mSettings.isDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val m3Colors = remember(mIsMD3, mUseDynamic, mIsDark, mSpec) {
        if (!mIsMD3) {
            if (mIsDark) darkColorScheme(primary = mSpec.wenmo.info) else lightColorScheme(primary = mSpec.colors.primary)
        } else if (mUseDynamic) {
            if (mIsDark) dynamicDarkColorScheme(mContext) else dynamicLightColorScheme(mContext)
        } else {
            val mTone = deriveTone(mSettings.hue, mSettings.saturation, mIsDark, mSettings.isAmoledDark)
            buildSeedM3Scheme(mTone, mSpec.wenmo, mIsDark)
        }
    }
    val mMiuixColors = remember(mSpec, m3Colors, mIsMD3, mIsDark) {
        if (mIsMD3) miuixColorsFromM3(mSpec, m3Colors, mIsDark) else mSpec.colors
    }
    val mWenmoFinal = remember(mSpec, m3Colors, mIsMD3, mIsDark) {
        if (mIsMD3) WenmoColors(
            card = m3Colors.surfaceContainer,
            surfaceVariant = m3Colors.surfaceContainerHighest,
            onSurfaceVariant = m3Colors.onSurfaceVariant,
            success = mSpec.wenmo.success,
            warning = mSpec.wenmo.warning,
            danger = m3Colors.error,
            info = if (mIsDark) hslColor(215f, 0.80f, 0.72f) else hslColor(215f, 0.72f, 0.40f),
            gold = mSpec.wenmo.gold,
            outline = m3Colors.outlineVariant,
            divider = m3Colors.outlineVariant,
            isDark = mIsDark
        ) else mSpec.wenmo
    }
    CompositionLocalProvider(
        LocalWenmoColors provides mWenmoFinal,
        LocalReduceMotion provides mReduceMotion,
        LocalDesignStyle provides mSettings.designStyle,
        LocalHapticEnabled provides mSettings.isHapticFeedback
    ) {
        MiuixTheme(colors = mMiuixColors) {
            MaterialTheme(colorScheme = m3Colors) {
                content()
            }
        }
    }
}
