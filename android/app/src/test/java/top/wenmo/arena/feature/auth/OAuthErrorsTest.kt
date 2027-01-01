package top.wenmo.arena.feature.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthErrorsTest {

    @Test
    fun testKnownOAuthErrorsMappedToChinese() {
        assertEquals("你已取消授权", oauthErrorMessage("denied"))
        assertEquals("账号已被停用，无法登录", oauthErrorMessage("disabled"))
        assertTrue(oauthErrorMessage("not_linked").contains("绑定"))
        assertTrue(oauthErrorMessage("unavailable").contains("未开启"))
        assertTrue(oauthErrorMessage("state").contains("校验"))
        assertTrue(oauthErrorMessage("exchange").contains("校验失败"))
    }

    @Test
    fun testUnknownOAuthErrorKeepsCode() {
        assertTrue(oauthErrorMessage("weird_code").contains("weird_code"))
    }
}
