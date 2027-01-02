package top.wenmo.arena.ui.nav

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.feature.about.AboutScreen
import top.wenmo.arena.feature.auth.LoginScreen
import top.wenmo.arena.feature.face.FaceScreen
import top.wenmo.arena.feature.home.HomeScreen
import top.wenmo.arena.feature.leaderboard.LeaderboardScreen
import top.wenmo.arena.feature.library.LibraryScreen
import top.wenmo.arena.feature.practice.PracticeScreen
import top.wenmo.arena.feature.profile.ProfileScreen
import top.wenmo.arena.feature.profile.PublicProfileScreen
import top.wenmo.arena.feature.room.RoomScreen
import top.wenmo.arena.feature.settings.SettingsScreen
import top.wenmo.arena.ui.theme.BackAnimStyle
import top.wenmo.arena.ui.theme.LocalReduceMotion
import top.wenmo.arena.ui.theme.WenmoMotion
import androidx.compose.foundation.layout.PaddingValues
import top.wenmo.arena.report.ErrorReporter
import top.wenmo.arena.ui.common.WOverlayDialog
import top.wenmo.arena.ui.common.WTextButton
import top.wenmo.arena.ui.common.WenmoHapticType
import top.wenmo.arena.ui.common.hapticClick
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.LocalDesignStyle
import androidx.compose.material3.NavigationBarItem as M3NavItem
import android.os.Build
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiuixNavItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val PRACTICE = "practice"
    const val LEADERBOARD = "leaderboard"
    const val PROFILE = "profile"
    const val LOGIN = "login"
    const val SETTINGS = "settings"
    const val ROOM = "room?code={code}"
    const val FACE = "face"
    const val USER = "users/{id}"
    const val ABOUT = "about"

    fun room(code: String? = null) = if (code.isNullOrBlank()) "room" else "room?code=$code"
    fun user(id: Int) = "users/$id"
}

private val mTabs = listOf(Routes.HOME, Routes.LIBRARY, Routes.PRACTICE, Routes.LEADERBOARD, Routes.PROFILE)

private val mTabRoutes = mTabs

/**
 * 每个转场页面都包一层不透明 surface：
 * NavHost 转场期间新旧页面同时绘制，如果页面本身透明，上一页内容会从卡片间隙透出来。
 */
@Composable
private fun OpaquePage(mContent: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
    ) {
        mContent()
    }
}

/** 应用骨架：MIUI 用 Miuix Scaffold + 毛玻璃/Miuix 底栏；Material You 用 M3 Scaffold + M3 NavigationBar */
@Composable
fun AppRoot(
    mPendingRoomCode: StateFlow<String?>? = null,
    mOnRoomCodeConsumed: () -> Unit = {},
    mPendingRoute: StateFlow<String?>? = null,
    mOnRouteConsumed: () -> Unit = {}
) {
    val mNavController = rememberNavController()
    val mDeepRoomCode by (mPendingRoomCode ?: remember { MutableStateFlow<String?>(null) })
        .collectAsStateWithLifecycle()
    LaunchedEffect(mDeepRoomCode) {
        val mCode = mDeepRoomCode
        if (!mCode.isNullOrBlank()) {
            mNavController.navigate(Routes.room(mCode)) { launchSingleTop = true }
            mOnRoomCodeConsumed()
        }
    }
    val mDeepRoute by (mPendingRoute ?: remember { MutableStateFlow<String?>(null) })
        .collectAsStateWithLifecycle()
    LaunchedEffect(mDeepRoute) {
        val mTarget = mDeepRoute
        if (!mTarget.isNullOrBlank()) {
            val mRoute = when (mTarget) {
                "practice" -> Routes.PRACTICE
                "room" -> Routes.ROOM
                "library" -> Routes.LIBRARY
                "leaderboard" -> Routes.LEADERBOARD
                "profile" -> Routes.PROFILE
                "settings" -> Routes.SETTINGS
                else -> Routes.HOME
            }
            mNavController.navigate(mRoute) { launchSingleTop = true }
            mOnRouteConsumed()
        }
    }
    val mBackStackEntry by mNavController.currentBackStackEntryAsState()
    val mCurrentRoute = mBackStackEntry?.destination?.route
    val mSelectedTab = mTabs.indexOf(mCurrentRoute).let { if (it < 0) 0 else it }
    val mShowBottomBar = mCurrentRoute in mTabRoutes
    val mSettings by ServiceLocator.settings.settings.collectAsStateWithLifecycle()
    val mReduceMotion = LocalReduceMotion.current
    val mIsMD3 = mSettings.designStyle == DesignStyle.MATERIAL_YOU
    val mUseFloatingGlass = !mIsMD3 && mSettings.isFloatingNav
    // Android 13+ 且未开启减弱动效时使用 AGSL 液态玻璃（真实折射），否则回退毛玻璃胶囊
    val mIsLiquidGlass = mUseFloatingGlass && !mReduceMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val mLiquidBackdrop = rememberLayerBackdrop()
    val mSettingsRepo = ServiceLocator.settings
    var mShowErrorNotice by remember { mutableStateOf(!mSettingsRepo.isErrorReportNoticeShown()) }

    val mContent: @Composable (PaddingValues) -> Unit = { mPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .then(if (mIsLiquidGlass) Modifier.layerBackdrop(mLiquidBackdrop) else Modifier)
        ) {
        NavHost(
            navController = mNavController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = mPadding.calculateStartPadding(LayoutDirection.Ltr),
                    top = mPadding.calculateTopPadding(),
                    end = mPadding.calculateEndPadding(LayoutDirection.Ltr),
                    // MIUI 毛玻璃悬浮底栏下不预留底部内边距，让内容从玻璃下透出；其余情况由 Scaffold 高度完整让位
                    bottom = if (mShowBottomBar && mUseFloatingGlass) 0.dp else mPadding.calculateBottomPadding()
                ),
            enterTransition = {
                WenmoMotion.enterTransition(
                    mStyle = if (mReduceMotion) BackAnimStyle.NONE else mSettings.backAnimStyle,
                    mIsPop = false,
                    mReduce = mReduceMotion
                )
            },
            exitTransition = {
                WenmoMotion.exitTransition(
                    mStyle = if (mReduceMotion) BackAnimStyle.NONE else mSettings.backAnimStyle,
                    mIsPop = false,
                    mReduce = mReduceMotion
                )
            },
            popEnterTransition = {
                WenmoMotion.enterTransition(
                    mStyle = if (mReduceMotion) BackAnimStyle.NONE else mSettings.backAnimStyle,
                    mIsPop = true,
                    mReduce = mReduceMotion
                )
            },
            popExitTransition = {
                WenmoMotion.exitTransition(
                    mStyle = if (mReduceMotion) BackAnimStyle.NONE else mSettings.backAnimStyle,
                    mIsPop = true,
                    mReduce = mReduceMotion
                )
            }
        ) {
            composable(Routes.HOME) { OpaquePage { HomeScreen(mNavController) } }
            composable(Routes.LIBRARY) { OpaquePage { LibraryScreen() } }
            composable(Routes.PRACTICE) { OpaquePage { PracticeScreen() } }
            composable(Routes.LEADERBOARD) { OpaquePage { LeaderboardScreen(mNavController) } }
            composable(Routes.PROFILE) { OpaquePage { ProfileScreen(mNavController) } }
            composable(Routes.LOGIN) { OpaquePage { LoginScreen(mNavController) } }
            composable(Routes.SETTINGS) { OpaquePage { SettingsScreen(mNavController) } }
            composable(Routes.ROOM) { mEntry ->
                OpaquePage {
                    RoomScreen(
                        mInitialCode = mEntry.arguments?.getString("code"),
                        mNavController = mNavController
                    )
                }
            }
            composable(Routes.FACE) { OpaquePage { FaceScreen() } }
            composable(Routes.ABOUT) { OpaquePage { AboutScreen(mNavController) } }
            composable(
                route = Routes.USER,
                arguments = listOf(navArgument("id") { type = NavType.IntType })
            ) { mEntry ->
                OpaquePage {
                    PublicProfileScreen(
                        mUserId = mEntry.arguments?.getInt("id") ?: 0,
                        mNavController = mNavController
                    )
                }
            }
        }
        }
    }

    if (mIsMD3) {
        // 纯 Material You：全套 Material 3 骨架与药丸指示器导航栏
        androidx.compose.material3.Scaffold(
            containerColor = MiuixTheme.colorScheme.surface,
            bottomBar = {
                if (mShowBottomBar) {
                    androidx.compose.material3.NavigationBar(
                        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        wenmoNavItems.forEachIndexed { mIndex, mItem ->
                            val mClick = hapticClick(WenmoHapticType.LIGHT) { mNavController.selectTab(mTabs[mIndex]) }
                            M3NavItem(
                                selected = mIndex == mSelectedTab,
                                onClick = mClick,
                                icon = {
                                    androidx.compose.material3.Icon(
                                        imageVector = mItem.icon,
                                        contentDescription = mItem.label
                                    )
                                },
                                label = { androidx.compose.material3.Text(text = mItem.label) }
                            )
                        }
                    }
                }
            },
            content = mContent
        )
    } else {
        // 纯 MIUI：Miuix Scaffold + 毛玻璃胶囊或 Miuix 标准底栏
        top.yukonga.miuix.kmp.basic.Scaffold(
            containerColor = MiuixTheme.colorScheme.surface,
            bottomBar = {
                if (mShowBottomBar) {
                    AnimatedContent(
                        targetState = mSettings.isFloatingNav,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 4 })
                                .togetherWith(fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 5 })
                        },
                        label = "navBarStyle"
                    ) { mIsFloating ->
                        if (mIsFloating) {
                            if (mIsLiquidGlass) {
                                LiquidGlassBottomBar(
                                    mBackdrop = mLiquidBackdrop,
                                    mSelectedIndex = mSelectedTab,
                                    mOnSelect = { mIndex ->
                                        mNavController.selectTab(mTabs[mIndex])
                                    }
                                )
                            } else {
                                GlassBottomBar(
                                    mSelectedIndex = mSelectedTab,
                                    mOnSelect = { mIndex ->
                                        mNavController.selectTab(mTabs[mIndex])
                                    }
                                )
                            }
                        } else {
                            top.yukonga.miuix.kmp.basic.NavigationBar(
                                color = MiuixTheme.colorScheme.surfaceContainer,
                                content = {
                                    wenmoNavItems.forEachIndexed { mIndex, mItem ->
                                        val mClick = hapticClick(WenmoHapticType.LIGHT) { mNavController.selectTab(mTabs[mIndex]) }
                                        MiuixNavItem(
                                            selected = mIndex == mSelectedTab,
                                            onClick = mClick,
                                            icon = mItem.icon,
                                            label = mItem.label
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            },
            content = mContent
        )
    }

    if (mShowErrorNotice) {
        WOverlayDialog(
            show = true,
            title = "错误日志上报",
            summary = "为定位闪退和兼容性问题，应用会在发生错误时上传设备型号、系统版本、应用版本与错误堆栈。该功能默认开启，可在「设置 → 错误日志上报」随时关闭，不会上传聊天内容、账号密码或支付信息。",
            onDismissRequest = {
                mSettingsRepo.markErrorReportNoticeShown()
                mShowErrorNotice = false
            },
            content = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    WTextButton(
                        text = "关闭上报",
                        onClick = {
                            mSettingsRepo.setErrorReport(false)
                            ErrorReporter.clearPending()
                            mSettingsRepo.markErrorReportNoticeShown()
                            mShowErrorNotice = false
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    WTextButton(
                        text = "保持开启",
                        onClick = {
                            mSettingsRepo.markErrorReportNoticeShown()
                            mShowErrorNotice = false
                        }
                    )
                }
            }
        )
    }
}

/** 底部 Tab 切换：保留各页状态并避免重复入栈 */
private fun androidx.navigation.NavHostController.selectTab(mRoute: String) {
    navigate(mRoute) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
