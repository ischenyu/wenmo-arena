package top.wenmo.arena.feature.practice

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import top.wenmo.arena.ui.common.WCheckbox as Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.ui.common.WDialog as Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import kotlinx.coroutines.delay
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.ui.common.OptionState
import top.wenmo.arena.network.PracticeAnswerResult
import top.wenmo.arena.network.PracticeQuestion
import top.wenmo.arena.network.dto.WorkDto
import top.wenmo.arena.ui.common.CountdownRing
import top.wenmo.arena.ui.common.LoadingBox
import top.wenmo.arena.ui.common.OptionItem
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.StatTile
import top.wenmo.arena.ui.common.TagChip
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WSlider as Slider
import top.wenmo.arena.ui.common.WSmallTitle as SmallTitle
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextField as TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 单人练习页：配置 → 答题 → 结算 三段式 */
@Composable
fun PracticeScreen(mViewModel: PracticeViewModel = viewModel { PracticeViewModel() }) {
    val mState by mViewModel.state.collectAsStateWithLifecycle()
    val mContext = LocalContext.current

    LaunchedEffect(Unit) {
        mViewModel.toast.collect { Toast.makeText(mContext, it, Toast.LENGTH_SHORT).show() }
    }

    when (mState.stage) {
        PracticeStage.SETUP -> PracticeSetup(mState, mViewModel)
        PracticeStage.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingBox("正在出题…")
        }
        PracticeStage.PLAYING -> PracticePlay(mState, mViewModel)
        PracticeStage.FINISHED -> PracticeResult(mState, mViewModel)
    }
}

// ============ 配置页 ============

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeSetup(mState: PracticeUiState, mViewModel: PracticeViewModel) {
    val mWenmo = LocalWenmoColors.current
    var mShowWorks by remember { mutableStateOf(false) }

    WenmoPage(mTitle = "单人练习", mSubtitle = "自选范围刷题 · 标准 / 极限模式") {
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
        if (mState.qtypes.isNotEmpty()) {
            SectionHeader("题型")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                TagChip(mText = "全部", mSelected = mState.selectedQtypes.isEmpty(), mOnClick = { mViewModel.clearQTypes() })
                mState.qtypes.forEach { mType ->
                    TagChip(mText = mType, mSelected = mState.selectedQtypes.contains(mType), mOnClick = { mViewModel.toggleQType(mType) })
                }
            }
        }
        SectionHeader("作品")
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { mShowWorks = true }
                    .padding(WenmoDimens.lg.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (mState.selectedWorkIds.isEmpty()) "不限制（全题库）" else "已选 ${mState.selectedWorkIds.size} 部作品",
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(text = "选择 ›", fontSize = 14.sp, color = MiuixTheme.colorScheme.primary)
            }
        }
        SectionHeader("难度")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
            listOf(1 to "简单", 2 to "中等", 3 to "困难").forEach { (mLevel, mName) ->
                TagChip(mText = mName, mSelected = mState.difficulty.contains(mLevel), mOnClick = { mViewModel.toggleDifficulty(mLevel) })
            }
        }
        SectionHeader("题量：${mState.rounds} 题")
        Slider(
            value = mState.rounds.toFloat(),
            onValueChange = { mViewModel.setRounds(it.toInt()) },
            valueRange = 5f..20f,
            steps = 14
        )
        SectionHeader("模式")
        Row(horizontalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            ModeCard(
                mTitle = "标准模式",
                mDesc = "按题量作答",
                mSelected = mState.mode != MODE_EXTREME,
                mModifier = Modifier.weight(1f),
                mOnClick = { mViewModel.setMode(MODE_STANDARD) }
            )
            ModeCard(
                mTitle = "极限模式",
                mDesc = "限时冲刺",
                mSelected = mState.mode == MODE_EXTREME,
                mModifier = Modifier.weight(1f),
                mOnClick = { mViewModel.setMode(MODE_EXTREME) }
            )
        }
        if (mState.mode == MODE_EXTREME) {
            SectionHeader("限时：${mState.durationMinutes} 分钟")
            Slider(
                value = mState.durationMinutes.toFloat(),
                onValueChange = { mViewModel.setDurationMinutes(it.toInt()) },
                valueRange = 1f..10f,
                steps = 8
            )
        }
        mState.errorMessage?.let {
            Text(text = it, fontSize = 14.sp, color = mWenmo.danger)
        }
        WenmoButton(mText = "开始练习", mOnClick = { mViewModel.startPractice() }, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }

    if (mShowWorks) {
        WorksPickerDialog(
            mWorks = mState.works,
            mSelected = mState.selectedWorkIds,
            mOnToggle = { mViewModel.toggleWork(it) },
            mOnDismiss = { mShowWorks = false }
        )
    }
}

/** 模式选择卡 */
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
            .padding(WenmoDimens.lg.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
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

/** 作品多选弹窗 */
@Composable
private fun WorksPickerDialog(
    mWorks: List<WorkDto>,
    mSelected: Set<Int>,
    mOnToggle: (Int) -> Unit,
    mOnDismiss: () -> Unit
) {
    Dialog(onDismissRequest = mOnDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(WenmoDimens.lg.dp)) {
                Text(text = "选择作品", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(WenmoDimens.md.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (mWorks.isEmpty()) {
                        Text(text = "该科目暂无作品", fontSize = 14.sp, color = LocalWenmoColors.current.onSurfaceVariant)
                    }
                    mWorks.forEach { mWork ->
                        val mId = mWork.id ?: return@forEach
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { mOnToggle(mId) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = mSelected.contains(mId), onCheckedChange = { mOnToggle(mId) })
                            Text(text = mWork.title ?: "", fontSize = 15.sp, modifier = Modifier.weight(1f))
                            mWork.questionCount?.let {
                                Text(text = "$it 题", fontSize = 12.sp, color = LocalWenmoColors.current.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(WenmoDimens.md.dp))
                WenmoButton(mText = "完成", mOnClick = mOnDismiss, mModifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ============ 答题页 ============

@Composable
private fun PracticePlay(mState: PracticeUiState, mViewModel: PracticeViewModel) {
    val mQuestion = mState.questions.getOrNull(mState.questionIndex) ?: return
    var mSelectedIndex by remember(mQuestion.id) { mutableIntStateOf(-1) }
    var mInputText by remember(mQuestion.id) { mutableStateOf("") }
    var mNow by remember { mutableStateOf(mViewModel.serverNow()) }

    LaunchedEffect(mState.session?.sessionId) {
        while (true) {
            delay(500)
            mNow = mViewModel.serverNow()
        }
    }

    val mEndsAt = mState.session?.endsAt
    val mIsExtreme = mState.session?.mode == MODE_EXTREME

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "第 ${mState.questionIndex + 1} 题 · 共 ${mState.questions.size} 题",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(text = "得分 ${mState.score}", fontSize = 14.sp, color = MiuixTheme.colorScheme.primary)
            if (mIsExtreme && mEndsAt != null) {
                Spacer(Modifier.width(WenmoDimens.md.dp))
                val mRemainSec = ((mEndsAt - mNow) / 1000).coerceAtLeast(0).toInt()
                val mTotalSec = (mState.durationMinutes * 60).coerceAtLeast(1)
                CountdownRing(mProgress = mRemainSec.toFloat() / mTotalSec, mSecondsLeft = mRemainSec, mSize = 44)
            }
        }
        QuestionCard(mQuestion = mQuestion)

        if (mState.lastResult == null) {
            if (mQuestion.mode == "choice" && mQuestion.options.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                    mQuestion.options.forEachIndexed { mIdx, mOption ->
                        OptionItem(
                            mIndex = mIdx,
                            mText = mOption,
                            mState = if (mSelectedIndex == mIdx) OptionState.SELECTED else OptionState.NORMAL,
                            mOnClick = { mSelectedIndex = mIdx }
                        )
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
                TextField(
                    value = mInputText,
                    onValueChange = { mInputText = it },
                    label = "输入答案",
                    modifier = Modifier.fillMaxWidth()
                )
                WenmoButton(
                    mText = "提交答案",
                    mEnabled = mInputText.isNotBlank(),
                    mLoading = mState.isSubmitting,
                    mModifier = Modifier.fillMaxWidth(),
                    mOnClick = { mViewModel.submitAnswer(null, mInputText.trim()) }
                )
            }
        } else {
            RevealPanel(mResult = mState.lastResult, mQuestion = mQuestion, mOnNext = { mViewModel.nextQuestion() })
        }
        Spacer(Modifier.height(WenmoDimens.xl.dp))
    }
}

/** 题干卡（练习） */
@Composable
fun QuestionCard(mQuestion: PracticeQuestion) {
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

/** 揭晓面板（练习）：对/错 + 正确答案 + 解析 + 得分 */
@Composable
fun RevealPanel(mResult: PracticeAnswerResult, mQuestion: PracticeQuestion, mOnNext: () -> Unit) {
    val mWenmo = LocalWenmoColors.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WenmoDimens.lg.dp), verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)) {
                Icon(
                    imageVector = if (mResult.correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                    contentDescription = if (mResult.correct) "答对" else "答错",
                    tint = if (mResult.correct) mWenmo.success else mWenmo.danger,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = if (mResult.correct) "回答正确 +${mResult.points} 分" else "回答错误",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (mResult.correct) mWenmo.success else mWenmo.danger
                )
            }
            mResult.correctText?.let {
                Text(text = "正确答案：$it", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            mResult.explanation?.takeIf { it.isNotBlank() }?.let {
                Text(text = "解析：$it", fontSize = 14.sp, color = mWenmo.onSurfaceVariant, lineHeight = 20.sp)
            }
            WenmoButton(mText = "下一题 ›", mOnClick = mOnNext, mModifier = Modifier.fillMaxWidth())
        }
    }
}

// ============ 结算页 ============

@Composable
private fun PracticeResult(mState: PracticeUiState, mViewModel: PracticeViewModel) {
    val mWenmo = LocalWenmoColors.current
    val mAnswered = mState.review.size.coerceAtLeast(1)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        SmallTitle(text = "练习结束")
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(WenmoDimens.lg.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatTile(mValue = "${mState.score}", mLabel = "总分")
                StatTile(mValue = "${mState.correctCount}/${mState.review.size}", mLabel = "正确")
                StatTile(mValue = "${mState.correctCount * 100 / mAnswered}%", mLabel = "正确率")
            }
        }
        SectionHeader("作答回顾")
        mState.review.forEachIndexed { mIdx, mItem ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(WenmoDimens.md.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
                ) {
                    Icon(
                        imageVector = if (mItem.correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                        contentDescription = if (mItem.correct) "答对" else "答错",
                        tint = if (mItem.correct) mWenmo.success else mWenmo.danger,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(text = "${mIdx + 1}. ${mItem.question.question}", fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 2)
                    Text(text = "+${mItem.points}", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
                }
            }
        }
        WenmoButton(mText = "再来一局", mOnClick = { mViewModel.backToSetup() }, mModifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(WenmoDimens.xxl.dp))
    }
}
