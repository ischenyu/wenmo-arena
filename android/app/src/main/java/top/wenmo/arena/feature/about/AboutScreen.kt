package top.wenmo.arena.feature.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.R
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.WenmoArrowRow
import top.wenmo.arena.ui.common.WenmoBadge
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoIconBadge
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WCard as Card
import top.wenmo.arena.ui.common.WCardDefaults as CardDefaults
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextButton as TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 关于页：应用信息、检查更新（GitHub / 国内代理下载）、外链与开源说明 */
@Composable
fun AboutScreen(
    mNavController: NavController,
    mViewModel: AboutViewModel = viewModel { AboutViewModel() }
) {
    val mState by mViewModel.state.collectAsStateWithLifecycle()
    val mPreferMirror by mViewModel.preferMirror.collectAsStateWithLifecycle()
    val mContext = LocalContext.current
    val mWenmo = LocalWenmoColors.current

    LaunchedEffect(Unit) {
        if (mViewModel.state.value is UpdateUiState.Idle) mViewModel.checkUpdate()
    }

    val mOnInstall: () -> Unit = {
        if (!mViewModel.hasInstallPermission()) {
            val mIntent = mViewModel.installPermissionIntent()
            if (mIntent != null) {
                Toast.makeText(
                    mContext,
                    "请允许「语文大比拼」安装未知应用，然后返回重试",
                    Toast.LENGTH_LONG
                ).show()
                runCatching { mContext.startActivity(mIntent) }
            }
        } else {
            runCatching { mViewModel.install() }.onFailure {
                Toast.makeText(mContext, "无法调起安装器：${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    WenmoPage(
        mTitle = "关于",
        mSubtitle = "版本、更新与开源",
        mOnBack = { mNavController.popBackStack() }
    ) {
        AboutHeroCard()

        SectionHeader("检查更新")
        UpdateCard(
            mState = mState,
            mPreferMirror = mPreferMirror,
            mOnCheck = { mViewModel.checkUpdate() },
            mOnMirror = { mViewModel.setPreferMirror(it) },
            mOnDownload = { mViewModel.download() },
            mOnInstall = mOnInstall
        )
        WenmoHint("安装包来自 GitHub Releases，直连失败会自动回退到国内代理下载")

        SectionHeader("链接")
        WenmoGroup {
            WenmoArrowRow(
                mTitle = "GitHub 仓库",
                mSummary = "ischenyu/wenmo-arena",
                mIcon = Icons.Filled.Code,
                mTint = mWenmo.onSurfaceVariant,
                mOnClick = { openUrl(mContext, UpdateUrls.REPO_URL) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "在线体验网页版",
                mSummary = "game.alistnas.top",
                mIcon = Icons.Filled.Language,
                mTint = mWenmo.info,
                mOnClick = { openUrl(mContext, UpdateUrls.WEB_URL) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "历史版本与发布记录",
                mSummary = "查看全部 Release 与更新说明",
                mIcon = Icons.Filled.NewReleases,
                mTint = mWenmo.gold,
                mOnClick = { openUrl(mContext, UpdateUrls.RELEASES_URL) }
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "问题反馈",
                mSummary = "提交 Issue 或改进建议",
                mIcon = Icons.Filled.BugReport,
                mTint = mWenmo.warning,
                mOnClick = { openUrl(mContext, UpdateUrls.ISSUES_URL) }
            )
        }

        SectionHeader("应用信息")
        WenmoGroup {
            WenmoArrowRow(
                mTitle = "版本号",
                mSummary = "当前安装的版本",
                mIcon = Icons.Filled.PhoneAndroid,
                mTint = MiuixTheme.colorScheme.primary,
                mTrailing = "v${BuildConfig.VERSION_NAME}",
                mShowArrow = false
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "构建号",
                mSummary = "每次发版递增",
                mIcon = Icons.Filled.Storage,
                mTint = mWenmo.success,
                mTrailing = "${BuildConfig.VERSION_CODE}",
                mShowArrow = false
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "服务器地址",
                mSummary = BuildConfig.API_BASE_URL,
                mIcon = Icons.Filled.Link,
                mTint = mWenmo.info,
                mShowArrow = false
            )
            WenmoDivider()
            WenmoArrowRow(
                mTitle = "开源组件",
                mSummary = "Miuix · Jetpack Compose · OkHttp · Coil · Retrofit · kotlinx.serialization",
                mIcon = Icons.Filled.Extension,
                mTint = mWenmo.gold,
                mShowArrow = false
            )
        }
        WenmoHint("语文大比拼 Android v${BuildConfig.VERSION_NAME} · 开源在 GitHub · 与网页端账号互通")
    }
}

@Composable
private fun AboutHeroCard() {
    val mWenmo = LocalWenmoColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            // 注意：这里不能用 R.mipmap.ic_launcher —— 它在 API 26+ 会解析为 adaptive-icon XML，
            // Compose 的 painterResource 只支持 VectorDrawable 与位图，解析自适应图标会直接崩溃。
            painter = painterResource(R.drawable.ic_about_logo),
            contentDescription = "应用图标",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Text(
            text = "语文大比拼",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WenmoBadge("v${BuildConfig.VERSION_NAME}", MiuixTheme.colorScheme.primary)
            WenmoBadge("Miuix 原生风格", mWenmo.info)
            WenmoBadge("开源", mWenmo.success)
        }
        Text(
            text = "和朋友一起，把语文玩明白。\n七科题库 · 联机对战 · 语音开黑 · 战绩排行",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
            color = mWenmo.onSurfaceVariant
        )
    }
}

@Composable
private fun UpdateCard(
    mState: UpdateUiState,
    mPreferMirror: Boolean,
    mOnCheck: () -> Unit,
    mOnMirror: (Boolean) -> Unit,
    mOnDownload: () -> Unit,
    mOnInstall: () -> Unit
) {
    val mWenmo = LocalWenmoColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WenmoIconBadge(Icons.Filled.Download, MiuixTheme.colorScheme.primary)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        text = "软件更新",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "当前版本 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                }
            }
            when (mState) {
                is UpdateUiState.Idle, is UpdateUiState.Checking -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "正在检查更新…",
                            fontSize = 13.sp,
                            color = mWenmo.onSurfaceVariant
                        )
                    }
                }
                is UpdateUiState.Latest -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = mWenmo.success,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "已是最新版本 v${mState.versionName}",
                            fontSize = 13.sp,
                            color = mWenmo.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp).weight(1f)
                        )
                        TextButton(text = "重新检查", onClick = mOnCheck)
                    }
                }
                is UpdateUiState.Available -> {
                    val mInfo = mState.info
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "发现新版本 v${mInfo.versionName}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        WenmoBadge("新版本", MiuixTheme.colorScheme.primary)
                    }
                    if (mInfo.sizeBytes > 0L) {
                        Text(
                            text = "安装包 ${UpdateUrls.formatSize(mInfo.sizeBytes)} · 来源 GitHub Releases",
                            fontSize = 12.sp,
                            color = mWenmo.onSurfaceVariant
                        )
                    }
                    if (mInfo.notes.isNotBlank()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(mWenmo.surfaceVariant)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = mInfo.notes.take(1200),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = mWenmo.onSurfaceVariant
                            )
                        }
                    }
                    MirrorToggle(mPreferMirror = mPreferMirror, mOnMirror = mOnMirror)
                    WenmoButton(
                        mText = "下载更新",
                        mOnClick = mOnDownload,
                        mModifier = Modifier.fillMaxWidth()
                    )
                }
                is UpdateUiState.Downloading -> {
                    val mTotal = mState.total
                    val mFraction = mState.progress
                    Text(
                        text = "正在下载 v${mState.info.versionName}…",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    // 自绘进度条：不依赖组件库版本
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(mWenmo.surfaceVariant)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(mFraction?.coerceIn(0.02f, 1f) ?: 0.02f)
                                .height(8.dp)
                                .background(MiuixTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                        )
                    }
                    val mDetail = buildString {
                        append(UpdateUrls.formatSize(mState.downloaded))
                        if (mTotal > 0L) {
                            append(" / ")
                            append(UpdateUrls.formatSize(mTotal))
                        }
                        if (mFraction != null) {
                            append(" · ")
                            append((mFraction * 100).toInt())
                            append("%")
                        }
                    }
                    Text(
                        text = mDetail,
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    Text(
                        text = if (mPreferMirror) "下载源：国内代理优先（失败自动回退 GitHub 直连）"
                        else "下载源：GitHub 直连（失败自动回退国内代理）",
                        fontSize = 11.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                }
                is UpdateUiState.Ready -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = mWenmo.success,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "v${mState.info.versionName} 下载完成",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    Text(
                        text = "若系统提示「禁止安装未知应用」，请允许后返回此页重试",
                        fontSize = 12.sp,
                        color = mWenmo.onSurfaceVariant
                    )
                    WenmoButton(
                        mText = "安装更新",
                        mOnClick = mOnInstall,
                        mModifier = Modifier.fillMaxWidth()
                    )
                }
                is UpdateUiState.Failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Error,
                            contentDescription = null,
                            tint = mWenmo.danger,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = mState.message,
                            fontSize = 13.sp,
                            color = mWenmo.danger,
                            modifier = Modifier.padding(start = 8.dp).weight(1f)
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WenmoButton(
                            mText = "重试",
                            mOnClick = mOnCheck,
                            mModifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            tint = mWenmo.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .padding(2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MirrorToggle(mPreferMirror: Boolean, mOnMirror: (Boolean) -> Unit) {
    val mWenmo = LocalWenmoColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(mWenmo.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "国内代理优先下载",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = if (mPreferMirror) "使用 GitHub 加速镜像，失败自动回退直连"
                else "优先 GitHub 直连，失败自动回退镜像",
                fontSize = 11.sp,
                color = mWenmo.onSurfaceVariant
            )
        }
        top.wenmo.arena.ui.common.WSwitch(
            checked = mPreferMirror,
            onCheckedChange = mOnMirror
        )
    }
}

private fun openUrl(mContext: Context, mUrl: String) {
    runCatching {
        mContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(mContext, "无法打开链接：$mUrl", Toast.LENGTH_SHORT).show()
    }
}
