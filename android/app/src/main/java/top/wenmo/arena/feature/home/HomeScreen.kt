package top.wenmo.arena.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.network.dto.MetaDto
import top.wenmo.arena.ui.common.BreathingDot
import top.wenmo.arena.ui.common.ErrorCard
import top.wenmo.arena.ui.common.LoadingBox
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.StatTile
import top.wenmo.arena.ui.common.WenmoArrowRow
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoIconBadge
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WCardDefaults as CardDefaults
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WIconButton as IconButton
import top.wenmo.arena.ui.common.WText as Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页：服务器状态卡 + 模式入口 + 公告 */
@Composable
fun HomeScreen(
    mNavController: NavController,
    mViewModel: HomeViewModel = viewModel { HomeViewModel() }
) {
    val mHomeData by mViewModel.homeState.collectAsStateWithLifecycle()
    val mIsLoading by mViewModel.isLoading.collectAsStateWithLifecycle()
    val mError by mViewModel.errorMessage.collectAsStateWithLifecycle()
    val mLatency by mViewModel.latencyMs.collectAsStateWithLifecycle()
    val mOnline by mViewModel.onlineCount.collectAsStateWithLifecycle()
    val mWenmo = LocalWenmoColors.current

    WenmoPage(
        mTitle = "语文大比拼",
        mSubtitle = if (mLatency > 0) "在线 $mOnline 人 · 延迟 ${mLatency} ms" else "在线 $mOnline 人",
        mActions = {
            IconButton(onClick = { mNavController.navigate(Routes.SETTINGS) }) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "设置",
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        StatusCard(
            mMeta = mHomeData.meta,
            mOnline = mOnline,
            mLatency = mLatency,
            mOnPlay = { mNavController.navigate(Routes.room()) }
        )

        if (mIsLoading) LoadingBox("正在连接服务器…")
        mError?.let { ErrorCard(mText = it, mOnRetry = { mViewModel.refresh() }) }

        SectionHeader("开始游戏")
        WenmoGroup {
            WenmoArrowRow(
                mTitle = "多人房间",
                mSummary = "创建或加入房间，2–6 人实时对战",
                mIcon = Icons.Filled.Groups,
                mTint = MiuixTheme.colorScheme.primary,
                mOnClick = { mNavController.navigate(Routes.room()) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "单人练习",
                mSummary = "自选科目、题型与题量随时刷题",
                mIcon = Icons.Filled.Quiz,
                mTint = mWenmo.success,
                mOnClick = { mNavController.navigate(Routes.PRACTICE) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "面对面 PK",
                mSummary = "双人同屏轮换答题，即时揭晓",
                mIcon = Icons.Filled.SportsEsports,
                mTint = mWenmo.warning,
                mOnClick = { mNavController.navigate(Routes.FACE) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "排行榜",
                mSummary = "查看全站积分、胜局与胜率",
                mIcon = Icons.Filled.EmojiEvents,
                mTint = mWenmo.gold,
                mOnClick = { mNavController.navigate(Routes.LEADERBOARD) }
            )
        }

        if (mHomeData.announcements.isNotEmpty()) {
            SectionHeader("公告")
            mHomeData.announcements.take(3).forEach { mItem ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    insideMargin = PaddingValues(0.dp),
                    colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WenmoIconBadge(
                                mIcon = Icons.Filled.Campaign,
                                mTint = mWenmo.info,
                                mModifier = Modifier
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = mItem.title ?: "公告",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                if (mItem.pinned == true) {
                                    Text(
                                        text = "置顶",
                                        fontSize = 11.sp,
                                        color = mWenmo.gold,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Text(
                            text = mItem.content ?: "",
                            fontSize = 13.sp,
                            color = mWenmo.onSurfaceVariant,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }
        WenmoHint("数据来自 game.alistnas.top · 下拉或重进可刷新")
    }
}

/** 顶部状态卡：在线状态 + 全站统计 */
@Composable
private fun StatusCard(
    mMeta: MetaDto?,
    mOnline: Int,
    mLatency: Int,
    mOnPlay: () -> Unit
) {
    val mWenmo = LocalWenmoColors.current
    val mPrimary = MiuixTheme.colorScheme.primary
    val mIsHealthy = mLatency in 1..400
    val mShape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(mShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        mPrimary.copy(alpha = if (mWenmo.isDark) 0.28f else 0.18f),
                        MiuixTheme.colorScheme.surfaceContainer
                    )
                )
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(mPrimary, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.School,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BreathingDot(mColor = if (mIsHealthy) mWenmo.success else mWenmo.warning)
                    Text(
                        text = when {
                            mLatency <= 0 -> "已连接 · 正在测速"
                            mIsHealthy -> "服务器运行正常 · ${mLatency} ms"
                            else -> "已连接 · 延迟 ${mLatency} ms"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                Text(
                    text = "在线 $mOnline 人 · 随时开启一局语文对决",
                    fontSize = 12.sp,
                    color = mWenmo.onSurfaceVariant
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatTile(mValue = "${mMeta?.works ?: 0}", mLabel = "作品")
            StatTile(mValue = "${mMeta?.questions ?: 0}", mLabel = "题目")
            StatTile(mValue = "${mMeta?.players ?: 0}", mLabel = "玩家")
            StatTile(mValue = "${mMeta?.matches ?: 0}", mLabel = "对局")
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(mPrimary)
                .clickable { mOnPlay() }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "快速开始",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}
