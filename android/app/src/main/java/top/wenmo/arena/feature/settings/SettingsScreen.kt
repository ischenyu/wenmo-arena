package top.wenmo.arena.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.notify.RoomNotifier
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoIconBadge
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.theme.BackAnimStyle
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.ThemeMode
import top.wenmo.arena.ui.theme.ThemePalette
import top.wenmo.arena.ui.theme.UiSettings
import top.wenmo.arena.ui.theme.hslColor
import top.wenmo.arena.ui.theme.previewColor
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WSlider as Slider
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextButton as TextButton
import top.wenmo.arena.ui.common.WOverlayBottomSheet as OverlayBottomSheet
import top.wenmo.arena.ui.common.WOverlayDialog as OverlayDialog
import top.wenmo.arena.ui.common.WArrowPreference as ArrowPreference
import top.wenmo.arena.ui.common.WRadioButtonPreference as RadioButtonPreference
import top.wenmo.arena.ui.common.WSwitchPreference as SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 设置页：主题色、深色模式、导航样式与动效偏好 */
@Composable
fun SettingsScreen(
    mNavController: NavController,
    mViewModel: SettingsViewModel = viewModel { SettingsViewModel() }
) {
    val mSettings by mViewModel.settings.collectAsStateWithLifecycle()
    val mWenmo = LocalWenmoColors.current
    val mContext = LocalContext.current
    val mNotifyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { mGranted ->
        if (!mGranted) Toast.makeText(mContext, "未授予通知权限，系统通知不会显示", Toast.LENGTH_SHORT).show()
    }
    var mShowDesignStyle by remember { mutableStateOf(false) }
    var mShowThemeMode by remember { mutableStateOf(false) }
    var mShowPalette by remember { mutableStateOf(false) }
    var mShowBackAnim by remember { mutableStateOf(false) }

    WenmoPage(
        mTitle = "设置",
        mSubtitle = "界面与动效",
        mOnBack = { mNavController.popBackStack() }
    ) {
        ThemePreviewCard(mSettings)
        WenmoHint("以下设置实时生效，并自动保存到本机")

        SectionHeader("设计体系")
        WenmoGroup {
            ArrowPreference(
                title = "界面风格",
                summary = mSettings.designStyle.summary,
                startAction = { RowBadge(Icons.Filled.Smartphone, MiuixTheme.colorScheme.primary) },
                endActions = { TrailingText(mSettings.designStyle.label) },
                onClick = { mShowDesignStyle = true }
            )
            if (mSettings.designStyle == DesignStyle.MATERIAL_YOU) {
                SwitchPreference(
                    title = "Material You 动态取色",
                    summary = "跟随系统壁纸生成配色（Android 12+），关闭则使用自选主题色",
                    startAction = { RowBadge(Icons.Filled.ColorLens, mWenmo.info) },
                    checked = mSettings.isDynamicColor,
                    onCheckedChange = { mViewModel.setDynamicColor(it) }
                )
            }
        }
        WenmoHint("不同风格使用各自成套组件：MIUI 仅用 Miuix，Material You 仅用 Material 3，互不混用")

        SectionHeader("主题")
        WenmoGroup {
            ArrowPreference(
                title = "显示模式",
                summary = "选择浅色、深色或跟随系统",
                startAction = { RowBadge(Icons.Filled.DarkMode, MiuixTheme.colorScheme.primary) },
                endActions = { TrailingText(mSettings.themeMode.label) },
                onClick = { mShowThemeMode = true }
            )
            ArrowPreference(
                title = "主题色",
                summary = "薄荷绿、晴空蓝或自定义色相",
                startAction = { RowBadge(Icons.Filled.Palette, mWenmo.gold) },
                endActions = { TrailingText(mSettings.palette.label) },
                onClick = { mShowPalette = true }
            )
            SwitchPreference(
                title = "纯黑夜间",
                summary = "深色模式下使用纯黑背景，更省电",
                startAction = { RowBadge(Icons.Filled.ColorLens, mWenmo.info) },
                checked = mSettings.isAmoledDark,
                onCheckedChange = { mViewModel.setAmoledDark(it) }
            )
        }

        SectionHeader("导航")
        WenmoGroup {
            SwitchPreference(
                title = "液态玻璃悬浮底栏",
                summary = "AGSL 真实折射 + 色散高光 + 背景模糊（Android 13+），旧系统回退毛玻璃；Material You 固定使用 MD3 导航栏",
                startAction = { RowBadge(Icons.Filled.Navigation, mWenmo.success) },
                checked = mSettings.isFloatingNav,
                onCheckedChange = { mViewModel.setFloatingNav(it) }
            )
        }

        SectionHeader("通知")
        WenmoGroup {
            SwitchPreference(
                title = "系统通知",
                summary = "应用在后台时提醒对局开始、新题目、结算与房间消息",
                startAction = { RowBadge(Icons.Filled.Notifications, mWenmo.warning) },
                checked = mSettings.isSystemNotify,
                onCheckedChange = { mChecked ->
                    mViewModel.setSystemNotify(mChecked)
                    if (!mChecked) {
                        RoomNotifier.clear()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(mContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        mNotifyPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }

        SectionHeader("动效")
        WenmoGroup {
            ArrowPreference(
                title = "返回动画",
                summary = mSettings.backAnimStyle.summary,
                startAction = { RowBadge(Icons.Filled.MotionPhotosOn, mWenmo.danger) },
                endActions = { TrailingText(mSettings.backAnimStyle.label) },
                onClick = { mShowBackAnim = true }
            )
            SwitchPreference(
                title = "减弱动效",
                summary = "关闭转场、呼吸光等装饰动画",
                startAction = { RowBadge(Icons.Filled.Smartphone, mWenmo.info) },
                checked = mSettings.isReduceMotion,
                onCheckedChange = { mViewModel.setReduceMotion(it) }
            )
            SwitchPreference(
                title = "振动反馈",
                summary = "点击按钮、切换开关、选项作答与答题对错时提供触感振动",
                startAction = { RowBadge(Icons.Filled.MotionPhotosOn, mWenmo.success) },
                checked = mSettings.isHapticFeedback,
                onCheckedChange = { mViewModel.setHapticFeedback(it) }
            )
        }

        SectionHeader("隐私与反馈")
        WenmoGroup {
            SwitchPreference(
                title = "错误日志上报",
                summary = "崩溃时上传设备型号、系统版本与错误堆栈，用于定位和修复问题；默认开启，可随时关闭",
                startAction = { RowBadge(Icons.Filled.BugReport, mWenmo.warning) },
                checked = mSettings.isErrorReport,
                onCheckedChange = { mViewModel.setErrorReport(it) }
            )
        }
        WenmoHint("仅上报错误堆栈与设备环境信息，不包含聊天内容、账号密码或支付信息")

        SectionHeader("关于")
        WenmoGroup {
            ArrowPreference(
                title = "关于与检查更新",
                summary = "版本 ${BuildConfig.VERSION_NAME} · GitHub / 国内代理下载更新",
                startAction = { RowBadge(Icons.Filled.Info, mWenmo.onSurfaceVariant) },
                endActions = { TrailingText("v${BuildConfig.VERSION_NAME}") },
                onClick = { mNavController.navigate(Routes.ABOUT) }
            )
            ArrowPreference(
                title = "服务地址",
                summary = BuildConfig.API_BASE_URL,
                startAction = { RowBadge(Icons.Filled.Link, mWenmo.onSurfaceVariant) }
            )
            ArrowPreference(
                title = "恢复默认外观",
                summary = "重置主题色、导航与动效设置",
                startAction = { RowBadge(Icons.Filled.Restore, mWenmo.warning) },
                onClick = { mViewModel.reset() }
            )
        }
        WenmoHint("语文大比拼 · ${mSettings.designStyle.label} · ${mSettings.palette.label}")
    }

    OverlayDialog(
        show = mShowDesignStyle,
        title = "界面风格",
        summary = "整套组件严格切换为对应设计体系，切换即时生效",
        onDismissRequest = { mShowDesignStyle = false },
        content = {
            Column {
                DesignStyle.entries.forEach { mStyle ->
                    RadioButtonPreference(
                        title = mStyle.label,
                        summary = mStyle.summary,
                        selected = mSettings.designStyle == mStyle,
                        onClick = {
                            mViewModel.setDesignStyle(mStyle)
                            mShowDesignStyle = false
                        }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(text = "取消", onClick = { mShowDesignStyle = false })
                }
            }
        }
    )

    OverlayDialog(
        show = mShowThemeMode,
        title = "显示模式",
        summary = "主题按系统或手动指定深浅色",
        onDismissRequest = { mShowThemeMode = false },
        content = {
            Column {
                ThemeMode.entries.forEach { mMode ->
                    RadioButtonPreference(
                        title = mMode.label,
                        selected = mSettings.themeMode == mMode,
                        onClick = {
                            mViewModel.setThemeMode(mMode)
                            mShowThemeMode = false
                        }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(text = "取消", onClick = { mShowThemeMode = false })
                }
            }
        }
    )

    OverlayDialog(
        show = mShowBackAnim,
        title = "返回动画",
        summary = "选择页面打开与返回时的过渡风格",
        onDismissRequest = { mShowBackAnim = false },
        content = {
            Column {
                BackAnimStyle.entries.forEach { mStyle ->
                    RadioButtonPreference(
                        title = mStyle.label,
                        summary = mStyle.summary,
                        selected = mSettings.backAnimStyle == mStyle,
                        onClick = {
                            mViewModel.setBackAnimStyle(mStyle)
                            mShowBackAnim = false
                        }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(text = "取消", onClick = { mShowBackAnim = false })
                }
            }
        }
    )

    OverlayBottomSheet(
        show = mShowPalette,
        title = "主题色",
        onDismissRequest = { mShowPalette = false }
    ) {
        PaletteSheet(
            mSettings = mSettings,
            mOnPalette = { mViewModel.setPalette(it) },
            mOnHue = { mViewModel.setCustomHue(it) },
            mOnSaturation = { mViewModel.setCustomSaturation(it) },
            mOnDone = { mShowPalette = false }
        )
    }
}

/** 实时预览卡：展示当前主题色在卡片、按钮与文字上的效果 */
@Composable
private fun ThemePreviewCard(mSettings: UiSettings) {
    val mWenmo = LocalWenmoColors.current
    val mPrimary = MiuixTheme.colorScheme.primary
    val mShape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(mShape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(mPrimary, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = MiuixTheme.colorScheme.onPrimary)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(text = "主题预览", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${mSettings.palette.label} · ${if (mWenmo.isDark) "深色" else "浅色"}",
                    fontSize = 12.sp,
                    color = mWenmo.onSurfaceVariant
                )
            }
            Text(
                text = if (mSettings.designStyle == DesignStyle.MATERIAL_YOU) "Material You" else "MIUIX",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = mPrimary,
                modifier = Modifier
                    .background(mPrimary.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("标准模式", "极限模式", "好友对战").forEachIndexed { mIndex, mLabel ->
                val mSelected = mIndex == 0
                Text(
                    text = mLabel,
                    fontSize = 12.sp,
                    fontWeight = if (mSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (mSelected) MiuixTheme.colorScheme.onPrimary else mWenmo.onSurfaceVariant,
                    modifier = Modifier
                        .background(
                            if (mSelected) mPrimary else mWenmo.surfaceVariant,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .background(mPrimary, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "开始对局",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onPrimary
                )
            }
            Box(
                Modifier
                    .height(40.dp)
                    .background(mWenmo.surfaceVariant, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "对战记录", fontSize = 14.sp, color = mWenmo.onSurfaceVariant)
            }
        }
    }
}

/** 主题色选择面板：预设色块 + 自定义色相/饱和度 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteSheet(
    mSettings: UiSettings,
    mOnPalette: (ThemePalette) -> Unit,
    mOnHue: (Float) -> Unit,
    mOnSaturation: (Float) -> Unit,
    mOnDone: () -> Unit
) {
    val mWenmo = LocalWenmoColors.current
    val mIsDark = mWenmo.isDark
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemePalette.entries.forEach { mPalette ->
                val mSelected = mSettings.palette == mPalette
                val mColor = if (mPalette == ThemePalette.CUSTOM) {
                    hslColor(mSettings.customHue, mSettings.customSaturation, if (mIsDark) 0.66f else 0.42f)
                } else {
                    previewColor(mPalette, mIsDark)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(64.dp)
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(mColor)
                            .then(
                                if (mSelected) Modifier.border(3.dp, MiuixTheme.colorScheme.onSurface, CircleShape)
                                else Modifier
                            )
                            .clickable { mOnPalette(mPalette) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (mSelected) {
                            Icon(Icons.Filled.Check, contentDescription = "已选中", tint = Color.White)
                        }
                    }
                    Text(
                        text = mPalette.label,
                        fontSize = 11.sp,
                        color = if (mSelected) MiuixTheme.colorScheme.onSurface else mWenmo.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        if (mSettings.palette == ThemePalette.CUSTOM) {
            Text(
                text = "色相 ${mSettings.customHue.toInt()}° · 饱和度 ${(mSettings.customSaturation * 100).toInt()}%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
            PaletteSlider(
                mValue = mSettings.customHue,
                mRange = 0f..360f,
                mOnValue = mOnHue,
                mText = "色相"
            )
            PaletteSlider(
                mValue = mSettings.customSaturation,
                mRange = 0f..1f,
                mOnValue = mOnSaturation,
                mText = "饱和度"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                repeat(12) { mIndex ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(22.dp)
                            .background(
                                hslColor(
                                    mSettings.customHue,
                                    mSettings.customSaturation,
                                    0.20f + mIndex * 0.06f
                                ),
                                RoundedCornerShape(6.dp)
                            )
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            TextButton(text = "完成", onClick = mOnDone)
        }
    }
}

@Composable
private fun PaletteSlider(
    mValue: Float,
    mRange: ClosedFloatingPointRange<Float>,
    mOnValue: (Float) -> Unit,
    mText: String
) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(text = mText, fontSize = 12.sp, color = LocalWenmoColors.current.onSurfaceVariant)
        Slider(
            value = mValue,
            onValueChange = mOnValue,
            valueRange = mRange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** 选项行左侧徽章 */
@Composable
private fun RowBadge(mIcon: ImageVector, mTint: Color) {
    WenmoIconBadge(mIcon = mIcon, mTint = mTint, mModifier = Modifier.padding(end = 12.dp))
}

/** 选项行右侧当前值 */
@Composable
private fun TrailingText(mText: String) {
    Text(
        text = mText,
        fontSize = 14.sp,
        color = LocalWenmoColors.current.onSurfaceVariant,
        modifier = Modifier.padding(end = 6.dp)
    )
}
