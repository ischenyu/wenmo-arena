package top.wenmo.arena.feature.auth

/** 服务端 /login?oauth_error=... 错误码转中文提示（对照 docs/OAUTH.md 与 API.md） */
fun oauthErrorMessage(mCode: String): String = when (mCode) {
    "state" -> "登录状态校验失败，请返回重试"
    "denied" -> "你已取消授权"
    "exchange" -> "登录服务校验失败，请稍后重试"
    "not_linked" -> "该通行证尚未绑定游戏账号，请先注册或联系管理员"
    "disabled" -> "账号已被停用，无法登录"
    "unavailable" -> "服务器暂未开启 OAuth 登录"
    else -> "OAuth 登录失败（$mCode）"
}
