package top.wenmo.arena.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.wenmo.arena.ui.theme.UiSettings
import java.time.Instant

class ErrorReportTest {

    @Test
    fun testDefaultSettingsEnableErrorReport() {
        assertTrue(UiSettings().isErrorReport)
        assertFalse(UiSettings().copy(isErrorReport = false).isErrorReport)
    }

    @Test
    fun testSanitizeMasksTokensAndPasswords() {
        val mRaw = "Authorization: Bearer abc.def-ghi password=hunter2 token: xyz999"
        val mClean = ErrorReportFormatter.sanitize(mRaw)
        assertFalse(mClean.contains("abc.def-ghi"))
        assertFalse(mClean.contains("hunter2"))
        assertFalse(mClean.contains("xyz999"))
        assertTrue(mClean.contains("***"))
        assertTrue(mClean.contains("password=***"))

        val mJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcdefghijklmnop"
        assertEquals("[JWT]", ErrorReportFormatter.sanitize(mJwt))
    }

    @Test
    fun testTruncateLimitsLength() {
        assertEquals("abcdef", ErrorReportFormatter.truncate("abcdef", 10))
        val mLong = ErrorReportFormatter.truncate("abcdef", 4)
        assertEquals(4, mLong.length)
        assertTrue(mLong.endsWith("…"))
    }

    @Test
    fun testBuildRequestCarriesThrowableDeviceAndTime() {
        val mRoot = IllegalArgumentException("token=secret123")
        val mTop = IllegalStateException("outer failure", mRoot)
        val mMeta = ErrorReportMeta(
            deviceId = "device-1",
            appVersion = "0.9.0",
            osVersion = "Android 15 (API 35)",
            deviceModel = "Xiaomi 23127PN0CC",
            locale = "zh-CN",
            sdkInt = 35,
            isDebug = false
        )
        val mNow = Instant.parse("2027-01-02T12:00:00Z").toEpochMilli()
        val mReq = ErrorReportFormatter.buildRequest(mTop, mMeta, "main", mNow)
        assertEquals("device-1", mReq.deviceId)
        assertEquals("android", mReq.platform)
        assertEquals("0.9.0", mReq.appVersion)
        assertEquals("Android 15 (API 35)", mReq.osVersion)
        assertEquals("Xiaomi 23127PN0CC", mReq.deviceModel)
        assertEquals("fatal", mReq.level)
        assertEquals("exception", mReq.kind)
        assertEquals("java.lang.IllegalStateException: outer failure", mReq.message)
        assertTrue(mReq.stackTrace.contains("Caused by: java.lang.IllegalArgumentException"))
        assertFalse(mReq.stackTrace.contains("secret123"))
        assertEquals("zh-CN", mReq.context["locale"])
        assertEquals("main", mReq.context["thread"])
        assertEquals("2027-01-02T12:00:00Z", mReq.occurredAt)
    }
}
