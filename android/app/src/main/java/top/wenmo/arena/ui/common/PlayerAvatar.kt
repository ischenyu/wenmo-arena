package top.wenmo.arena.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import top.wenmo.arena.ui.common.WText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.ui.theme.hslColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 仅允许加载本服务上传目录下的头像/背景，避免历史外链或恶意 URL */
fun avatarUrl(mAvatar: String?): String? {
    val mPath = mAvatar?.trim().orEmpty()
    if (!mPath.startsWith("/uploads/avatars/")) return null
    return BuildConfig.API_BASE_URL.trimEnd('/') + mPath
}

fun backgroundUrl(mBackground: String?): String? {
    val mPath = mBackground?.trim().orEmpty()
    if (!mPath.startsWith("/uploads/backgrounds/")) return null
    return BuildConfig.API_BASE_URL.trimEnd('/') + mPath
}

/**
 * 统一玩家头像：有上传头像时用 Coil 加载图片，否则用「昵称首字 + 按 userId 推导的色相」占位。
 * 支持在线点、说话光环、静音角标，供排行榜、房间、聊天、资料页共用。
 */
@Composable
fun PlayerAvatar(
    mUserId: Int,
    mNickname: String?,
    mAvatar: String?,
    mModifier: Modifier = Modifier,
    mSize: Dp = 44.dp,
    mRing: Boolean = true,
    mOnline: Boolean? = null,
    mSpeaking: Boolean = false,
    mMuted: Boolean = false
) {
    val mContext = LocalContext.current
    val mHue = remember(mUserId) { ((mUserId * 47 + 168) % 360).toFloat() }
    val mFallback = hslColor(mHue, 0.42f, 0.46f)
    val mInitial = (mNickname?.trim().orEmpty().ifBlank { "客" }).take(1)
    val mUrl = avatarUrl(mAvatar)

    Box(
        modifier = mModifier.size(mSize),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(mFallback.copy(alpha = 0.24f))
                .then(
                    if (mSpeaking) {
                        Modifier.border(2.5.dp, MiuixTheme.colorScheme.primary, CircleShape)
                    } else if (mRing) {
                        Modifier.border(1.5.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = mInitial,
                color = mFallback,
                fontSize = (mSize.value * 0.40f).coerceAtLeast(11f).sp,
                fontWeight = FontWeight.Bold
            )
            if (mUrl != null) {
                val mRequest = remember(mUrl, mContext) {
                    ImageRequest.Builder(mContext)
                        .data(mUrl)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = mRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                )
            }
        }
        if (mOnline != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((mSize.value * 0.24f).coerceIn(8f, 14f).dp)
                    .background(
                        if (mOnline) Color(0xFF34C759) else Color(0xFF8E8E93),
                        CircleShape
                    )
                    .border(1.5.dp, MiuixTheme.colorScheme.surface, CircleShape)
            )
        }
        if (mMuted) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(Color(0xCC1C1C1E), CircleShape)
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                Text(text = "静", color = Color.White, fontSize = 8.sp)
            }
        }
    }
}
