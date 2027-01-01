package top.wenmo.arena.di

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 当前会话的轻量缓存：供非资料页判断「这是不是我自己」等场景 */
object SessionCache {
    private val mUserId = MutableStateFlow(0)
    val userId: StateFlow<Int> = mUserId.asStateFlow()

    private val mIsMember = MutableStateFlow(false)
    val isMember: StateFlow<Boolean> = mIsMember.asStateFlow()

    fun update(mUserId: Int?, mIsMember: Boolean) {
        this.mUserId.value = mUserId ?: 0
        this.mIsMember.value = mIsMember
    }

    fun clear() {
        mUserId.value = 0
        mIsMember.value = false
    }
}
