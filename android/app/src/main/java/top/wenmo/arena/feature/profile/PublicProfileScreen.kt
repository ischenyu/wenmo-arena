package top.wenmo.arena.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import top.wenmo.arena.base.UiState
import top.wenmo.arena.network.dto.PublicUserDto
import top.wenmo.arena.ui.common.EmptyState
import top.wenmo.arena.ui.common.ErrorCard
import top.wenmo.arena.ui.common.LoadingBox
import top.wenmo.arena.ui.common.PlayerAvatar
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.StatTile
import top.wenmo.arena.ui.common.WenmoArrowRow
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.common.backgroundUrl
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WCardDefaults as CardDefaults
import top.wenmo.arena.ui.common.WText as Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 其他玩家公开主页：资料、背景、成就与最近 10 场公开对局 */
@Composable
fun PublicProfileScreen(
    mUserId: Int,
    mNavController: NavController,
    mViewModel: PublicProfileViewModel = viewModel(key = "public_user_$mUserId") {
        PublicProfileViewModel(mUserId)
    }
) {
    val mState by mViewModel.state.collectAsStateWithLifecycle()
    WenmoPage(
        mTitle = "玩家主页",
        mSubtitle = "公开资料与战绩",
        mOnBack = { mNavController.popBackStack() }
    ) {
        when (val mValue = mState) {
            is UiState.Loading -> LoadingBox("正在读取玩家主页…")
            is UiState.Error -> ErrorCard(mText = mValue.message, mOnRetry = { mViewModel.load() })
            is UiState.Idle -> EmptyState("暂无数据")
            is UiState.Success -> {
                val mProfile = mValue.data
                val mUser = mProfile.user
                if (mUser == null) {
                    EmptyState("玩家不存在或已停用")
                } else {
                    PublicHeroCard(mUser)
                    val mGames = mUser.gamesPlayed ?: 0
                    val mWins = mUser.wins ?: 0
                    val mAchievements = buildAchievements(mGames, mWins)
                    SectionHeader("成就徽章（${mAchievements.count { it.unlocked }}/${mAchievements.size}）")
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            mAchievements.chunked(2).forEach { mRowItems ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    mRowItems.forEach { mAch -> AchievementBadge(mAch, Modifier.weight(1f)) }
                                }
                            }
                        }
                    }

                    val mHistory = mProfile.history
                    SectionHeader("最近对局")
                    if (mHistory.isEmpty()) {
                        EmptyState("尚无公开对局记录")
                    } else {
                        val mBestScore = mHistory.maxOfOrNull { it.score ?: 0 } ?: 0
                        val mBestRank = mHistory.minOfOrNull { it.rank ?: Int.MAX_VALUE } ?: 0
                        WenmoGroup {
                            mHistory.take(10).forEachIndexed { mIndex, mEntry ->
                                val mRank = mEntry.rank ?: 0
                                WenmoArrowRow(
                                    mTitle = "房间 ${mEntry.roomCode ?: "—"} · 第 $mRank 名",
                                    mSummary = "${mEntry.players ?: 0} 人 · 答对 ${mEntry.correctCount ?: 0}/${mEntry.questionCount ?: 0} · ${formatHistoryTime(mEntry.endedAt)}",
                                    mIcon = Icons.Filled.History,
                                    mTint = if (mRank == 1) LocalWenmoColors.current.gold else MiuixTheme.colorScheme.primary,
                                    mTrailing = "${mEntry.score ?: 0} 分",
                                    mShowArrow = false
                                )
                                if (mIndex != mHistory.size - 1) WenmoDivider()
                            }
                        }
                        WenmoHint("最高单局 $mBestScore 分 · 最佳名次 #${if (mBestRank == Int.MAX_VALUE) "—" else mBestRank}")
                    }

                    if (mUser.id != null) {
                        val mIsSelf = isSelfUser(mUser.id)
                        if (mIsSelf) {
                            WenmoGroup {
                                WenmoArrowRow(
                                    mTitle = "编辑我的资料",
                                    mSummary = "修改昵称、头像与主页背景",
                                    mOnClick = { mNavController.navigate(Routes.PROFILE) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 判断是否当前登录用户自己的公开主页 */
@Composable
private fun isSelfUser(mUserId: Int): Boolean {
    val mCurrentId by top.wenmo.arena.di.SessionCache.userId.collectAsStateWithLifecycle()
    val mIsMember by top.wenmo.arena.di.SessionCache.isMember.collectAsStateWithLifecycle()
    return mIsMember && mCurrentId == mUserId
}

@Composable
private fun PublicHeroCard(mUser: PublicUserDto) {
    val mWenmo = LocalWenmoColors.current
    val mContext = LocalContext.current
    val mBgUrl = backgroundUrl(mUser.background)
    val mShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(mShape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
    ) {
        if (mBgUrl != null) {
            val mRequest = remember(mBgUrl) {
                ImageRequest.Builder(mContext).data(mBgUrl).crossfade(true).build()
            }
            AsyncImage(
                model = mRequest,
                contentDescription = "主页背景",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MiuixTheme.colorScheme.surface.copy(alpha = 0.35f),
                                MiuixTheme.colorScheme.surface.copy(alpha = 0.86f)
                            )
                        )
                    )
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(
                    mUserId = mUser.id ?: 0,
                    mNickname = mUser.nickname,
                    mAvatar = mUser.avatar,
                    mSize = 76.dp,
                    mRing = false
                )
                Column(
                    Modifier.weight(1f).padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mUser.nickname ?: mUser.username ?: "玩家",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "@${mUser.username.orEmpty()}",
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WenmoBadge(mText = "玩家", mColor = MiuixTheme.colorScheme.primary)
                        mUser.ipLocation?.takeIf { it.isNotBlank() }?.let {
                            WenmoBadge(mText = "IP $it", mColor = mWenmo.info)
                        }
                    }
                }
            }
            Text(
                text = "加入于 ${formatJoinDate(mUser.createdAt)} · 一起答题，一起进步。",
                fontSize = 12.sp,
                color = mWenmo.onSurfaceVariant
            )
            val mGames = mUser.gamesPlayed ?: 0
            val mWins = mUser.wins ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatTile(mValue = "${mUser.totalScore ?: 0}", mLabel = "总积分")
                StatTile(mValue = "$mGames", mLabel = "对局")
                StatTile(mValue = "$mWins", mLabel = "胜局")
                StatTile(
                    mValue = if (mGames > 0) "${winRatePercent(mGames, mWins)}%" else "—",
                    mLabel = "胜率"
                )
            }
        }
    }
}
