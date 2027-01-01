package top.wenmo.arena.feature.leaderboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import top.wenmo.arena.ui.common.WCircularProgressIndicator as CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.base.UiState
import top.wenmo.arena.network.dto.LeaderboardEntryDto
import top.wenmo.arena.ui.common.EmptyState
import top.wenmo.arena.ui.common.ErrorCard
import top.wenmo.arena.ui.common.PlayerAvatar
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoIconBadge
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WBasicComponent as BasicComponent
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WIconButton as IconButton
import top.wenmo.arena.ui.common.WText as Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 排行榜：前三名领奖台 + 完整榜单，点击玩家进入公开主页 */
@Composable
fun LeaderboardScreen(
    mNavController: NavController? = null,
    mViewModel: LeaderboardViewModel = viewModel { LeaderboardViewModel() }
) {
    val mState by mViewModel.boardState.collectAsStateWithLifecycle()
    val mWenmo = LocalWenmoColors.current
    val mCount = (mState as? UiState.Success)?.data?.size ?: 0
    val mOpenUser: (Int?) -> Unit = { mId ->
        if (mId != null && mId > 0) mNavController?.navigate(Routes.user(mId))
    }

    WenmoPage(
        mTitle = "排行榜",
        mSubtitle = if (mCount > 0) "共 $mCount 位玩家上榜 · 点击查看主页" else "积分 · 胜局 · 胜率",
        mActions = {
            IconButton(onClick = { mViewModel.refresh() }) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "刷新",
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        when (val mValue = mState) {
            is UiState.Loading -> Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MiuixTheme.colorScheme.primary)
            }
            is UiState.Error -> ErrorCard(mText = mValue.message, mOnRetry = { mViewModel.refresh() })
            is UiState.Idle -> EmptyState("暂无排行数据")
            is UiState.Success -> {
                if (mValue.data.isEmpty()) {
                    EmptyState("还没有玩家上榜，快来抢占第一名")
                } else {
                    val mTop = mValue.data.take(3)
                    if (mTop.isNotEmpty()) PodiumCard(mTop, mOpenUser)
                    if (mValue.data.size > 3) {
                        WenmoGroup {
                            mValue.data.drop(3).forEachIndexed { mIndex, mEntry ->
                                RankRow(mRank = mIndex + 4, mEntry = mEntry, mOnClick = { mOpenUser(mEntry.userId) })
                                if (mIndex != mValue.data.size - 4) WenmoDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 前三名领奖台：居中冠军，两侧亚季军 */
@Composable
private fun PodiumCard(mTop: List<LeaderboardEntryDto>, mOnOpenUser: (Int?) -> Unit) {
    val mWenmo = LocalWenmoColors.current
    val mOrder = listOf(1, 0, 2)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 18.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        mOrder.forEach { mIdx ->
            val mEntry = mTop.getOrNull(mIdx) ?: return@forEach
            val mIsChampion = mIdx == 0
            val mRankColor = when (mIdx) {
                0 -> mWenmo.gold
                1 -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                else -> MiuixTheme.colorScheme.primary
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { mOnOpenUser(mEntry.userId) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (mIsChampion) {
                    WenmoIconBadge(
                        mIcon = Icons.Filled.EmojiEvents,
                        mTint = mWenmo.gold,
                        mSize = 40
                    )
                }
                PlayerAvatar(
                    mUserId = mEntry.userId ?: 0,
                    mNickname = mEntry.nickname ?: mEntry.username ?: "?",
                    mAvatar = mEntry.avatar,
                    mSize = if (mIsChampion) 58.dp else 46.dp,
                    mRing = false
                )
                Text(
                    text = mEntry.nickname ?: mEntry.username ?: "玩家",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "${mEntry.totalScore ?: 0} 分",
                    fontSize = if (mIsChampion) 16.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = mRankColor
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (mIsChampion) 44.dp else if (mIdx == 1) 32.dp else 24.dp)
                        .background(mRankColor.copy(alpha = 0.14f), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "TOP ${mIdx + 1}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = mRankColor
                    )
                }
            }
        }
    }
}

/** 榜单行：头像 + 名次 + 昵称/战绩 + 积分 */
@Composable
private fun RankRow(mRank: Int, mEntry: LeaderboardEntryDto, mOnClick: () -> Unit) {
    val mWenmo = LocalWenmoColors.current
    val mGames = mEntry.gamesPlayed ?: 0
    val mWins = mEntry.wins ?: 0
    val mRate = if (mGames > 0) "${mWins * 100 / mGames}%" else "—"
    val mSummary = buildString {
        append("胜局 $mWins/$mGames · 胜率 $mRate")
        mEntry.ipLocation?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
        mEntry.username?.takeIf { it.isNotBlank() }?.let { append(" · @$it") }
    }
    BasicComponent(
        modifier = Modifier.background(MiuixTheme.colorScheme.surfaceContainer),
        title = mEntry.nickname ?: mEntry.username ?: "玩家",
        summary = mSummary,
        startAction = {
            Row(
                modifier = Modifier.padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(mWenmo.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "$mRank",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = mWenmo.onSurfaceVariant
                    )
                }
                PlayerAvatar(
                    mUserId = mEntry.userId ?: 0,
                    mNickname = mEntry.nickname ?: mEntry.username,
                    mAvatar = mEntry.avatar,
                    mSize = 38.dp,
                    mRing = false
                )
            }
        },
        endActions = {
            Text(
                text = "${mEntry.totalScore ?: 0} 分",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary
            )
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = mOnClick
    )
}
