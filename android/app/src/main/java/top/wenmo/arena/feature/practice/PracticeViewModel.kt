package top.wenmo.arena.feature.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.network.ModeChannel.ModeRequestException
import top.wenmo.arena.network.PracticeAnswerResult
import top.wenmo.arena.network.PracticeQuestion
import top.wenmo.arena.network.PracticeSession
import top.wenmo.arena.network.WsClient
import top.wenmo.arena.network.dto.SubjectDto
import top.wenmo.arena.network.dto.WorkDto
import java.io.IOException

/** 单人练习阶段 */
enum class PracticeStage { SETUP, LOADING, PLAYING, FINISHED }

/** 单题作答回顾 */
data class PracticeReviewItem(
    val question: PracticeQuestion,
    val correct: Boolean,
    val points: Int
)

/** 练习页整体状态 */
data class PracticeUiState(
    val stage: PracticeStage = PracticeStage.SETUP,
    // 配置
    val subjects: List<SubjectDto> = emptyList(),
    val subject: String = "chinese",
    val levels: List<Pair<Int, String>> = emptyList(),
    val maxLevel: Int = 0,
    val qtypes: List<String> = emptyList(),
    val selectedQtypes: Set<String> = emptySet(),
    val works: List<WorkDto> = emptyList(),
    val selectedWorkIds: Set<Int> = emptySet(),
    val difficulty: Set<Int> = emptySet(),
    val rounds: Int = 10,
    val mode: String = MODE_STANDARD,
    val durationMinutes: Int = 5,
    // 对局
    val session: PracticeSession? = null,
    val questionIndex: Int = 0,
    val questions: List<PracticeQuestion> = emptyList(),
    val score: Int = 0,
    val correctCount: Int = 0,
    val answeredCount: Int = 0,
    val lastResult: PracticeAnswerResult? = null,
    // 结算
    val review: List<PracticeReviewItem> = emptyList(),
    // 通用
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

/** 单人练习 ViewModel：配置 → mode_request(practice_start) → 答题 → 结算 */
class PracticeViewModel(
    private val mApi: top.wenmo.arena.network.WenmoApi = ServiceLocator.api,
    private val mWs: WsClient = ServiceLocator.wsClient,
    private val mMode: top.wenmo.arena.network.ModeChannel = ServiceLocator.modeChannel,
    private val mServerNow: () -> Long = { ServiceLocator.wsClient.serverNow() }
) : ViewModel() {

    private val mState = MutableStateFlow(PracticeUiState())
    val state: StateFlow<PracticeUiState> = mState.asStateFlow()

    private val mToast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast: SharedFlow<String> = mToast.asSharedFlow()

    init {
        refreshSubjects()
        mWs.connect(ServiceLocator.appScope)
    }

    fun serverNow(): Long = mServerNow()

    fun refreshSubjects() {
        viewModelScope.launch {
            try {
                val mItems = mApi.getSubjects().items
                mState.update {
                    it.copy(
                        subjects = mItems,
                        subject = mItems.firstOrNull()?.code ?: "chinese",
                        levels = mItems.firstOrNull()?.levels?.mapNotNull { l ->
                            l.rank?.let { r -> r to (l.name ?: "L$r") }
                        } ?: emptyList()
                    )
                }
                loadSubjectDetail(mState.value.subject)
            } catch (e: Exception) {
                mToast.emit("科目加载失败：${e.message}")
            }
        }
    }

    /** 切换科目后联动加载题型与作品 */
    fun selectSubject(mCode: String) {
        mState.update { it.copy(subject = mCode, selectedQtypes = emptySet(), selectedWorkIds = emptySet()) }
        val mLevel = mState.value.subjects.firstOrNull { it.code == mCode }?.levels?.mapNotNull { l ->
            l.rank?.let { r -> r to (l.name ?: "L$r") }
        } ?: emptyList()
        mState.update { it.copy(levels = mLevel, maxLevel = 0) }
        loadSubjectDetail(mCode)
    }

    private fun loadSubjectDetail(mCode: String) {
        viewModelScope.launch {
            try {
                val mQTypes = mApi.getQuestionTypes(mCode).items
                val mWorks = mApi.getWorks(page = 1, pageSize = 50, subject = mCode).items
                mState.update { it.copy(qtypes = mQTypes, works = mWorks) }
            } catch (e: Exception) {
                mToast.emit("题型/作品加载失败：${e.message}")
            }
        }
    }

    fun toggleQType(mType: String) = mState.update {
        it.copy(selectedQtypes = it.selectedQtypes.toggle(mType))
    }

    fun clearQTypes() = mState.update { it.copy(selectedQtypes = emptySet()) }

    fun toggleWork(mWorkId: Int) = mState.update {
        it.copy(selectedWorkIds = it.selectedWorkIds.toggle(mWorkId))
    }

    fun toggleDifficulty(mLevel: Int) = mState.update {
        it.copy(difficulty = it.difficulty.toggle(mLevel))
    }

    fun setMaxLevel(mLevel: Int) = mState.update { it.copy(maxLevel = mLevel) }

    fun setRounds(mRounds: Int) = mState.update { it.copy(rounds = mRounds) }

    fun setMode(mMode: String) = mState.update { it.copy(mode = mMode) }

    fun setDurationMinutes(mMinutes: Int) = mState.update { it.copy(durationMinutes = mMinutes) }

    /** 开始练习：走 WS mode_request(practice_start) */
    fun startPractice() {
        val mS = mState.value
        mState.update { it.copy(stage = PracticeStage.LOADING, errorMessage = null) }
        viewModelScope.launch {
            try {
                val mSession = mMode.callDecoded(PracticeSession.serializer()) { mRequestId ->
                    buildJsonObject {
                        put("requestId", mRequestId)
                        put("action", "practice_start")
                        put("rounds", mS.rounds)
                        put("subject", mS.subject)
                        if (mS.maxLevel > 0) put("maxLevel", mS.maxLevel)
                        putJsonArray("workIds") { mS.selectedWorkIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        putJsonArray("qtypes") { mS.selectedQtypes.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        putJsonArray("difficulty") { mS.difficulty.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        put("mode", mS.mode)
                        if (mS.mode == MODE_EXTREME) put("durationMinutes", mS.durationMinutes)
                    }
                }
                if (mSession == null || mSession.questions.isEmpty()) {
                    mState.update { it.copy(stage = PracticeStage.SETUP, errorMessage = "题库中没有满足条件的题目，请放宽筛选") }
                    return@launch
                }
                mState.update {
                    it.copy(
                        stage = PracticeStage.PLAYING,
                        session = mSession,
                        questions = mSession.questions,
                        questionIndex = 0,
                        score = 0,
                        correctCount = 0,
                        answeredCount = 0,
                        lastResult = null,
                        review = emptyList()
                    )
                }
            } catch (e: ModeRequestException) {
                mState.update { it.copy(stage = PracticeStage.SETUP, errorMessage = e.mError) }
            } catch (e: Exception) {
                mState.update { it.copy(stage = PracticeStage.SETUP, errorMessage = "连接失败，请稍后重试") }
            }
        }
    }

    /** 提交当前题答案 */
    fun submitAnswer(mIndex: Int?, mText: String?) {
        val mS = mState.value
        val mSession = mS.session ?: return
        val mQuestion = mS.questions.getOrNull(mS.questionIndex) ?: return
        if (mS.isSubmitting || mS.lastResult != null) return
        mState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                val mResult = mMode.callDecoded(PracticeAnswerResult.serializer()) { mRequestId ->
                    buildJsonObject {
                        put("requestId", mRequestId)
                        put("action", "practice_answer")
                        put("sessionId", mSession.sessionId)
                        put("questionId", mQuestion.id)
                        mIndex?.let { put("index", it) }
                        mText?.let { put("text", it) }
                    }
                }
                if (mResult == null) {
                    mState.update { it.copy(isSubmitting = false, errorMessage = "提交失败") }
                    return@launch
                }
                mState.update {
                    it.copy(
                        isSubmitting = false,
                        lastResult = mResult,
                        score = mResult.score,
                        correctCount = mResult.correctCount,
                        answeredCount = mResult.answered,
                        questions = if (mResult.nextQuestion != null) it.questions + mResult.nextQuestion else it.questions
                    )
                }
            } catch (e: ModeRequestException) {
                mState.update { it.copy(isSubmitting = false) }
                mToast.emit(e.mError)
            } catch (e: Exception) {
                mState.update { it.copy(isSubmitting = false) }
                mToast.emit("网络异常，请重试")
            }
        }
    }

    /** 下一题：越过揭晓面板；最后一题则进入结算 */
    fun nextQuestion() {
        val mS = mState.value
        val mResult = mS.lastResult ?: return
        val mQuestion = mS.questions.getOrNull(mS.questionIndex) ?: return
        val mReview = mS.review + PracticeReviewItem(mQuestion, mResult.correct, mResult.points)
        val mNextIndex = mS.questionIndex + 1
        val mFinished = mResult.finished || mNextIndex >= mS.questions.size
        mState.update {
            it.copy(
                review = mReview,
                lastResult = null,
                questionIndex = if (mFinished) it.questionIndex else mNextIndex,
                stage = if (mFinished) PracticeStage.FINISHED else PracticeStage.PLAYING
            )
        }
    }

    fun backToSetup() = mState.update {
        it.copy(stage = PracticeStage.SETUP, session = null, lastResult = null, errorMessage = null)
    }

    private fun Set<String>.toggle(mValue: String) =
        if (contains(mValue)) minus(mValue) else plus(mValue)

    private fun Set<Int>.toggle(mValue: Int) =
        if (contains(mValue)) minus(mValue) else plus(mValue)
}
