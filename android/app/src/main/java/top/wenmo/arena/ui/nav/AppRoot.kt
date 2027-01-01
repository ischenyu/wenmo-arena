package top.wenmo.arena.ui.nav

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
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

/** 应用骨架：Miuix Scaffold + 可切换标准/悬浮底栏 + 可配置返回转场 + 房间深链 */
@Composable
fun AppRoot(
    mPendingRoomCode: StateFlow<String?>? = null,
    mOnRoomCodeConsumed: () -> Unit = {}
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
    val mBackStackEntry by mNavController.currentBackStackEntryAsState()
    val mCurrentRoute = mBackStackEntry?.destination?.route
    val mSelectedTab = mTabs.indexOf(mCurrentRoute).let { if (it < 0) 0 else it }
    val mShowBottomBar = mCurrentRoute in mTabRoutes
    val mSettings by ServiceLocator.settings.settings.collectAsStateWithLifecycle()
    val mReduceMotion = LocalReduceMotion.current

    Scaffold(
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
                        GlassBottomBar(
                            mSelectedIndex = mSelectedTab,
                            mOnSelect = { mNavController.selectTab(mTabs[it]) }
                        )
                    } else {
                        NavigationBar(
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            content = {
                                wenmoNavItems.forEachIndexed { mIndex, mItem ->
                                    NavigationBarItem(
                                        selected = mIndex == mSelectedTab,
                                        onClick = { mNavController.selectTab(mTabs[mIndex]) },
                                        icon = mItem.icon,
                                        label = mItem.label
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { mPadding ->
        NavHost(
            navController = mNavController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = mPadding.calculateStartPadding(LayoutDirection.Ltr),
                    top = mPadding.calculateTopPadding(),
                    end = mPadding.calculateEndPadding(LayoutDirection.Ltr),
                    // 有悬浮底栏时底部不预留内边距，让页面内容从毛玻璃底下透出
                    bottom = if (mShowBottomBar) 0.dp else mPadding.calculateBottomPadding()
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

/** 底部 Tab 切换：保留各页状态并避免重复入栈 */
private fun androidx.navigation.NavHostController.selectTab(mRoute: String) {
    navigate(mRoute) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
