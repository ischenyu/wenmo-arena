package top.wenmo.arena.widget

/** 桌面小组件纯文本格式化（无 Android 依赖，可单元测试） */
object WidgetTexts {
    const val EXTRA_ROUTE = "wenmo_widget_route"
    val VALID_ROUTES = setOf("home", "practice", "room", "library", "leaderboard", "profile", "settings")

    fun markChar(mNickname: String?): String =
        mNickname?.trim()?.firstOrNull()?.toString() ?: "语"

    fun winRateText(mGames: Int, mWins: Int): String {
        if (mGames <= 0) return "—"
        return "${(mWins.coerceAtLeast(0) * 100L / mGames)}%"
    }

    fun statsLine(mScore: Int, mGames: Int, mWins: Int): String =
        "总积分 $mScore · 对局 $mGames · 胜率 ${winRateText(mGames, mWins)}"

    fun subtitle(mIsMember: Boolean): String =
        if (mIsMember) "点击查看我的主页" else "当前访客 · 点击前往我的主页登录"

    fun normalizeRoute(mRaw: String?): String? =
        mRaw?.takeIf { it in VALID_ROUTES }
}
