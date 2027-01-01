package top.wenmo.arena.feature.profile

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.ui.common.WDialog as Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.launch
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.base.UiState
import top.wenmo.arena.feature.auth.AuthViewModel
import top.wenmo.arena.network.dto.UserDto
import top.wenmo.arena.ui.common.EmptyState
import top.wenmo.arena.ui.common.PlayerAvatar
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.StatTile
import top.wenmo.arena.ui.common.WenmoArrowRow
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.common.backgroundUrl
import top.wenmo.arena.ui.common.readPickedImage
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WCardDefaults as CardDefaults
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextField as TextField
import top.wenmo.arena.ui.common.WOverlayDialog
import top.wenmo.arena.ui.common.WTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 我的主页：头像/背景/昵称编辑、战绩统计、成就、最近对局与账号入口 */
@Composable
fun ProfileScreen(
    mNavController: NavController,
    mAuthViewModel: AuthViewModel = viewModel { AuthViewModel() },
    mProfileViewModel: ProfileViewModel = viewModel { ProfileViewModel() }
) {
    val mMeState by mAuthViewModel.meState.collectAsStateWithLifecycle()
    val mIsLoggedIn by mAuthViewModel.isLoggedIn.collectAsStateWithLifecycle()
    val mBusy by mAuthViewModel.profileBusy.collectAsStateWithLifecycle()
    val mHistory by mProfileViewModel.history.collectAsStateWithLifecycle()
    val mWenmo = LocalWenmoColors.current
    val mContext = LocalContext.current
    val mScope = rememberCoroutineScope()
    val mUser = (mMeState as? UiState.Success)?.data
    var mShowEdit by remember { mutableStateOf(false) }

    val mAvatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { mUri: Uri? ->
        if (mUri != null) {
            mScope.launch {
                val mPicked = readPickedImage(mContext, mUri)
                if (mPicked == null) {
                    Toast.makeText(mContext, "无法读取所选图片", Toast.LENGTH_SHORT).show()
                } else {
                    mAuthViewModel.uploadAvatar(mPicked.bytes, mPicked.mimeType, mPicked.fileName)
                }
            }
        }
    }
    val mBackgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { mUri: Uri? ->
        if (mUri != null) {
            mScope.launch {
                val mPicked = readPickedImage(mContext, mUri)
                if (mPicked == null) {
                    Toast.makeText(mContext, "无法读取所选图片", Toast.LENGTH_SHORT).show()
                } else {
                    mAuthViewModel.uploadBackground(mPicked.bytes, mPicked.mimeType, mPicked.fileName)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        mAuthViewModel.profileMessage.collect { mText ->
            Toast.makeText(mContext, mText, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(mIsLoggedIn) {
        if (mIsLoggedIn) mProfileViewModel.refreshHistory()
    }

    var mShowLoginConfirm by remember { mutableStateOf(false) }

    WenmoPage(mTitle = "我的", mSubtitle = if (mIsLoggedIn) "个人主页" else "访客模式") {
        ProfileHeroCard(
            mUser = mUser,
            mIsLoggedIn = mIsLoggedIn,
            mOnEdit = { mShowEdit = true },
            mOnLogin = { mShowLoginConfirm = true },
            mOnPublic = {
                mUser?.id?.let { mNavController.navigate(Routes.user(it)) }
            }
        )

        if (mUser != null) {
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
                            mRowItems.forEach { mAch ->
                                AchievementBadge(mAch, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        SectionHeader("账号与外观")
        WenmoGroup {
            if (mIsLoggedIn) {
                WenmoArrowRow(
                    mTitle = "我的公开主页",
                    mSummary = "其他玩家看到的资料与公开战绩",
                    mIcon = Icons.Filled.Public,
                    mTint = mWenmo.info,
                    mOnClick = { mUser?.id?.let { mNavController.navigate(Routes.user(it)) } }
                )
                WenmoDivider()
            }
            WenmoArrowRow(
                mTitle = "外观设置",
                mSummary = "主题色、悬浮导航栏、返回动画",
                mIcon = Icons.Filled.Palette,
                mTint = MiuixTheme.colorScheme.primary,
                mOnClick = { mNavController.navigate(Routes.SETTINGS) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "界面偏好",
                mSummary = "深色模式与动效快速调整",
                mIcon = Icons.Filled.Tune,
                mTint = mWenmo.info,
                mOnClick = { mNavController.navigate(Routes.SETTINGS) }
            )
            WenmoDivider()
            if (mIsLoggedIn) {
                WenmoArrowRow(
                    mTitle = "退出登录",
                    mSummary = "将保留游客身份继续游戏",
                    mIcon = Icons.Filled.Logout,
                    mTint = mWenmo.danger,
                    mOnClick = { mAuthViewModel.logout() }
                )
            } else {
                WenmoArrowRow(
                    mTitle = "登录 / 注册",
                    mSummary = "登录后可上传头像、战绩计入排行榜",
                    mIcon = Icons.Filled.PersonAdd,
                    mTint = mWenmo.success,
                    mOnClick = { mShowLoginConfirm = true }
                )
            }
        }

        if (mIsLoggedIn) {
            SectionHeader("最近对局")
            if (mHistory.isEmpty()) {
                EmptyState("还没有对局记录，开一局试试")
            } else {
                WenmoGroup {
                    val mList = mHistory.take(10)
                    mList.forEachIndexed { mIndex, mEntry ->
                        val mRank = mEntry.rank ?: 0
                        WenmoArrowRow(
                            mTitle = "房间 ${mEntry.roomCode ?: "—"} · 第 ${mRank} 名",
                            mSummary = "${mEntry.players ?: 0} 人 · 答对 ${mEntry.correctCount ?: 0}/${mEntry.questionCount ?: 0}" +
                                " · ${formatHistoryTime(mEntry.startedAt)}",
                            mIcon = Icons.Filled.History,
                            mTint = if (mRank == 1) mWenmo.gold else MiuixTheme.colorScheme.primary,
                            mTrailing = "${mEntry.score ?: 0} 分",
                            mShowArrow = false
                        )
                        if (mIndex != mList.lastIndex) WenmoDivider()
                    }
                }
            }
        }

        WenmoGroup {
            WenmoArrowRow(
                mTitle = "关于与检查更新",
                mSummary = "版本 ${BuildConfig.VERSION_NAME} · Miuix 组件库 · GitHub 更新",
                mIcon = Icons.Filled.EmojiEvents,
                mTint = mWenmo.gold,
                mOnClick = { mNavController.navigate(Routes.ABOUT) }
            )
        }
        WenmoHint("语文大比拼 Android v${BuildConfig.VERSION_NAME}")
    }

    // 大「登录 / 注册」按钮：先弹窗确认，确认后直接跳转登录页
    WOverlayDialog(
        show = mShowLoginConfirm,
        title = "登录 / 注册",
        summary = "登录正式账号后可以上传头像、同步战绩与排行榜。是否前往登录页面？",
        onDismissRequest = { mShowLoginConfirm = false },
        content = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WTextButton(text = "取消", onClick = { mShowLoginConfirm = false })
                Spacer(Modifier.width(8.dp))
                WTextButton(
                    text = "前往登录",
                    onClick = {
                        mShowLoginConfirm = false
                        mNavController.navigate(Routes.LOGIN)
                    }
                )
            }
        }
    )

    if (mShowEdit && mUser != null) {
        ProfileEditDialog(
            mUser = mUser,
            mBusy = mBusy,
            mCanEdit = mIsLoggedIn,
            mOnSaveNickname = { mAuthViewModel.updateNickname(it) },
            mOnPickAvatar = { mAvatarPicker.launch("image/*") },
            mOnPickBackground = { mBackgroundPicker.launch("image/*") },
            mOnRemoveBackground = { mAuthViewModel.removeBackground() },
            mOnDismiss = { mShowEdit = false }
        )
    }
}

/** 顶部个人卡片：支持主页背景、头像、昵称、身份与四项战绩 */
@Composable
private fun ProfileHeroCard(
    mUser: UserDto?,
    mOnLogin: () -> Unit,
    mIsLoggedIn: Boolean,
    mOnEdit: () -> Unit,
    mOnPublic: () -> Unit
) {
    val mWenmo = LocalWenmoColors.current
    val mContext = LocalContext.current
    val mBgUrl = backgroundUrl(mUser?.background)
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
                Box {
                    PlayerAvatar(
                        mUserId = mUser?.id ?: 0,
                        mNickname = mUser?.nickname ?: "客",
                        mAvatar = mUser?.avatar,
                        mSize = 72.dp,
                        mRing = false
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                            .background(MiuixTheme.colorScheme.primary, CircleShape)
                            .clickable { if (mIsLoggedIn) mOnEdit() else mOnLogin() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (mIsLoggedIn) "改" else "登",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onPrimary
                        )
                    }
                }
                Column(
                    Modifier.weight(1f).padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mUser?.nickname ?: mUser?.username ?: "访客玩家",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (mUser?.username != null) "@${mUser.username}" else "尚未登录",
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        when {
                            mIsLoggedIn && mUser?.role == "admin" ->
                                WenmoBadge(mText = "管理员", mColor = mWenmo.gold)
                            mIsLoggedIn -> WenmoBadge(mText = "正式玩家", mColor = mWenmo.success)
                            else -> WenmoBadge(mText = "游客", mColor = mWenmo.warning)
                        }
                        mUser?.ipLocation?.takeIf { it.isNotBlank() }?.let {
                            WenmoBadge(mText = "IP $it", mColor = mWenmo.info)
                        }
                    }
                }
            }
            Text(
                text = "加入于 ${formatJoinDate(mUser?.createdAt)} · 一起答题，一起进步。",
                fontSize = 12.sp,
                color = mWenmo.onSurfaceVariant
            )
            if (mUser != null) {
                val mGames = mUser.gamesPlayed ?: 0
                val mWins = mUser.wins ?: 0
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatTile(mValue = "${mUser.totalScore ?: 0}", mLabel = "总积分")
                    StatTile(mValue = "$mGames", mLabel = "对局")
                    StatTile(mValue = "$mWins", mLabel = "胜局")
                    StatTile(
                        mValue = if (mGames > 0) "${winRatePercent(mGames, mWins)}%" else "—",
                        mLabel = "胜率"
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WenmoButton(
                    mText = if (mIsLoggedIn) "编辑主页" else "登录 / 注册",
                    mOnClick = if (mIsLoggedIn) mOnEdit else mOnLogin,
                    mModifier = Modifier.weight(1f)
                )
                if (mIsLoggedIn) {
                    WenmoButton(
                        mText = "公开主页",
                        mOnClick = mOnPublic,
                        mModifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** 成就徽章：未解锁置灰 */
@Composable
internal fun AchievementBadge(mAch: Achievement, mModifier: Modifier = Modifier) {
    val mWenmo = LocalWenmoColors.current
    val mAlpha = if (mAch.unlocked) 1f else 0.38f
    Row(
        mModifier
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(34.dp)
                .background(
                    if (mAch.unlocked) MiuixTheme.colorScheme.primary.copy(alpha = 0.18f)
                    else mWenmo.surfaceVariant,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = mAch.mark,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (mAch.unlocked) MiuixTheme.colorScheme.primary else mWenmo.onSurfaceVariant
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = mAch.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = mAlpha)
            )
            Text(
                text = mAch.desc,
                fontSize = 11.sp,
                color = mWenmo.onSurfaceVariant.copy(alpha = mAlpha)
            )
        }
    }
}

/** 编辑资料弹窗：昵称、头像、主页背景 */
@Composable
private fun ProfileEditDialog(
    mUser: UserDto,
    mBusy: Boolean,
    mCanEdit: Boolean,
    mOnSaveNickname: (String) -> Unit,
    mOnPickAvatar: () -> Unit,
    mOnPickBackground: () -> Unit,
    mOnRemoveBackground: () -> Unit,
    mOnDismiss: () -> Unit
) {
    val mWenmo = LocalWenmoColors.current
    var mNickname by remember(mUser.id, mUser.nickname) { mutableStateOf(mUser.nickname.orEmpty()) }
    Dialog(onDismissRequest = mOnDismiss) {
        Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (mCanEdit) "编辑个人资料" else "访客模式",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                if (!mCanEdit) {
                    Text(
                        text = "登录后可以修改昵称、上传头像与主页背景。",
                        fontSize = 13.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    WenmoButton(mText = "知道了", mOnClick = mOnDismiss, mModifier = Modifier.fillMaxWidth())
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlayerAvatar(
                            mUserId = mUser.id ?: 0,
                            mNickname = mUser.nickname,
                            mAvatar = mUser.avatar,
                            mSize = 56.dp,
                            mRing = false
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DialogAction("更换头像", mBusy, mOnPickAvatar)
                            if (backgroundUrl(mUser.background) != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DialogAction("更换背景", mBusy, mOnPickBackground, Modifier.weight(1f))
                                    DialogAction("移除背景", mBusy, mOnRemoveBackground, Modifier.weight(1f))
                                }
                            } else {
                                DialogAction("上传主页背景", mBusy, mOnPickBackground)
                            }
                        }
                    }
                    TextField(
                        value = mNickname,
                        onValueChange = { mNickname = it.take(20) },
                        label = "昵称",
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Text(
                        text = "头像 ≤ 2MB，背景 ≤ 5MB，支持 JPG / PNG / GIF / WebP",
                        fontSize = 11.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogAction(
                            mText = "关闭",
                            mBusy = false,
                            mOnClick = mOnDismiss,
                            mModifier = Modifier.weight(1f)
                        )
                        DialogAction(
                            mText = if (mBusy) "处理中…" else "保存昵称",
                            mBusy = mBusy,
                            mPrimary = true,
                            mOnClick = { if (!mBusy) mOnSaveNickname(mNickname) },
                            mModifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogAction(
    mText: String,
    mBusy: Boolean,
    mOnClick: () -> Unit,
    mModifier: Modifier = Modifier,
    mPrimary: Boolean = false
) {
    val mBg = if (mPrimary) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh
    val mFg = if (mPrimary) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
    Box(
        modifier = mModifier
            .clip(RoundedCornerShape(12.dp))
            .background(mBg)
            .clickable(enabled = !mBusy) { mOnClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = mText,
            fontSize = 13.sp,
            fontWeight = if (mPrimary) FontWeight.SemiBold else FontWeight.Normal,
            color = mFg,
            textAlign = TextAlign.Center
        )
    }
}
