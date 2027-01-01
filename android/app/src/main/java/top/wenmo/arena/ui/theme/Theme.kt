package top.wenmo.arena.ui.theme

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

/** 应用主题：按外观设置推导 Miuix 色板与扩展语义色 */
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
    CompositionLocalProvider(
        LocalWenmoColors provides mSpec.wenmo,
        LocalReduceMotion provides mReduceMotion
    ) {
        MiuixTheme(colors = mSpec.colors) {
            content()
        }
    }
}
