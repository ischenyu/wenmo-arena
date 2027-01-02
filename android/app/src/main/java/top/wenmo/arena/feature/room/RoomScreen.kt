package top.wenmo.arena.feature.room

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.ui.common.WDialog as Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.feature.voice.VoicePanel
import top.wenmo.arena.network.ChatMsgView
import top.wenmo.arena.network.GameOverView
import top.wenmo.arena.network.GameView
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.network.PlayerInRoom
import top.wenmo.arena.network.QuestionView
import top.wenmo.arena.network.RoomSnapshot
import top.wenmo.arena.network.RoomSummary
import top.wenmo.arena.network.voice.VoiceState
import top.wenmo.arena.ui.common.CountdownRing
import top.wenmo.arena.ui.common.EmptyState
import top.wenmo.arena.ui.common.OptionItem
import top.wenmo.arena.ui.common.OptionState
import top.wenmo.arena.ui.common.PlayerAvatar
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.StatTile
import top.wenmo.arena.ui.common.TagChip
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WenmoTopBar
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WSlider as Slider
import top.wenmo.arena.ui.common.WSmallTitle as SmallTitle
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextField as TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 房间页：入口（列表/加入/创建）→ 大厅 → 对局 → 结算，支持深链 code 直达与联机语音 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomScreen(
    mInitialCode: String? = null,
    mNavController: NavController? = null,
    mViewModel: RoomViewModel = viewModel { RoomViewModel() }
) {
    val mState by mViewModel.state.collectAsStateWithLifecycle()
    val mVoiceState by mViewModel.voiceState.collectAsStateWithLifecycle()
    val mSettings by ServiceLocator.settings.settings.collectAsStateWithLifecycle()
    val mContext = LocalContext.current
    var mBrowseTab by remember { mutableIntStateOf(0) }
    var mShowLeaveConfirm by remember { mutableStateOf(false) }
    var mShowChat by remember { mutableStateOf(false) }

    val mPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { mGranted -> mViewModel.startVoice(mGranted) }
    val mNotifyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 拒绝也不影响使用，仅收不到后台系统通知 */ }
    LaunchedEffect(mState.stage, mSettings.isSystemNotify) {
        if (!mSettings.isSystemNotify || mState.stage == RoomStage.BROWSE) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val mGranted = ContextCompat.checkSelfPermission(
                mContext, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!mGranted) mNotifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val mOnStartVoice: () -> Unit = {
        val mGranted = ContextCompat.checkSelfPermission(
            mContext, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (mGranted) {
            mViewModel.startVoice(true)
        } else {
            mPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val mOpenUser: (Int) -> Unit = { mId ->
        if (mId > 0 && mNavController != null) mNavController.navigate(Routes.user(mId))
    }

    LaunchedEffect(Unit) {
        mViewModel.toast.collect { Toast.makeText(mContext, it, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(mVoiceState.notice) {
        mVoiceState.notice?.let { Toast.makeText(mContext, it, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(mInitialCode) {
        mViewModel.refreshRoomList()
        mInitialCode?.let { if (it.isNotBlank()) mViewModel.joinRoom(it) }
    }

    BackHandler(enabled = mState.stage != RoomStage.BROWSE) { mShowLeaveConfirm = true }

    when (mState.stage) {
        RoomStage.BROWSE -> RoomBrowse(mState, mViewModel, mBrowseTab, { mBrowseTab = it })
        RoomStage.LOBBY -> RoomLobby(
            mState = mState,
            mViewModel = mViewModel,
            mVoiceState = mVoiceState,
            onChat = { mShowChat = true },
            onStartVoice = mOnStartVoice,
            onOpenUser = mOpenUser
        )
        RoomStage.PLAYING -> RoomPlay(
            mState = mState,
            mViewModel = mViewModel,
            mVoiceState = mVoiceState,
            onStartVoice = mOnStartVoice,
            onOpenUser = mOpenUser
        )
        RoomStage.RESULTS -> RoomResults(mState, mViewModel, mOpenUser)
    }

    if (mShowLeaveConfirm && mState.stage != RoomStage.BROWSE) {
        ConfirmDialog(
            mTitle = "退出房间",
            mText = "确定要退出当前房间吗？语音也会同时关闭。",
            mConfirmText = "退出",
            mOnConfirm = {
                mViewModel.stopVoice()
                mViewModel.leaveRoom()
                mShowLeaveConfirm = false
            },
            mOnDismiss = { mShowLeaveConfirm = false }
        )
    }
    if (mShowChat && mState.stage != RoomStage.BROWSE) {
        ChatDialog(mState, mViewModel, mOnOpenUser = mOpenUser, mOnDismiss = { mShowChat = false })
    }
}

/** 确认对话框 */
@Composable
fun ConfirmDialog(mTitle: String, mText: String, mConfirmText: String, mOnConfirm: () -> Unit, mOnDismiss: () -> Unit) {
    Dialog(onDismissRequest = mOnDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(WenmoDimens.xl.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
                Text(text = mTitle, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(text = mText, fontSize = 14.sp, color = LocalWenmoColors.current.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(WenmoDimens.minTouch.dp)
                            .background(LocalWenmoColors.current.surfaceVariant, RoundedCornerShape(WenmoDimens.cardRadius.dp))
                            .clickable { mOnDismiss() },
                        contentAlignment = Alignment.Center
                    ) { Text(text = "取消", fontSize = 15.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(WenmoDimens.minTouch.dp)
                            .background(LocalWenmoColors.current.danger, RoundedCornerShape(WenmoDimens.cardRadius.dp))
                            .clickable { mOnConfirm() },
                        contentAlignment = Alignment.Center
                    ) { Text(text = mConfirmText, fontSize = 15.sp, color = androidx.compose.ui.graphics.Color.White) }
                }
            }
        }
    }
}

/** 聊天弹层：头像 + 昵称 + 内容，点击头像可去玩家主页 */
@Composable
private fun ChatDialog(
    mState: RoomUiState,
    mViewModel: RoomViewModel,
    mOnOpenUser: (Int) -> Unit,
    mOnDismiss: () -> Unit
) {
    var mInput by remember { mutableStateOf("") }
    Dialog(onDismissRequest = mOnDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
                Text(text = "房间聊天", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
                ) {
                    if (mState.chat.isEmpty()) EmptyState("还没有消息，说点什么吧")
                    mState.chat.forEach { mMsg: ChatMsgView ->
                        if (mMsg.system) {
                            Text(
                                text = mMsg.content,
                                fontSize = 12.sp,
                                color = LocalWenmoColors.current.info,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
                            ) {
                                PlayerAvatar(
                                    mUserId = mMsg.userId.toInt(),
                                    mNickname = mMsg.nickname,
                                    mAvatar = mMsg.avatar,
                                    mSize = 30.dp,
                                    mRing = false,
                                    mModifier = Modifier.clickable(enabled = !mMsg.isGuest) {
                                        mOnOpenUser(mMsg.userId.toInt())
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (mMsg.isGuest) "${mMsg.nickname}（游客）" else mMsg.nickname,
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Text(text = mMsg.content, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                    TextField(value = mInput, onValueChange = { mInput = it }, label = "说点什么…", modifier = Modifier.weight(1f))
                    WenmoButton(mText = "发送", mOnClick = {
                        mViewModel.sendChat(mInput)
                        mInput = ""
                    })
                }
            }
        }
    }
}

// ============ 入口页 ============

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomBrowse(mState: RoomUiState, mViewModel: RoomViewModel, mTab: Int, mOnTab: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        WenmoTopBar("多人对战")
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            listOf("房间列表", "加入房间", "创建房间").forEachIndexed { mIdx, mName ->
                TagChip(mText = mName, mSelected = mTab == mIdx, mOnClick = { mOnTab(mIdx) })
            }
        }
        when (mTab) {
            0 -> RoomListTab(mState, mViewModel)
            1 -> JoinTab(mState, mViewModel)
            2 -> CreateTab(mState, mViewModel)
        }
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}

@Composable
private fun RoomListTab(mState: RoomUiState, mViewModel: RoomViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader("等待中的房间", Modifier.weight(1f))
            Text(
                text = "刷新",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { mViewModel.refreshRoomList() }
            )
        }
        if (mState.roomList.isEmpty()) EmptyState("暂无等待中的房间，创建一个吧")
        mState.roomList.forEach { mRoom ->
            RoomListCard(mRoom) { mViewModel.joinRoom(mRoom.code) }
        }
        WenmoButton(mText = "快速匹配", mOnClick = { mViewModel.quickMatch() }, mModifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun RoomListCard(mRoom: RoomSummary, mOnClick: () -> Unit) {
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { mOnClick() }
                .padding(WenmoDimens.lg.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = "房间 ${mRoom.code}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "房主 ${mRoom.hostName ?: "—"} · ${mRoom.rounds} 题",
                    fontSize = 12.sp,
                    color = mWenmo.onSurfaceVariant
                )
            }
            WenmoBadge(mText = "${mRoom.playerCount}/${mRoom.maxPlayers} 人", mColor = mWenmo.info)
        }
    }
}

@Composable
private fun JoinTab(mState: RoomUiState, mViewModel: RoomViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("输入 6 位房间号")
        TextField(
            value = mState.joinCode,
            onValueChange = { mViewModel.setJoinCode(it) },
            label = "房间号",
            modifier = Modifier.fillMaxWidth()
        )
        WenmoButton(mText = "加入房间", mOnClick = { mViewModel.joinByCode() }, mModifier = Modifier.fillMaxWidth(), mEnabled = mState.joinCode.length == 6)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTab(mState: RoomUiState, mViewModel: RoomViewModel) {
    val mWenmo = LocalWenmoColors.current
    Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
        SectionHeader("科目")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            mState.subjects.forEach { mSubject ->
                TagChip(
                    mText = mSubject.name ?: mSubject.code ?: "",
                    mSelected = mState.cfgSubject == mSubject.code,
                    mOnClick = { mViewModel.setCfgSubject(mSubject.code ?: "chinese") }
                )
            }
        }
        if (mState.levels.isNotEmpty()) {
            SectionHeader("学段")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                TagChip(mText = "不限", mSelected = mState.cfgMaxLevel == 0, mOnClick = { mViewModel.setCfgMaxLevel(0) })
                mState.levels.forEach { (mRank, mName) ->
                    TagChip(mText = mName, mSelected = mState.cfgMaxLevel == mRank, mOnClick = { mViewModel.setCfgMaxLevel(mRank) })
                }
            }
        }
        SectionHeader("人数：${mState.cfgMaxPlayers} 人")
        Slider(value = mState.cfgMaxPlayers.toFloat(), onValueChange = { mViewModel.setCfgMaxPlayers(it.toInt()) }, valueRange = 2f..6f, steps = 3)
        SectionHeader("题量：${mState.cfgRounds} 题")
        Slider(value = mState.cfgRounds.toFloat(), onValueChange = { mViewModel.setCfgRounds(it.toInt()) }, valueRange = 3f..20f, steps = 16)
        SectionHeader("每题：${mState.cfgSeconds} 秒")
        Slider(value = mState.cfgSeconds.toFloat(), onValueChange = { mViewModel.setCfgSeconds(it.toInt()) }, valueRange = 8f..60f, steps = 12)
        SectionHeader("难度")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            listOf(1 to "简单", 2 to "中等", 3 to "困难").forEach { (mLevel, mName) ->
                TagChip(mText = mName, mSelected = mState.cfgDifficulty.contains(mLevel), mOnClick = { mViewModel.toggleCfgDifficulty(mLevel) })
            }
        }
        SectionHeader("模式")
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .background(if (mState.cfgMode != MODE_EXTREME) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) else mWenmo.card, RoundedCornerShape(WenmoDimens.cardRadius.dp))
                    .clickable { mViewModel.setCfgMode(MODE_STANDARD) }
                    .padding(WenmoDimens.lg.dp)
            ) {
                Text(text = "标准", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (mState.cfgMode != MODE_EXTREME) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
            }
            Box(
                Modifier
                    .weight(1f)
                    .background(if (mState.cfgMode == MODE_EXTREME) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) else mWenmo.card, RoundedCornerShape(WenmoDimens.cardRadius.dp))
                    .clickable { mViewModel.setCfgMode(MODE_EXTREME) }
                    .padding(WenmoDimens.lg.dp)
            ) {
                Text(text = "极限", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (mState.cfgMode == MODE_EXTREME) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
            }
        }
        if (mState.cfgMode == MODE_EXTREME) {
            SectionHeader("限时：${mState.cfgDurationMinutes} 分钟")
            Slider(value = mState.cfgDurationMinutes.toFloat(), onValueChange = { mViewModel.setCfgDuration(it.toInt()) }, valueRange = 1f..10f, steps = 8)
        }
        WenmoButton(mText = "创建房间", mOnClick = { mViewModel.createRoom() }, mModifier = Modifier.fillMaxWidth())
    }
}

// ============ 等待大厅 ============

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomLobby(
    mState: RoomUiState,
    mViewModel: RoomViewModel,
    mVoiceState: VoiceState,
    onChat: () -> Unit,
    onStartVoice: () -> Unit,
    onOpenUser: (Int) -> Unit
) {
    val mRoom = mState.room ?: return
    val mIsHost = mRoom.hostId == mRoom.myId
    val mAllReady = mRoom.players.filter { it.online }.all { it.ready }
    val mClipboard = LocalClipboardManager.current
    val mContext = LocalContext.current
    val mWenmo = LocalWenmoColors.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        WenmoTopBar("等待大厅", mOnBack = {
            mViewModel.stopVoice()
            mViewModel.leaveRoom()
        })
        // 房间号
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(WenmoDimens.lg.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(text = "房间号", fontSize = 12.sp, color = mWenmo.onSurfaceVariant)
                    Text(text = mRoom.code, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
                }
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "分享房间",
                    tint = mWenmo.onSurfaceVariant,
                    modifier = Modifier
                        .size(WenmoDimens.minTouch.dp)
                        .clickable { shareRoom(mContext, mRoom.code) }
                        .padding(WenmoDimens.md.dp)
                )
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "复制房间号",
                    tint = mWenmo.onSurfaceVariant,
                    modifier = Modifier
                        .size(WenmoDimens.minTouch.dp)
                        .clickable {
                            mClipboard.setText(AnnotatedString(mRoom.code))
                            Toast.makeText(mContext, "已复制", Toast.LENGTH_SHORT).show()
                        }
                        .padding(WenmoDimens.md.dp)
                )
            }
        }
        // 玩家
        SectionHeader("玩家（${mRoom.players.size}/${mRoom.config?.maxPlayers ?: mState.cfgMaxPlayers}）")
        mRoom.players.forEach { mPlayer ->
            val mCanOpen = !mPlayer.isGuest && mPlayer.userId > 0
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (mCanOpen) Modifier.clickable { onOpenUser(mPlayer.userId) } else Modifier)
                        .padding(WenmoDimens.md.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
                ) {
                    val mLevel = if (mPlayer.userId == mRoom.myId) mVoiceState.micLevel
                    else (mVoiceState.levels[mPlayer.userId.toLong()] ?: 0f)
                    PlayerAvatar(
                        mUserId = mPlayer.userId,
                        mNickname = mPlayer.nickname,
                        mAvatar = mPlayer.avatar,
                        mSize = 42.dp,
                        mRing = true,
                        mOnline = mPlayer.online,
                        mSpeaking = mVoiceState.enabled && mLevel > 0.08f,
                        mMuted = mPlayer.userId == mRoom.myId && mVoiceState.enabled && mVoiceState.muted
                    )
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WenmoDimens.xs.dp)) {
                            Text(text = mPlayer.nickname, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (mPlayer.host) WenmoBadge(mText = "房主", mColor = mWenmo.gold)
                            if (mPlayer.isGuest) WenmoBadge(mText = "游客", mColor = mWenmo.onSurfaceVariant)
                            if (mPlayer.voiceEnabled) WenmoBadge(mText = "语音", mColor = mWenmo.info)
                        }
                        mPlayer.ipLocation?.takeIf { it.isNotBlank() }?.let {
                            Text(text = it, fontSize = 12.sp, color = mWenmo.onSurfaceVariant)
                        }
                    }
                    if (!mPlayer.online) WenmoBadge(mText = "离线", mColor = mWenmo.onSurfaceVariant)
                    else if (mPlayer.ready) WenmoBadge(mText = "已准备", mColor = mWenmo.success)
                    else WenmoBadge(mText = "未准备", mColor = mWenmo.warning)
                }
            }
        }
        // 语音
        VoicePanel(
            mState = mVoiceState,
            mMyUserId = mRoom.myId,
            mPlayers = mRoom.players,
            mOnStart = onStartVoice,
            mOnToggleMute = { mViewModel.toggleVoiceMute() },
            mOnLeave = { mViewModel.stopVoice() },
            mOnSwitchRelay = { mViewModel.switchVoiceToRelay() },
            mOnSwitchP2P = { mViewModel.switchVoiceToP2P() }
        )
        // 操作
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            WenmoButton(
                mText = if (mRoom.players.firstOrNull { it.userId == mRoom.myId }?.ready == true) "取消准备" else "准备",
                mOnClick = { mViewModel.toggleReady() },
                mModifier = Modifier.weight(1f)
            )
            if (mIsHost) {
                WenmoButton(
                    mText = "开始对局",
                    mOnClick = { mViewModel.startGame() },
                    mModifier = Modifier.weight(1f),
                    mEnabled = mAllReady && mRoom.players.size >= 2
                )
            }
        }
        if (mIsHost) {
            SectionHeader("设置（房主）")
            HostSettings(mState, mViewModel)
            WenmoButton(mText = "保存设置", mOnClick = { mViewModel.updateRoom() }, mModifier = Modifier.fillMaxWidth())
        }
        WenmoButton(mText = "聊天", mOnClick = onChat, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostSettings(mState: RoomUiState, mViewModel: RoomViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
        SectionHeader("题量：${mState.cfgRounds} 题")
        Slider(value = mState.cfgRounds.toFloat(), onValueChange = { mViewModel.setCfgRounds(it.toInt()) }, valueRange = 3f..20f, steps = 16)
        SectionHeader("每题：${mState.cfgSeconds} 秒")
        Slider(value = mState.cfgSeconds.toFloat(), onValueChange = { mViewModel.setCfgSeconds(it.toInt()) }, valueRange = 8f..60f, steps = 12)
    }
}

// ============ 对局页 ============

@Composable
private fun RoomPlay(
    mState: RoomUiState,
    mViewModel: RoomViewModel,
    mVoiceState: VoiceState,
    onStartVoice: () -> Unit,
    onOpenUser: (Int) -> Unit
) {
    val mGame = mState.game ?: return
    val mQuestion = mGame.question ?: return
    var mInputText by remember(mQuestion.id) { mutableStateOf("") }
    var mNow by remember { mutableStateOf(mViewModel.serverNow()) }

    LaunchedEffect(mGame.matchId) {
        while (true) {
            kotlinx.coroutines.delay(500)
            mNow = mViewModel.serverNow()
        }
    }

    val mRoom = mState.room
    val mSecondsTotal = (mQuestion.duration ?: mGame.secondsPerQuestion ?: 20).coerceAtLeast(1)
    val mDeadline = mQuestion.deadline ?: mGame.deadline
    val mRemainSec = if (mDeadline != null) (((mDeadline - mNow) / 1000).coerceAtLeast(0)).toInt() else mSecondsTotal
    val mIsReveal = mGame.phase == "reveal"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        // 顶栏：进度 + 计分横滑 + 倒计时
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "第 ${mGame.index}/${mGame.total} 题",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            CountdownRing(mProgress = mRemainSec.toFloat() / mSecondsTotal, mSecondsLeft = mRemainSec, mSize = 52)
        }
        PlayerScoreStrip(mRoom, mGame, mVoiceState, onOpenUser)
        VoicePanel(
            mState = mVoiceState,
            mMyUserId = mRoom?.myId ?: 0,
            mPlayers = mRoom?.players ?: emptyList(),
            mOnStart = onStartVoice,
            mOnToggleMute = { mViewModel.toggleVoiceMute() },
            mOnLeave = { mViewModel.stopVoice() },
            mOnSwitchRelay = { mViewModel.switchVoiceToRelay() },
            mOnSwitchP2P = { mViewModel.switchVoiceToP2P() }
        )
        RoomQuestionCard(mQuestion)

        if (mIsReveal) {
            RoomRevealPanel(mGame)
        } else if (mState.myAnswered) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "已作答 · 等待其他玩家（${mGame.answeredIds.size} 人已交）",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(WenmoDimens.lg.dp)
                )
            }
        } else if (mQuestion.mode == "choice" && mQuestion.options.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                mQuestion.options.forEachIndexed { mIdx, mOption ->
                    val mOptState = when {
                        mState.selectedOption == mIdx -> OptionState.SELECTED
                        else -> OptionState.NORMAL
                    }
                    OptionItem(
                        mIndex = mIdx, mText = mOption, mState = mOptState,
                        mOnClick = { mViewModel.submitChoice(mIdx) }
                    )
                }
            }
        } else {
            TextField(value = mInputText, onValueChange = { mInputText = it }, label = "输入答案", modifier = Modifier.fillMaxWidth())
            WenmoButton(
                mText = "提交答案",
                mEnabled = mInputText.isNotBlank(),
                mModifier = Modifier.fillMaxWidth(),
                mOnClick = { mViewModel.submitText(mInputText.trim()) }
            )
        }
        Spacer(Modifier.height(WenmoDimens.xl.dp))
    }
}

/** 玩家实时计分横滑条：头像 + 得分，语音说话时显示主色光环 */
@Composable
private fun PlayerScoreStrip(
    mRoom: RoomSnapshot?,
    mGame: GameView,
    mVoiceState: VoiceState,
    onOpenUser: (Int) -> Unit
) {
    val mPlayers = mRoom?.players ?: return
    val mWenmo = LocalWenmoColors.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
        items(mPlayers, key = { it.userId }) { mPlayer ->
            val mAnswered = mGame.answeredIds.contains(mPlayer.userId)
            val mIsSelf = mPlayer.userId == mRoom.myId
            val mLevel = if (mIsSelf) mVoiceState.micLevel
            else (mVoiceState.levels[mPlayer.userId.toLong()] ?: 0f)
            val mCanOpen = !mPlayer.isGuest && mPlayer.userId > 0
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .background(
                        if (mAnswered) MiuixTheme.colorScheme.primary.copy(alpha = 0.1f) else mWenmo.card,
                        RoundedCornerShape(WenmoDimens.cardRadius.dp)
                    )
                    .then(if (mCanOpen) Modifier.clickable { onOpenUser(mPlayer.userId) } else Modifier)
                    .padding(horizontal = WenmoDimens.md.dp, vertical = WenmoDimens.sm.dp)
            ) {
                PlayerAvatar(
                    mUserId = mPlayer.userId,
                    mNickname = mPlayer.nickname,
                    mAvatar = mPlayer.avatar,
                    mSize = 36.dp,
                    mRing = mAnswered || mVoiceState.enabled,
                    mSpeaking = mVoiceState.enabled && mLevel > 0.08f,
                    mMuted = mIsSelf && mVoiceState.enabled && mVoiceState.muted
                )
                Text(text = mPlayer.nickname.take(4), fontSize = 10.sp, color = mWenmo.onSurfaceVariant)
                Text(text = "${mPlayer.score}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 房间题干卡 */
@Composable
private fun RoomQuestionCard(mQuestion: QuestionView) {
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                mQuestion.workTitle?.let { WenmoBadge(mText = it, mColor = MiuixTheme.colorScheme.primary) }
                mQuestion.qtype?.let { WenmoBadge(mText = it, mColor = mWenmo.info) }
                WenmoBadge(mText = "难度 ${mQuestion.difficulty}", mColor = mWenmo.warning)
            }
            Text(text = mQuestion.question, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
        }
    }
}

/** 揭晓面板：正确答案 + 解析 + 每名玩家得分明细 */
@Composable
private fun RoomRevealPanel(mGame: GameView) {
    val mReveal = mGame.reveal ?: return
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            mReveal.correctText?.let {
                Text(text = "正确答案：$it", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = mWenmo.success)
            }
            mReveal.explanation?.takeIf { it.isNotBlank() }?.let {
                Text(text = "解析：$it", fontSize = 14.sp, color = mWenmo.onSurfaceVariant, lineHeight = 20.sp)
            }
            if (mReveal.answers.isNotEmpty()) {
                SectionHeader("本题得分")
                mReveal.answers.forEach { mAns ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
                    ) {
                        PlayerAvatar(
                            mUserId = mAns.userId,
                            mNickname = mAns.nickname,
                            mAvatar = mAns.avatar,
                            mSize = 28.dp,
                            mRing = false
                        )
                        Text(text = mAns.nickname, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if ((mAns.streakBonus ?: 0) > 0) WenmoBadge(mText = "连击 +${mAns.streakBonus}", mColor = mWenmo.warning)
                        Text(
                            text = if (mAns.correct) "+${mAns.points}" else "0",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mAns.correct) mWenmo.success else mWenmo.danger
                        )
                    }
                }
            }
            Text(text = "下一题即将开始…", fontSize = 13.sp, color = mWenmo.onSurfaceVariant)
        }
    }
}

// ============ 结算页 ============

@Composable
private fun RoomResults(mState: RoomUiState, mViewModel: RoomViewModel, onOpenUser: (Int) -> Unit) {
    val mOver: GameOverView = mState.gameOver ?: return
    val mWenmo = LocalWenmoColors.current
    val mRankColor = { mRank: Int ->
        when (mRank) {
            1 -> mWenmo.gold
            2 -> mWenmo.onSurfaceVariant
            3 -> androidx.compose.ui.graphics.Color(0xFFB07A4A)
            else -> mWenmo.onSurfaceVariant
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        SmallTitle(text = "对局结束")
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(WenmoDimens.lg.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatTile(mValue = "${mOver.questionCount}", mLabel = "题数")
                StatTile(mValue = "${mOver.standings.size}", mLabel = "玩家")
                StatTile(mValue = mOver.standings.firstOrNull()?.let { "${it.score}" } ?: "0", mLabel = "冠军分")
            }
        }
        SectionHeader("最终排名")
        mOver.standings.forEach { mEntry ->
            val mRoomPlayer = mState.room?.players?.firstOrNull { it.userId == mEntry.userId }
            val mCanOpen = mRoomPlayer != null && !mRoomPlayer.isGuest && mEntry.userId > 0
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (mCanOpen) Modifier.clickable { onOpenUser(mEntry.userId) } else Modifier)
                        .padding(WenmoDimens.md.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
                ) {
                    Text(
                        text = "${mEntry.rank}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = mRankColor(mEntry.rank),
                        modifier = Modifier.width(24.dp)
                    )
                    PlayerAvatar(
                        mUserId = mEntry.userId,
                        mNickname = mEntry.nickname,
                        mAvatar = mEntry.avatar,
                        mSize = 38.dp,
                        mRing = false
                    )
                    Column(Modifier.weight(1f)) {
                        Text(text = mEntry.nickname, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "答对 ${mEntry.correctCount} · 连击 ${mEntry.streak}",
                            fontSize = 12.sp,
                            color = mWenmo.onSurfaceVariant
                        )
                    }
                    Text(text = "${mEntry.score}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
                }
            }
        }
        WenmoButton(mText = "再来一局", mOnClick = { mViewModel.backToLobby() }, mModifier = Modifier.fillMaxWidth())
        WenmoButton(mText = "退出房间", mOnClick = {
            mViewModel.stopVoice()
            mViewModel.leaveRoom()
        }, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}
