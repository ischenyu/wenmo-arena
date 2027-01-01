package top.wenmo.arena.feature.face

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
import top.wenmo.arena.network.FaceReveal
import top.wenmo.arena.network.FaceState
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.network.ModeChannel.ModeRequestException
import top.wenmo.arena.network.WsClient
import top.wenmo.arena.network.dto.SubjectDto

/** 面对面阶段 */
enum class FaceStage { SETUP, LOADING, PLAYING, FINISHED }

/** 面对面状态 */
data class FaceUiState(
    val stage: FaceStage = FaceStage.SETUP,
    // 配置
    val isOnline: Boolean = false,
    val opponentNickname: String = "玩家二",
    val opponentUsername: String = "",
    val opponentPassword: String = "",
    val subjects: List<SubjectDto> = emptyList(),
    val subject: String = "chinese",
    val levels: List<Pair<Int, String>> = emptyList(),
    val maxLevel: Int = 0,
    val qtypes: List<String> = emptyList(),
    val selectedQtypes: Set<String> = emptySet(),
    val difficulty: Set<Int> = emptySet(),
    val rounds: Int = 6,
    val mode: String = MODE_STANDARD,
    val durationMinutes: Int = 5,
    // 对局
    val face: FaceState? = null,
    val reveal: FaceReveal? = null,
    val activeSide: String = "host",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

/** 面对面 PK ViewModel：face_start_local/online → face_answer 轮换作答 */
class FaceViewModel(
    private val mApi: top.wenmo.arena.network.WenmoApi = ServiceLocator.api,
    private val mWs: WsClient = ServiceLocator.wsClient,
    private val mMode: top.wenmo.arena.network.ModeChannel = ServiceLocator.modeChannel
) : ViewModel() {

    private val mState = MutableStateFlow(FaceUiState())
    val state: StateFlow<FaceUiState> = mState.asStateFlow()

    private val mToast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast: SharedFlow<String> = mToast.asSharedFlow()

    init {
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
                val mQTypes = mApi.getQuestionTypes(mState.value.subject).items
                mState.update { it.copy(qtypes = mQTypes) }
            } catch (e: Exception) {
                mToast.emit("配置加载失败：${e.message}")
            }
        }
        mWs.connect(ServiceLocator.appScope)
    }

    fun setIsOnline(mOnline: Boolean) = mState.update { it.copy(isOnline = mOnline) }
    fun setOpponentNickname(mName: String) = mState.update { it.copy(opponentNickname = mName) }
    fun setOpponentUsername(mName: String) = mState.update { it.copy(opponentUsername = mName) }
    fun setOpponentPassword(mPass: String) = mState.update { it.copy(opponentPassword = mPass) }
    fun setMaxLevel(mLevel: Int) = mState.update { it.copy(maxLevel = mLevel) }
    fun setRounds(mRounds: Int) = mState.update { it.copy(rounds = mRounds) }
    fun setMode(mMode: String) = mState.update { it.copy(mode = mMode) }
    fun setDurationMinutes(mMinutes: Int) = mState.update { it.copy(durationMinutes = mMinutes) }

    fun selectSubject(mCode: String) {
        mState.update { it.copy(subject = mCode, selectedQtypes = emptySet()) }
        viewModelScope.launch {
            val mSubject = mState.value.subjects.firstOrNull { it.code == mCode }
            mState.update {
                it.copy(
                    levels = mSubject?.levels?.mapNotNull { l -> l.rank?.let { r -> r to (l.name ?: "L$r") } } ?: emptyList(),
                    maxLevel = 0
                )
            }
            try {
                mState.update { it.copy(qtypes = mApi.getQuestionTypes(mCode).items) }
            } catch (_: Exception) {
            }
        }
    }

    fun toggleQType(mType: String) = mState.update {
        it.copy(selectedQtypes = it.selectedQtypes.toggle(mType))
    }

    fun toggleDifficulty(mLevel: Int) = mState.update {
        it.copy(difficulty = it.difficulty.toggle(mLevel))
    }

    /** 切换答题方 */
    fun setActiveSide(mSide: String) = mState.update {
        it.copy(activeSide = mSide, reveal = null)
    }

    /** 开局 */
    fun startMatch() {
        val mS = mState.value
        if (mS.isOnline && (mS.opponentUsername.isBlank() || mS.opponentPassword.isBlank())) {
            mToast.tryEmit("请输入对方账号与密码")
            return
        }
        mState.update { it.copy(stage = FaceStage.LOADING, errorMessage = null) }
        viewModelScope.launch {
            try {
                val mFace = mMode.callDecoded(FaceState.serializer()) { mRequestId ->
                    buildJsonObject {
                        put("requestId", mRequestId)
                        put("action", if (mS.isOnline) "face_start_online" else "face_start_local")
                        if (mS.isOnline) {
                            put("opponentUsername", mS.opponentUsername)
                            put("opponentPassword", mS.opponentPassword)
                        } else {
                            put("opponentNickname", mS.opponentNickname.ifBlank { "玩家二" })
                        }
                        put("rounds", mS.rounds)
                        put("subject", mS.subject)
                        if (mS.maxLevel > 0) put("maxLevel", mS.maxLevel)
                        putJsonArray("qtypes") { mS.selectedQtypes.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        putJsonArray("difficulty") { mS.difficulty.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        put("mode", mS.mode)
                        if (mS.mode == MODE_EXTREME) put("durationMinutes", mS.durationMinutes)
                    }
                }
                if (mFace == null) {
                    mState.update { it.copy(stage = FaceStage.SETUP, errorMessage = "开局失败") }
                    return@launch
                }
                mState.update {
                    it.copy(stage = FaceStage.PLAYING, face = mFace, reveal = null, activeSide = "host")
                }
            } catch (e: ModeRequestException) {
                mState.update { it.copy(stage = FaceStage.SETUP, errorMessage = e.mError) }
            } catch (e: Exception) {
                mState.update { it.copy(stage = FaceStage.SETUP, errorMessage = "连接失败，请稍后重试") }
            }
        }
    }

    /** 提交 activeSide 侧答案 */
    fun submitAnswer(mIndex: Int?, mText: String?) {
        val mS = mState.value
        val mFace = mS.face ?: return
        val mSide = mS.activeSide
        val mQuestion = if (mSide == "guest") mFace.guest?.question else mFace.host?.question
        if (mQuestion == null || mS.isSubmitting) return
        mState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                val mUpdated = mMode.callDecoded(FaceState.serializer()) { mRequestId ->
                    buildJsonObject {
                        put("requestId", mRequestId)
                        put("action", "face_answer")
                        put("matchId", mFace.matchId)
                        if (mSide == "guest") mFace.guestToken?.let { put("guestToken", it) }
                        put("questionId", mQuestion.id)
                        mIndex?.let { put("index", it) }
                        mText?.let { put("text", it) }
                    }
                }
                if (mUpdated == null) {
                    mState.update { it.copy(isSubmitting = false) }
                    return@launch
                }
                mState.update {
                    it.copy(
                        isSubmitting = false,
                        face = mUpdated,
                        reveal = mUpdated.reveal,
                        // 对方未答完则自动切到另一方
                        activeSide = if (mUpdated.status != "finished") mSide.otherSide() else mSide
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

    fun backToSetup() = mState.update {
        it.copy(stage = FaceStage.SETUP, face = null, reveal = null, errorMessage = null)
    }

    private fun String.otherSide() = if (this == "host") "guest" else "host"

    private fun Set<String>.toggle(mValue: String) =
        if (contains(mValue)) minus(mValue) else plus(mValue)

    private fun Set<Int>.toggle(mValue: Int) =
        if (contains(mValue)) minus(mValue) else plus(mValue)
}
