package top.wenmo.arena.feature.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import top.wenmo.arena.base.UiState
import top.wenmo.arena.ui.common.EmptyState
import top.wenmo.arena.ui.common.ErrorCard
import top.wenmo.arena.ui.common.LoadingBox
import top.wenmo.arena.ui.common.SectionHeader
import top.wenmo.arena.ui.common.WenmoArrowRow
import top.wenmo.arena.ui.common.WenmoDivider
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WTextField as TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 题库：作品搜索与列表 */
@Composable
fun LibraryScreen(mViewModel: LibraryViewModel = viewModel { LibraryViewModel() }) {
    val mState by mViewModel.worksState.collectAsStateWithLifecycle()
    val mSearch by mViewModel.searchKey.collectAsStateWithLifecycle()
    val mWenmo = LocalWenmoColors.current
    val mCount = (mState as? UiState.Success)?.data?.size ?: 0

    WenmoPage(
        mTitle = "题库",
        mSubtitle = if (mCount > 0) "共 $mCount 部作品" else "按书名、单元或年级检索"
    ) {
        TextField(
            value = mSearch,
            onValueChange = { mViewModel.updateSearch(it) },
            label = "搜索作品",
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
            cornerRadius = 16.dp,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = mWenmo.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp)
                )
            },
            singleLine = true
        )
        when (val mValue = mState) {
            is UiState.Loading -> LoadingBox("正在加载作品…")
            is UiState.Error -> ErrorCard(mText = mValue.message, mOnRetry = { mViewModel.refresh() })
            is UiState.Idle -> EmptyState("暂无数据，输入关键词试试")
            is UiState.Success -> {
                if (mValue.data.isEmpty()) {
                    EmptyState("没有匹配的作品")
                } else {
                    SectionHeader("作品列表")
                    WenmoGroup {
                        mValue.data.forEachIndexed { mIndex, mWork ->
                            WenmoArrowRow(
                                mTitle = mWork.title ?: "未命名作品",
                                mSummary = listOfNotNull(
                                    mWork.book?.takeIf { it.isNotBlank() },
                                    mWork.unit?.takeIf { it.isNotBlank() }
                                ).joinToString(" · ").ifBlank { "综合篇目" },
                                mIcon = Icons.Filled.AutoStories,
                                mTint = MiuixTheme.colorScheme.primary,
                                mTrailing = "${mWork.questionCount ?: 0} 题",
                                mShowArrow = false
                            )
                            if (mIndex != mValue.data.lastIndex) WenmoDivider()
                        }
                    }
                    SectionHeader("提示")
                    WenmoArrowRow(
                        mTitle = "进入单人练习筛选作品",
                        mSummary = "在「练习」页可按科目、题型与难度组合出题",
                        mShowArrow = false,
                        mIcon = Icons.Filled.AutoStories,
                        mTint = mWenmo.info
                    )
                }
            }
        }
    }
}
