package top.wenmo.arena.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 延迟与服务器时间偏移换算测试（覆盖「回显 clientTs=0 导致负数/溢出」事故） */
class LatencyMathTest {

    @Test
    fun testUsesLocalSentAtFirst() {
        val mRtt = LatencyMath.rttMs(1_000_000L, 0L, 1_000_042L)
        assertEquals(42, mRtt)
    }

    @Test
    fun testFallsBackToEchoWhenNoLocal() {
        val mRtt = LatencyMath.rttMs(null, 1_000_000L, 1_000_080L)
        assertEquals(80, mRtt)
    }

    @Test
    fun testZeroEchoIsRejected() {
        // 服务端回显 0（客户端未发信封 ts）时不得再算出 now - 0 溢出成负数
        assertNull(LatencyMath.rttMs(null, 0L, 1_700_000_000_000L))
        assertNull(LatencyMath.rttMs(0L, 0L, 1_700_000_000_000L))
    }

    @Test
    fun testNegativeOrHugeRttRejected() {
        assertNull(LatencyMath.rttMs(1_000_500L, null, 1_000_000L))
        assertNull(LatencyMath.rttMs(1_000_000L, null, 1_000_000L + LatencyMath.MAX_RTT_MS + 1))
    }

    @Test
    fun testLocalSentAtPreferredOverBadEcho() {
        // 本地时间可靠，回显值异常（过旧）时仍返回本地 RTT
        val mRtt = LatencyMath.rttMs(9_999_990L, 123L, 10_000_000L)
        assertEquals(10, mRtt)
    }

    @Test
    fun testServerOffsetCompensatesHalfRtt() {
        // 发出时本地 1000，收到时本地 1100（RTT=100），服务端打点 5000 → 服务端比本地快 5000-1050=3950
        val mOffset = LatencyMath.serverOffsetMs(5000L, 1000L, 1100L, 1100L)
        assertEquals(3950L, mOffset)
    }

    @Test
    fun testServerOffsetRejectsInvalid() {
        assertNull(LatencyMath.serverOffsetMs(null, 1000L, 1100L, 1000L))
        assertNull(LatencyMath.serverOffsetMs(0L, 1000L, 1100L, 1000L))
        // 回显为 0 时退化为直接用收到时刻校准，不产生奇怪的半程补偿
        val mOffset = LatencyMath.serverOffsetMs(5000L, null, 0L, 1100L)
        assertEquals(3900L, mOffset)
    }

    @Test
    fun testOffsetFromServerNow() {
        assertEquals(500L, LatencyMath.offsetFromServerNow(1500L, 1000L))
        assertNull(LatencyMath.offsetFromServerNow(null, 1000L))
    }
}
