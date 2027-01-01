package top.wenmo.arena.ui.nav

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底部导航项数据 */
data class GlassNavItem(val label: String, val icon: ImageVector)

/** 默认五个底部 Tab（与 [Routes] 顺序一致） */
val wenmoNavItems: List<GlassNavItem> = listOf(
    GlassNavItem("首页", Icons.Filled.Home),
    GlassNavItem("题库", Icons.AutoMirrored.Filled.List),
    GlassNavItem("练习", Icons.Filled.Quiz),
    GlassNavItem("排行", Icons.Filled.EmojiEvents),
    GlassNavItem("我的", Icons.Filled.Person)
)

/**
 * 毛玻璃悬浮底栏：
 * 半透明胶囊悬浮在内容之上（页面底部留白让内容从玻璃下透出），
 * 自带垂直高光渐变、磨砂色晕、外阴影与细描边，选中项有弹性缩放与主色胶囊底。
 */
@Composable
fun GlassBottomBar(
    mSelectedIndex: Int,
    mOnSelect: (Int) -> Unit,
    mModifier: Modifier = Modifier,
    mItems: List<GlassNavItem> = wenmoNavItems
) {
    val mHapticView = androidx.compose.ui.platform.LocalView.current
    val mHapticOn = top.wenmo.arena.ui.theme.LocalHapticEnabled.current

    val mWenmo = LocalWenmoColors.current
    val mIsDark = mWenmo.isDark
    val mPrimary = MiuixTheme.colorScheme.primary
    val mShape = RoundedCornerShape(32.dp)
    val mGlassBase = (if (mIsDark) Color(0xFF15161C) else Color.White).copy(alpha = if (mIsDark) 0.74f else 0.72f)

    Box(
        mModifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = 22.dp,
                    shape = mShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = if (mIsDark) 0.40f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (mIsDark) 0.45f else 0.22f)
                )
                .clip(mShape)
                .background(mGlassBase)
        ) {
            // 玻璃层：顶部高光 + 底部压暗，模拟磨砂玻璃的漫反射
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (mIsDark) 0.14f else 0.55f),
                            0.45f to Color.White.copy(alpha = if (mIsDark) 0.04f else 0.12f),
                            1f to Color.Black.copy(alpha = if (mIsDark) 0.16f else 0.04f)
                        )
                    )
            )
            // 磨砂色晕：主色与信息色经模糊后在玻璃里散开（Android 12+ 为真实模糊）
            Box(
                Modifier
                    .size(120.dp)
                    .offset(x = (-24).dp, y = 10.dp)
                    .blur(30.dp)
                    .background(mPrimary.copy(alpha = if (mIsDark) 0.30f else 0.22f), CircleShape)
            )
            Box(
                Modifier
                    .size(96.dp)
                    .offset(x = 250.dp, y = 28.dp)
                    .blur(28.dp)
                    .background(mWenmo.info.copy(alpha = if (mIsDark) 0.24f else 0.16f), CircleShape)
            )
            // 玻璃边缘描边：上亮下暗
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (mIsDark) 0.26f else 0.90f),
                                Color.White.copy(alpha = if (mIsDark) 0.06f else 0.35f)
                            )
                        ),
                        shape = mShape
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                mItems.forEachIndexed { mIndex, mItem ->
                    GlassNavItemView(
                        mItem = mItem,
                        mSelected = mIndex == mSelectedIndex,
                        mPrimary = mPrimary,
                        mIsDark = mIsDark,
                        mOnClick = {
                            top.wenmo.arena.ui.common.performViewHaptic(
                                mHapticView, top.wenmo.arena.ui.common.WenmoHapticType.LIGHT, mHapticOn
                            )
                            mOnSelect(mIndex)
                        },
                        mModifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassNavItemView(
    mItem: GlassNavItem,
    mSelected: Boolean,
    mPrimary: Color,
    mIsDark: Boolean,
    mOnClick: () -> Unit,
    mModifier: Modifier = Modifier
) {
    val mInteraction = remember { MutableInteractionSource() }
    val mPressed by mInteraction.collectIsPressedAsState()
    val mIconScale by animateFloatAsState(
        targetValue = when {
            mPressed -> 0.86f
            mSelected -> 1.08f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "navIconScale"
    )
    val mTint by animateColorAsState(
        targetValue = if (mSelected) mPrimary else LocalWenmoColors.current.onSurfaceVariant,
        label = "navTint"
    )
    val mPill by animateColorAsState(
        targetValue = if (mSelected) mPrimary.copy(alpha = if (mIsDark) 0.20f else 0.14f) else Color.Transparent,
        label = "navPill"
    )
    val mLabelWeight = if (mSelected) FontWeight.SemiBold else FontWeight.Normal

    Column(
        modifier = mModifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = mInteraction,
                indication = null,
                role = Role.Tab,
                onClick = mOnClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 30.dp)
                .background(mPill, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = mItem.icon,
                contentDescription = mItem.label,
                tint = mTint,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = mIconScale
                        scaleY = mIconScale
                    }
            )
        }
        Text(
            text = mItem.label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = mLabelWeight,
            color = mTint,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
