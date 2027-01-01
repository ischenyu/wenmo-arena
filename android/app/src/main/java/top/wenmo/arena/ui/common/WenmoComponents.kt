package top.wenmo.arena.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.LocalDesignStyle
import top.wenmo.arena.ui.theme.LocalHapticEnabled
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.wenmo.arena.ui.theme.LocalReduceMotion
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.wenmo.arena.ui.theme.WenmoMotion
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WText as Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 页面骨架：按设计体系渲染 Miuix 大标题顶栏或 Material 3 顶栏 + 统一留白滚动内容 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WenmoPage(
    mTitle: String,
    mSubtitle: String = "",
    mOnBack: (() -> Unit)? = null,
    mScrollable: Boolean = true,
    mActions: @Composable RowScope.() -> Unit = {},
    mContent: @Composable ColumnScope.() -> Unit
) {
    val mIsMD3 = LocalDesignStyle.current == DesignStyle.MATERIAL_YOU
    // 根容器必须是不透明 surface：转场时新旧页面同时存在，透明底会让上一页内容从卡片间隙透出
    Column(
        Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
    ) {
        if (mIsMD3) {
            androidx.compose.material3.LargeTopAppBar(
                title = {
                    Column {
                        androidx.compose.material3.Text(text = mTitle)
                        if (mSubtitle.isNotEmpty()) {
                            androidx.compose.material3.Text(
                                text = mSubtitle,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (mOnBack != null) {
                        val mBack = hapticClick(WenmoHapticType.LIGHT, mOnBack)
                        androidx.compose.material3.IconButton(onClick = mBack) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                actions = mActions,
                colors = androidx.compose.material3.TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MiuixTheme.colorScheme.surface,
                    scrolledContainerColor = MiuixTheme.colorScheme.surface
                )
            )
        } else {
            top.yukonga.miuix.kmp.basic.TopAppBar(
                title = mTitle,
                largeTitle = mTitle,
                subtitle = mSubtitle,
                color = MiuixTheme.colorScheme.surface,
                navigationIcon = {
                    if (mOnBack != null) {
                        val mBack = hapticClick(WenmoHapticType.LIGHT, mOnBack)
                        top.yukonga.miuix.kmp.basic.IconButton(onClick = mBack, modifier = Modifier.padding(start = 4.dp)) {
                            top.yukonga.miuix.kmp.basic.Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                actions = mActions
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (mScrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = WenmoDimens.pageMargin.dp)
                .padding(top = WenmoDimens.xs.dp),
            verticalArrangement = Arrangement.spacedBy(WenmoDimens.sm.dp)
        ) {
            mContent()
            if (mScrollable) {
                // MIUI 毛玻璃悬浮底栏悬浮在内容之上，需要更大底部留白；MD3 底栏已由 Scaffold 预留高度
                Spacer(Modifier.height(if (mIsMD3) 32.dp else 112.dp))
            }
        }
    }
}

/** 顶部返回栏：标题 + 可选返回按钮（二级页面内嵌使用） */
@Composable
fun WenmoTopBar(mTitle: String, mOnBack: (() -> Unit)? = null) {
    val mWenmo = LocalWenmoColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.sm.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (mOnBack != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier
                    .size(WenmoDimens.minTouch.dp)
                    .clip(CircleShape)
                    .clickable { mOnBack() }
                    .padding(WenmoDimens.md.dp),
                tint = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(WenmoDimens.xs.dp))
        }
        Text(
            text = mTitle,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}

/** 设置分组卡片：圆角容器，内部承载行组件 */
@Composable
fun WenmoGroup(
    mModifier: Modifier = Modifier,
    mContent: @Composable ColumnScope.() -> Unit
) {
    WCard(
        modifier = mModifier.fillMaxWidth(),
        cornerRadius = if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) 24.dp else WenmoDimens.cardRadius.dp,
        insideMargin = PaddingValues(0.dp),
        colors = WCardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth(), content = mContent)
    }
}

/** 分组底部说明文字 */
@Composable
fun WenmoHint(mText: String, mModifier: Modifier = Modifier) {
    Text(
        text = mText,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = LocalWenmoColors.current.onSurfaceVariant,
        modifier = mModifier.padding(horizontal = 16.dp, vertical = 2.dp)
    )
}

/** 区块标题 */
@Composable
fun SectionHeader(mText: String, mModifier: Modifier = Modifier) {
    Text(
        text = mText,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = LocalWenmoColors.current.onSurfaceVariant,
        modifier = mModifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp)
    )
}

/** 彩色图标徽章：圆角方块 + 着色图标 */
@Composable
fun WenmoIconBadge(
    mIcon: ImageVector,
    mTint: Color,
    mModifier: Modifier = Modifier,
    mSize: Int = 36
) {
    Box(
        modifier = mModifier
            .size(mSize.dp)
            .background(mTint.copy(alpha = 0.16f), RoundedCornerShape((mSize * 0.30f).dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = mIcon,
            contentDescription = null,
            tint = mTint,
            modifier = Modifier.size((mSize * 0.56f).dp)
        )
    }
}

/** 跳转行：图标 + 标题/摘要 + 右侧数值/箭头 */
@Composable
fun WenmoArrowRow(
    mTitle: String,
    mSummary: String? = null,
    mIcon: ImageVector? = null,
    mTint: Color = MiuixTheme.colorScheme.primary,
    mTrailing: String? = null,
    mShowArrow: Boolean = true,
    mOnClick: (() -> Unit)? = null
) {
    val mWenmo = LocalWenmoColors.current
    WBasicComponent(
        title = mTitle,
        summary = mSummary,
        startAction = if (mIcon != null) {
            { WenmoIconBadge(mIcon, mTint, Modifier.padding(end = 12.dp)) }
        } else null,
        endActions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!mTrailing.isNullOrEmpty()) {
                    Text(
                        text = mTrailing,
                        fontSize = 14.sp,
                        color = mWenmo.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (mShowArrow) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = mWenmo.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = mOnClick
    )
}

/** 数据行：左侧图标 + 标签，右侧数值 */
@Composable
fun WenmoStatRow(
    mTitle: String,
    mValue: String,
    mIcon: ImageVector,
    mTint: Color
) {
    val mWenmo = LocalWenmoColors.current
    WBasicComponent(
        title = mTitle,
        startAction = { WenmoIconBadge(mIcon, mTint, Modifier.padding(end = 12.dp)) },
        endActions = {
            Text(
                text = mValue,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    )
}

/** 卡片内分割线 */
@Composable
fun WenmoDivider(mModifier: Modifier = Modifier) {
    Box(
        mModifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(0.5.dp)
            .background(LocalWenmoColors.current.divider)
    )
}

/** 筛选/选项 Chip：MIUI 胶囊 Chip / Material You FilterChip */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagChip(
    mText: String,
    mSelected: Boolean,
    mModifier: Modifier = Modifier,
    mEnabled: Boolean = true,
    mOnClick: () -> Unit = {}
) {
    val mWenmo = LocalWenmoColors.current
    val mReduce = LocalReduceMotion.current
    val mClick = hapticClick(WenmoHapticType.LIGHT, mOnClick)
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.FilterChip(
            selected = mSelected,
            onClick = mClick,
            enabled = mEnabled,
            label = {
                androidx.compose.material3.Text(text = mText, fontSize = 14.sp)
            },
            shape = CircleShape,
            modifier = mModifier
        )
        return
    }
    val mBg by animateColorAsState(
        targetValue = if (mSelected) MiuixTheme.colorScheme.primary else mWenmo.surfaceVariant,
        animationSpec = tween(if (mReduce) 0 else WenmoMotion.DURATION_FAST),
        label = "chipBg"
    )
    val mFg by animateColorAsState(
        targetValue = if (mSelected) MiuixTheme.colorScheme.onPrimary else mWenmo.onSurfaceVariant,
        animationSpec = tween(if (mReduce) 0 else WenmoMotion.DURATION_FAST),
        label = "chipFg"
    )
    Box(
        mModifier
            .clip(RoundedCornerShape(WenmoDimens.chipRadius.dp))
            .background(mBg)
            .clickable(enabled = mEnabled) { mClick() }
            .padding(horizontal = WenmoDimens.lg.dp, vertical = 9.dp)
    ) {
        Text(
            text = mText,
            fontSize = 14.sp,
            fontWeight = if (mSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = mFg
        )
    }
}

/** 统计块：数值 + 标签 */
@Composable
fun StatTile(mValue: String, mLabel: String, mModifier: Modifier = Modifier) {
    val mWenmo = LocalWenmoColors.current
    Column(
        mModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = mValue,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary
        )
        Text(
            text = mLabel,
            fontSize = 12.sp,
            color = mWenmo.onSurfaceVariant
        )
    }
}

/** 倒计时环：进度 0..1，剩 5 秒以内转警告色，进度带平滑动画 */
@Composable
fun CountdownRing(
    mProgress: Float,
    mSecondsLeft: Int,
    mModifier: Modifier = Modifier,
    mSize: Int = 64
) {
    val mWenmo = LocalWenmoColors.current
    val mReduce = LocalReduceMotion.current
    val mAnimProgress by animateFloatAsState(
        targetValue = mProgress.coerceIn(0f, 1f),
        animationSpec = if (mReduce) tween(0) else tween(400),
        label = "countdown"
    )
    val mColor by animateColorAsState(
        targetValue = if (mSecondsLeft <= 5) mWenmo.warning else MiuixTheme.colorScheme.primary,
        animationSpec = tween(if (mReduce) 0 else WenmoMotion.DURATION_MEDIUM),
        label = "countdownColor"
    )
    Canvas(modifier = mModifier.size(mSize.dp)) {
        val mStroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
        drawArc(
            color = mWenmo.surfaceVariant,
            startAngle = -90f, sweepAngle = 360f, useCenter = false,
            style = mStroke
        )
        drawArc(
            color = mColor,
            startAngle = -90f,
            sweepAngle = 360f * mAnimProgress,
            useCenter = false,
            style = mStroke
        )
    }
}

/** 答题选项状态 */
enum class OptionState { NORMAL, SELECTED, CORRECT, WRONG, DIMMED }

/** 答题选项卡：A/B/C/D 角标 + 正确/错误色反馈，颜色随状态过渡 */
@Composable
fun OptionItem(
    mIndex: Int,
    mText: String,
    mState: OptionState,
    mModifier: Modifier = Modifier,
    mEnabled: Boolean = true,
    mOnClick: () -> Unit = {}
) {
    val mWenmo = LocalWenmoColors.current
    val mReduce = LocalReduceMotion.current
    val mSpec = tween<Color>(if (mReduce) 0 else WenmoMotion.DURATION_FAST)
    val mCardBg = mWenmo.card
    val mBg by animateColorAsState(
        targetValue = when (mState) {
            OptionState.CORRECT -> mWenmo.success.copy(alpha = 0.12f)
            OptionState.WRONG -> mWenmo.danger.copy(alpha = 0.12f)
            OptionState.DIMMED -> mWenmo.surfaceVariant.copy(alpha = 0.5f)
            OptionState.SELECTED -> if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else mWenmo.card
            else -> mCardBg
        },
        animationSpec = mSpec, label = "optionBg"
    )
    val mBorderColor by animateColorAsState(
        targetValue = when (mState) {
            OptionState.SELECTED -> MiuixTheme.colorScheme.primary
            OptionState.CORRECT -> mWenmo.success
            OptionState.WRONG -> mWenmo.danger
            else -> mCardBg
        },
        animationSpec = mSpec, label = "optionBorder"
    )
    val mMarkColor by animateColorAsState(
        targetValue = when (mState) {
            OptionState.CORRECT -> mWenmo.success
            OptionState.WRONG -> mWenmo.danger
            OptionState.SELECTED -> MiuixTheme.colorScheme.primary
            else -> mWenmo.onSurfaceVariant
        },
        animationSpec = mSpec, label = "optionMark"
    )
    val mHasBorder = mState != OptionState.NORMAL && mState != OptionState.DIMMED
    val mShape = RoundedCornerShape(16.dp)
    val mLetter = ('A' + mIndex).toString()
    val mClick = hapticClick(WenmoHapticType.LIGHT, mOnClick)
    val mHapticView = androidx.compose.ui.platform.LocalView.current
    val mHapticEnabled = LocalHapticEnabled.current
    androidx.compose.runtime.LaunchedEffect(mState) {
        when (mState) {
            OptionState.CORRECT -> performViewHaptic(mHapticView, WenmoHapticType.SUCCESS, mHapticEnabled)
            OptionState.WRONG -> performViewHaptic(mHapticView, WenmoHapticType.ERROR, mHapticEnabled)
            else -> Unit
        }
    }
    Row(
        modifier = mModifier
            .fillMaxWidth()
            // 选项文本可能很长：只设最小高度，内容换行时卡片随文字增高，避免固定 48dp 时文字被裁切/压出卡片
            .heightIn(min = WenmoDimens.minTouch.dp)
            .clip(mShape)
            .background(mBg)
            .then(if (mHasBorder) Modifier.border(BorderStroke(2.dp, mBorderColor), mShape) else Modifier)
            .clickable(enabled = mEnabled) { mClick() }
            .padding(horizontal = WenmoDimens.lg.dp, vertical = WenmoDimens.md.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(28.dp)
                .background(mMarkColor.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text = mLetter, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = mMarkColor)
        }
        Spacer(Modifier.width(WenmoDimens.md.dp))
        Text(
            text = mText,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (mState == OptionState.CORRECT) {
            Spacer(Modifier.width(WenmoDimens.sm.dp))
            Icon(Icons.Filled.Check, contentDescription = "正确", tint = mWenmo.success, modifier = Modifier.size(20.dp))
        }
        if (mState == OptionState.WRONG) {
            Spacer(Modifier.width(WenmoDimens.sm.dp))
            Icon(Icons.Filled.Close, contentDescription = "错误", tint = mWenmo.danger, modifier = Modifier.size(20.dp))
        }
    }
}

/** 主按钮：MIUI Miuix Button / Material You Button，严格按体系二选一 */
@Composable
fun WenmoButton(
    mText: String,
    mOnClick: () -> Unit,
    mModifier: Modifier = Modifier,
    mEnabled: Boolean = true,
    mLoading: Boolean = false,
    mPrimary: Boolean = true
) {
    WButton(
        onClick = mOnClick,
        modifier = mModifier.heightIn(min = WenmoDimens.minTouch.dp),
        enabled = mEnabled && !mLoading,
        mPrimary = mPrimary
    ) {
        if (mLoading) {
            WCircularProgressIndicator(modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(WenmoDimens.sm.dp))
        }
        Text(text = mText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 空状态 */
@Composable
fun EmptyState(mText: String, mModifier: Modifier = Modifier) {
    val mWenmo = LocalWenmoColors.current
    Column(
        mModifier.fillMaxWidth().padding(WenmoDimens.xxxl.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        Icon(Icons.Filled.Inbox, contentDescription = null, tint = mWenmo.onSurfaceVariant, modifier = Modifier.size(56.dp))
        Text(text = mText, fontSize = 14.sp, color = mWenmo.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** 错误卡片 + 重试 */
@Composable
fun ErrorCard(mText: String, mOnRetry: (() -> Unit)? = null) {
    val mWenmo = LocalWenmoColors.current
    WCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) 24.dp else WenmoDimens.cardRadius.dp,
        colors = WCardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(WenmoDimens.lg.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
        ) {
            Text(text = mText, fontSize = 14.sp, color = mWenmo.danger, textAlign = TextAlign.Center)
            if (mOnRetry != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { mOnRetry() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(WenmoDimens.xs.dp))
                    Text(text = "重试", fontSize = 14.sp, color = MiuixTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** 页面级加载态 */
@Composable
fun LoadingBox(mText: String = "加载中…") {
    val mWenmo = LocalWenmoColors.current
    Column(
        Modifier.fillMaxWidth().padding(WenmoDimens.xxxl.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(WenmoDimens.md.dp)
    ) {
        WCircularProgressIndicator(modifier = Modifier.size(32.dp), color = MiuixTheme.colorScheme.primary)
        Text(text = mText, fontSize = 13.sp, color = mWenmo.onSurfaceVariant)
    }
}

/** 徽章 */
@Composable
fun WenmoBadge(mText: String, mColor: Color, mModifier: Modifier = Modifier) {
    Box(
        mModifier
            .background(mColor.copy(alpha = 0.15f), RoundedCornerShape(WenmoDimens.chipRadius.dp))
            .padding(horizontal = WenmoDimens.sm.dp, vertical = 3.dp)
    ) {
        Text(text = mText, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = mColor)
    }
}

/** 呼吸光晕：用于首页在线状态点 */
@Composable
fun BreathingDot(mColor: Color, mSize: Int = 8) {
    val mReduce = LocalReduceMotion.current
    val mTransition = rememberInfiniteTransition(label = "breath")
    val mAlpha by mTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathAlpha"
    )
    val mValue = if (mReduce) 1f else mAlpha
    Box(
        Modifier
            .size(mSize.dp)
            .background(mColor.copy(alpha = 0.25f * mValue), CircleShape)
            .padding(2.dp)
            .background(mColor.copy(alpha = mValue), CircleShape)
    )
}
