package top.wenmo.arena.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** UiState 状态机测试 */
class UiStateTest {

    @Test
    fun testStateTransitions() {
        var mState: UiState<String> = UiState.Idle
        assertTrue(mState is UiState.Idle)

        mState = UiState.Loading
        assertTrue(mState is UiState.Loading)

        mState = UiState.Success("ok")
        assertEquals("ok", (mState as UiState.Success).data)

        mState = UiState.Error("网络异常")
        assertEquals("网络异常", (mState as UiState.Error).message)
    }

    @Test
    fun testSuccessHoldsNullableData() {
        val mState = UiState.Success<String?>(null)
        assertTrue(mState is UiState.Success)
        assertEquals(null, mState.data)
    }
}
