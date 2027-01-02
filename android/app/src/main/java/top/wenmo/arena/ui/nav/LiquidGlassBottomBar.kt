package top.wenmo.arena.ui.nav

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import top.wenmo.arena.ui.common.WIcon
import top.wenmo.arena.ui.common.WText
import top.wenmo.arena.ui.common.WenmoHapticType
import top.wenmo.arena.ui.common.hapticClick
import top.wenmo.arena.ui.theme.LocalReduceMotion
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 液态玻璃悬浮底栏（仅 MIUI 风格使用）：
 * 基于 Kyant0 Backdrop 的 AGSL 着色器，把底栏后方的页面内容真实折射进胶囊，
 * 叠加背景模糊、边缘高光与阴影；选中项为带色散折射的滑动液态胶囊。
 * 需要 Android 13+（API 33）的 RuntimeShader；更低版本由调用方回退到 [GlassBottomBar]。
 */
@Composable
fun LiquidGlassBottomBar(
    mBackdrop: Backdrop,
    mSelectedIndex: Int,
    mOnSelect: (Int) -> Unit,
    mItems: List<GlassNavItem> = wenmoNavItems
) {
    val mWenmo = LocalWenmoColors.current
    val mPrimary = MiuixTheme.colorScheme.primary
    val mUnselected = mWenmo.onSurfaceVariant
    val mReduce = LocalReduceMotion.current
    val mContainerColor = if (mWenmo.isDark) {
        Color(0xFF121212).copy(alpha = 0.38f)
    } else {
        Color(0xFFFAFAFA).copy(alpha = 0.42f)
    }
    val mBarShape = RoundedCornerShape(32.dp)
    val mPillShape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .drawBackdrop(
                    backdrop = mBackdrop,
                    shape = { mBarShape },
                    effects = {
                        vibrancy()
                        if (!mReduce) {
                            blur(10.dp.toPx())
                            lens(22.dp.toPx(), 22.dp.toPx())
                        }
                    },
                    highlight = { Highlight.Default.copy(alpha = if (mWenmo.isDark) 0.45f else 0.85f) },
                    shadow = { Shadow(radius = 18.dp, alpha = 0.55f) },
                    onDrawSurface = { drawRect(mContainerColor) }
                )
        ) {
            val mTabWidth = (maxWidth - 8.dp) / mItems.size
            val mIndicatorOffset by animateDpAsState(
                targetValue = mTabWidth * mSelectedIndex,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
                label = "liquidTabOffset"
            )
            // 选中项液态胶囊：随选中切换滑动，带色散折射与高光
            Box(
                Modifier
                    .padding(4.dp)
                    .offset(x = mIndicatorOffset)
                    .width(mTabWidth)
                    .fillMaxHeight()
                    .drawBackdrop(
                        backdrop = mBackdrop,
                        shape = { mPillShape },
                        effects = {
                            if (!mReduce) {
                                lens(10.dp.toPx(), 14.dp.toPx(), chromaticAberration = true)
                            }
                        },
                        highlight = { Highlight.Default.copy(alpha = if (mWenmo.isDark) 0.40f else 0.75f) },
                        shadow = { null },
                        onDrawSurface = {
                            drawRect(mPrimary.copy(alpha = if (mWenmo.isDark) 0.26f else 0.16f))
                        }
                    )
            )
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                mItems.forEachIndexed { mIndex, mItem ->
                    val mSelected = mIndex == mSelectedIndex
                    val mClick = hapticClick(WenmoHapticType.LIGHT) { mOnSelect(mIndex) }
                    val mIconScale by animateFloatAsState(
                        targetValue = if (mSelected) 1.08f else 1f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 480f),
                        label = "liquidTabIconScale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { mClick() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        WIcon(
                            imageVector = mItem.icon,
                            contentDescription = mItem.label,
                            tint = if (mSelected) mPrimary else mUnselected,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = mIconScale
                                    scaleY = mIconScale
                                }
                        )
                        Spacer(Modifier.height(2.dp))
                        WText(
                            text = mItem.label,
                            fontSize = 11.sp,
                            fontWeight = if (mSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (mSelected) mPrimary else mUnselected
                        )
                    }
                }
            }
        }
    }
}
