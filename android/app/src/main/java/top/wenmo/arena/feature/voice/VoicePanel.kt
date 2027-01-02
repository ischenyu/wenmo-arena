package top.wenmo.arena.feature.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.network.PlayerInRoom
import top.wenmo.arena.network.voice.VOICE_MODE_RELAY
import top.wenmo.arena.network.voice.VOICE_MODE_P2P
import top.wenmo.arena.network.voice.VoiceState
import top.wenmo.arena.ui.common.PlayerAvatar
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WTextButton
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WCardDefaults as CardDefaults
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WText as Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 房间语音面板：开启/关闭、静音、P2P 直连状态、切换中转/重试 P2P、成员说话音量指示。
 * 默认 WebRTC P2P 直连，失败或超时自动降级服务端 WebSocket PCM 中转（与 Web 端互通）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoicePanel(
    mState: VoiceState,
    mMyUserId: Int,
    mPlayers: List<PlayerInRoom>,
    mOnStart: () -> Unit,
    mOnToggleMute: () -> Unit,
    mOnLeave: () -> Unit,
    mOnSwitchRelay: () -> Unit = {},
    mOnSwitchP2P: () -> Unit = {}
) {
    val mWenmo = LocalWenmoColors.current
    val mOthers = mState.participants.filter { it.userId.toInt() != mMyUserId }
    val mConnectedCount = mOthers.count { mState.peerStatuses[it.userId] == "connected" }
    val mModeLabel = when {
        mState.mode == VOICE_MODE_RELAY -> "服务器中转"
        mOthers.isEmpty() -> "P2P 直连 · 等待伙伴"
        mConnectedCount == mOthers.size -> "P2P 直连 $mConnectedCount/${mOthers.size}"
        else -> "正在建立 P2P $mConnectedCount/${mOthers.size}"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = WenmoDimens.cardRadius.dp,
        insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.16f))
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = if (mState.enabled && mState.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = "语音",
                        tint = if (mState.enabled) MiuixTheme.colorScheme.primary else mWenmo.onSurfaceVariant,
                        modifier = Modifier.height(18.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "语音聊天",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            !mState.enabled -> "优先 P2P 直连 · 失败自动中转"
                            mState.listenOnly -> "只听模式 · $mModeLabel"
                            mState.muted -> "已静音 · $mModeLabel"
                            else -> "已开启 · $mModeLabel"
                        },
                        fontSize = 11.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                }
                if (mState.enabled) {
                    when {
                        mState.listenOnly -> WenmoBadge(mText = "只听", mColor = mWenmo.warning)
                        mState.mode == VOICE_MODE_RELAY -> WenmoBadge(mText = "中转", mColor = mWenmo.success)
                        else -> WenmoBadge(mText = "P2P", mColor = mWenmo.info)
                    }
                }
            }

            if (!mState.enabled) {
                Text(
                    text = mState.notice ?: "没有麦克风也可以加入，只听其他玩家说话。",
                    fontSize = 12.sp,
                    color = mWenmo.onSurfaceVariant
                )
                WenmoButton(
                    mText = if (mState.connecting) "正在开启…" else "开启语音",
                    mOnClick = mOnStart,
                    mEnabled = !mState.connecting,
                    mModifier = Modifier.fillMaxWidth()
                )
            } else {
                val mRemoteIds = mState.participants.map { it.userId.toInt() }.filter { it != mMyUserId }.toSet()
                if (mRemoteIds.isEmpty()) {
                    Text(
                        text = "等待其他玩家开启语音…",
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        mState.participants.forEach { mPart ->
                            val mIsSelf = mPart.userId.toInt() == mMyUserId
                            val mLevel = if (mIsSelf) mState.micLevel else (mState.levels[mPart.userId] ?: 0f)
                            val mSpeaking = mLevel > 0.08f && !(mIsSelf && mState.muted)
                            val mPlayer = mPlayers.firstOrNull { it.userId == mPart.userId.toInt() }
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (mSpeaking) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PlayerAvatar(
                                    mUserId = mPart.userId.toInt(),
                                    mNickname = mPart.nickname,
                                    mAvatar = mPlayer?.avatar,
                                    mSize = 36.dp,
                                    mRing = false,
                                    mSpeaking = mSpeaking,
                                    mMuted = mIsSelf && mState.muted
                                )
                                Text(
                                    text = if (mIsSelf) "${mPart.nickname}（我）" else mPart.nickname,
                                    fontSize = 10.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                LevelBars(mLevel = mLevel, mActive = mSpeaking)
                            }
                        }
                    }
                }
                mState.fallbackNotice?.let {
                    Text(text = it, fontSize = 11.sp, color = mWenmo.warning)
                }
                mState.notice?.takeIf { it != mState.fallbackNotice }?.let {
                    Text(text = it, fontSize = 11.sp, color = mWenmo.warning)
                }
                mState.error?.let {
                    Text(text = it, fontSize = 11.sp, color = mWenmo.danger)
                }
                if (mState.micAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "连接方式：$mModeLabel",
                            fontSize = 11.sp,
                            color = mWenmo.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        WTextButton(
                            text = if (mState.mode == VOICE_MODE_RELAY) "重试 P2P" else "切到中转",
                            onClick = if (mState.mode == VOICE_MODE_RELAY) mOnSwitchP2P else mOnSwitchRelay
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VoiceAction(
                        mText = if (mState.listenOnly) "只听模式" else if (mState.muted) "取消静音" else "静音",
                        mEnabled = !mState.listenOnly,
                        mPrimary = mState.muted && !mState.listenOnly,
                        mOnClick = mOnToggleMute,
                        mModifier = Modifier.weight(1f)
                    )
                    VoiceAction(
                        mText = "关闭语音",
                        mEnabled = true,
                        mDanger = true,
                        mOnClick = mOnLeave,
                        mModifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** 三根跳动音量条 */
@Composable
private fun LevelBars(mLevel: Float, mActive: Boolean) {
    val mColor = if (mActive) MiuixTheme.colorScheme.primary else LocalWenmoColors.current.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(12.dp)
    ) {
        listOf(0.55f, 0.95f, 0.72f).forEachIndexed { mIdx, mFactor ->
            val mHeight = (3f + 9f * (mLevel * mFactor).coerceIn(0f, 1f)).dp
            Box(
                Modifier
                    .width(3.dp)
                    .height(mHeight)
                    .background(mColor.copy(alpha = if (mLevel > 0.02f) 0.9f else 0.35f), RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
private fun VoiceAction(
    mText: String,
    mEnabled: Boolean,
    mOnClick: () -> Unit,
    mModifier: Modifier = Modifier,
    mPrimary: Boolean = false,
    mDanger: Boolean = false
) {
    val mWenmo = LocalWenmoColors.current
    val mBg = when {
        !mEnabled -> mWenmo.surfaceVariant.copy(alpha = 0.5f)
        mPrimary -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val mFg = when {
        !mEnabled -> mWenmo.onSurfaceVariant
        mPrimary -> MiuixTheme.colorScheme.onPrimary
        mDanger -> mWenmo.danger
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = mModifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(mBg)
            .clickable(enabled = mEnabled) { mOnClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = mText, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = mFg)
    }
}
