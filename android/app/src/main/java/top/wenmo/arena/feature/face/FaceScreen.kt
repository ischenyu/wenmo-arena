package top.wenmo.arena.feature.face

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import kotlinx.coroutines.delay
import top.wenmo.arena.network.FaceQuestion
import top.wenmo.arena.network.FaceSide
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.ui.common.OptionState
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.TagChip
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.LoadingBox
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 面对面 PK：配置 → 双记分牌轮换答题 → 结算 */
@Composable
fun FaceScreen(mViewModel: FaceViewModel = viewModel { FaceViewModel() }) {
    val mState by mViewModel.state.collectAsStateWithLifecycle()
    val mContext = LocalContext.current

    LaunchedEffect(Unit) {
        mViewModel.toast.collect { Toast.makeText(mContext, it, Toast.LENGTH_SHORT).show() }
    }

    when (mState.stage) {
        FaceStage.SETUP -> FaceSetup(mState, mViewModel)
        FaceStage.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingBox("正在开局…") }
        FaceStage.PLAYING -> FacePlay(mState, mViewModel)
        FaceStage.FINISHED -> FaceResult(mState, mViewModel)
    }
}

// ============ 配置页 ============

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FaceSetup(mState: FaceUiState, mViewModel: FaceViewModel) {
    val mWenmo = LocalWenmoColors.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        SmallTitle(text = "面对面 PK")
        SectionHeader("对战方式")
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            ModeCard("同机对战", "一台设备轮换作答", !mState.isOnline, Modifier.weight(1f)) { mViewModel.setIsOnline(false) }
            ModeCard("账号对战", "双方成绩入排行榜", mState.isOnline, Modifier.weight(1f)) { mViewModel.setIsOnline(true) }
        }
        if (mState.isOnline) {
            TextField(
                value = mState.opponentUsername,
                onValueChange = { mViewModel.setOpponentUsername(it) },
                label = "对方用户名",
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = mState.opponentPassword,
                onValueChange = { mViewModel.setOpponentPassword(it) },
                label = "对方密码",
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            TextField(
                value = mState.opponentNickname,
                onValueChange = { mViewModel.setOpponentNickname(it) },
                label = "对方昵称",
                modifier = Modifier.fillMaxWidth()
            )
        }
        SectionHeader("科目")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            mState.subjects.forEach { mSubject ->
                TagChip(
                    mText = mSubject.name ?: mSubject.code ?: "",
                    mSelected = mState.subject == mSubject.code,
                    mOnClick = { mViewModel.selectSubject(mSubject.code ?: "chinese") }
                )
            }
        }
        if (mState.levels.isNotEmpty()) {
            SectionHeader("学段")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                TagChip(mText = "不限", mSelected = mState.maxLevel == 0, mOnClick = { mViewModel.setMaxLevel(0) })
                mState.levels.forEach { (mRank, mName) ->
                    TagChip(mText = mName, mSelected = mState.maxLevel == mRank, mOnClick = { mViewModel.setMaxLevel(mRank) })
                }
            }
        }
        SectionHeader("每人题量：${mState.rounds} 题")
        Slider(value = mState.rounds.toFloat(), onValueChange = { mViewModel.setRounds(it.toInt()) }, valueRange = 4f..10f, steps = 5)
        SectionHeader("模式")
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            ModeCard("标准", "按题量", mState.mode != MODE_EXTREME, Modifier.weight(1f)) { mViewModel.setMode(MODE_STANDARD) }
            ModeCard("极限", "限时冲刺", mState.mode == MODE_EXTREME, Modifier.weight(1f)) { mViewModel.setMode(MODE_EXTREME) }
        }
        if (mState.mode == MODE_EXTREME) {
            SectionHeader("限时：${mState.durationMinutes} 分钟")
            Slider(value = mState.durationMinutes.toFloat(), onValueChange = { mViewModel.setDurationMinutes(it.toInt()) }, valueRange = 1f..10f, steps = 8)
        }
        mState.errorMessage?.let { Text(text = it, fontSize = 14.sp, color = mWenmo.danger) }
        WenmoButton(mText = "开始对战", mOnClick = { mViewModel.startMatch() }, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}

@Composable
private fun ModeCard(mTitle: String, mDesc: String, mSelected: Boolean, mModifier: Modifier, mOnClick: () -> Unit) {
    val mWenmo = LocalWenmoColors.current
    Column(
        mModifier
            .background(
                if (mSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) else mWenmo.card,
                RoundedCornerShape(WenmoDimens.cardRadius.dp)
            )
            .clickable { mOnClick() }
            .padding(WenmoDimens.lg.dp)
    ) {
        Text(
            text = mTitle,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (mSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
        )
        Text(text = mDesc, fontSize = 12.sp, color = mWenmo.onSurfaceVariant)
    }
}

// ============ 对战页 ============

@Composable
private fun FacePlay(mState: FaceUiState, mViewModel: FaceViewModel) {
    val mWenmo = LocalWenmoColors.current
    val mFace = mState.face ?: return
    val mIsExtreme = mFace.mode == MODE_EXTREME
    var mNow by remember { mutableStateOf(ServiceServerNow()) }

    LaunchedEffect(mFace.matchId) {
        while (true) {
            delay(500)
            mNow = ServiceServerNow()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        // 双记分牌
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            ScoreCard(
                mName = mFace.host?.nickname ?: "玩家一",
                mScore = mFace.host?.score ?: 0,
                mProgress = "${mFace.host?.answeredCount ?: 0}/${mFace.host?.total ?: 0}",
                mActive = mState.activeSide == "host",
                mModifier = Modifier.weight(1f)
            )
            ScoreCard(
                mName = mFace.guest?.nickname ?: "玩家二",
                mScore = mFace.guest?.score ?: 0,
                mProgress = "${mFace.guest?.answeredCount ?: 0}/${mFace.guest?.total ?: 0}",
                mActive = mState.activeSide == "guest",
                mModifier = Modifier.weight(1f)
            )
        }
        if (mIsExtreme && mFace.endsAt != null) {
            val mRemainSec = ((mFace.endsAt - mNow) / 1000).coerceAtLeast(0).toInt()
            Text(
                text = "剩余 ${mRemainSec / 60}:${(mRemainSec % 60).toString().padStart(2, '0')}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (mRemainSec <= 30) mWenmo.warning else mWenmo.onSurfaceVariant
            )
        }
        // 换边切换
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            TagChip(mText = "我方作答", mSelected = mState.activeSide == "host", mOnClick = { mViewModel.setActiveSide("host") })
            TagChip(mText = "对方作答", mSelected = mState.activeSide == "guest", mOnClick = { mViewModel.setActiveSide("guest") })
        }

        val mSide = if (mState.activeSide == "guest") mFace.guest else mFace.host
        val mQuestion = mSide?.question
        if (mQuestion == null) {
            LoadingBox("等待出题…")
        } else {
            FaceQuestionCard(mQuestion)
            if (mState.reveal != null) {
                FaceRevealCard(mState.reveal!!)
            } else if (mSide.finished) {
                Text(text = "该侧已全部作答，请切换到另一方", fontSize = 14.sp, color = mWenmo.onSurfaceVariant)
            } else {
                FaceAnswerSection(mState, mViewModel, mQuestion)
            }
        }
        Spacer(Modifier.height(WenmoDimens.xl.dp))
    }
}

private fun ServiceServerNow(): Long = top.wenmo.arena.di.ServiceLocator.wsClient.serverNow()

/** 记分牌卡 */
@Composable
private fun ScoreCard(mName: String, mScore: Int, mProgress: String, mActive: Boolean, mModifier: Modifier) {
    val mWenmo = LocalWenmoColors.current
    Row(
        mModifier
            .background(
                if (mActive) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) else mWenmo.card,
                RoundedCornerShape(WenmoDimens.cardRadius.dp)
            )
            .padding(WenmoDimens.lg.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text = mName.take(1), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(WenmoDimens.md.dp))
        Column(Modifier.weight(1f)) {
            Text(text = mName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(text = "$mProgress 题", fontSize = 12.sp, color = mWenmo.onSurfaceVariant)
        }
        Text(text = "$mScore", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
    }
}

/** 面对面题干卡 */
@Composable
private fun FaceQuestionCard(mQuestion: FaceQuestion) {
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                mQuestion.workTitle?.let { WenmoBadge(mText = it, mColor = MiuixTheme.colorScheme.primary) }
                mQuestion.qtype?.let { WenmoBadge(mText = it, mColor = mWenmo.info) }
            }
            Text(text = mQuestion.question, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
        }
    }
}

/** 答题区（选项或输入） */
@Composable
private fun FaceAnswerSection(mState: FaceUiState, mViewModel: FaceViewModel, mQuestion: FaceQuestion) {
    var mSelectedIndex by remember(mQuestion.id) { mutableIntStateOf(-1) }
    var mInputText by remember(mQuestion.id) { mutableStateOf("") }

    if (mQuestion.mode == "choice" && mQuestion.options.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            mQuestion.options.forEachIndexed { mIdx, mOption ->
                OptionRow(mIdx, mOption, mSelectedIndex == mIdx) { mSelectedIndex = mIdx }
            }
        }
        WenmoButton(
            mText = "提交答案",
            mEnabled = mSelectedIndex >= 0,
            mLoading = mState.isSubmitting,
            mModifier = Modifier.fillMaxWidth(),
            mOnClick = { mViewModel.submitAnswer(mSelectedIndex, mQuestion.options.getOrNull(mSelectedIndex)) }
        )
    } else {
        TextField(value = mInputText, onValueChange = { mInputText = it }, label = "输入答案", modifier = Modifier.fillMaxWidth())
        WenmoButton(
            mText = "提交答案",
            mEnabled = mInputText.isNotBlank(),
            mLoading = mState.isSubmitting,
            mModifier = Modifier.fillMaxWidth(),
            mOnClick = { mViewModel.submitAnswer(null, mInputText.trim()) }
        )
    }
}

@Composable
private fun OptionRow(mIndex: Int, mText: String, mSelected: Boolean, mOnClick: () -> Unit) {
    val mWenmo = LocalWenmoColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (mSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) else mWenmo.card, RoundedCornerShape(WenmoDimens.cardRadius.dp))
            .clickable { mOnClick() }
            .padding(WenmoDimens.lg.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = ('A' + mIndex).toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
        Spacer(Modifier.width(WenmoDimens.md.dp))
        Text(text = mText, fontSize = 15.sp)
    }
}

/** 本次揭晓卡 */
@Composable
private fun FaceRevealCard(mReveal: top.wenmo.arena.network.FaceReveal) {
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                Icon(
                    imageVector = if (mReveal.correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                    contentDescription = if (mReveal.correct) "答对" else "答错",
                    tint = if (mReveal.correct) mWenmo.success else mWenmo.danger,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (mReveal.correct) "正确 +${mReveal.points} 分" else "错误",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (mReveal.correct) mWenmo.success else mWenmo.danger
                )
            }
            mReveal.correctText?.let { Text(text = "正确答案：$it", fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            mReveal.explanation?.takeIf { it.isNotBlank() }?.let {
                Text(text = "解析：$it", fontSize = 14.sp, color = mWenmo.onSurfaceVariant, lineHeight = 20.sp)
            }
        }
    }
}

// ============ 结算页 ============

@Composable
private fun FaceResult(mState: FaceUiState, mViewModel: FaceViewModel) {
    val mWenmo = LocalWenmoColors.current
    val mFace = mState.face ?: return
    val mHostScore = mFace.host?.score ?: 0
    val mGuestScore = mFace.guest?.score ?: 0
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        SmallTitle(text = "对战结束")
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(WenmoDimens.lg.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = mFace.host?.nickname ?: "玩家一", fontSize = 14.sp, color = mWenmo.onSurfaceVariant)
                    Text(
                        text = "$mHostScore",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (mHostScore >= mGuestScore) mWenmo.gold else MiuixTheme.colorScheme.onSurface
                    )
                }
                Text(text = "VS", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = mWenmo.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = mFace.guest?.nickname ?: "玩家二", fontSize = 14.sp, color = mWenmo.onSurfaceVariant)
                    Text(
                        text = "$mGuestScore",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (mGuestScore > mHostScore) mWenmo.gold else MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Text(
            text = when {
                mHostScore > mGuestScore -> "${mFace.host?.nickname ?: "玩家一"} 获胜！"
                mGuestScore > mHostScore -> "${mFace.guest?.nickname ?: "玩家二"} 获胜！"
                else -> "平局！"
            },
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        WenmoButton(mText = "再来一局", mOnClick = { mViewModel.backToSetup() }, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}
