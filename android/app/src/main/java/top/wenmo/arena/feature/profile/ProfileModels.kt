package top.wenmo.arena.feature.profile

/** 成就徽章（与 Web 端 AchievementsPanel 的四个徽章保持一致） */
data class Achievement(
    val key: String,
    val mark: String,
    val label: String,
    val desc: String,
    val unlocked: Boolean
)

fun winRatePercent(mGamesPlayed: Int, mWins: Int): Int {
    if (mGamesPlayed <= 0) return 0
    return ((mWins.toFloat() / mGamesPlayed) * 100f).toInt().coerceIn(0, 100)
}

fun buildAchievements(mGamesPlayed: Int, mWins: Int): List<Achievement> {
    val mRate = winRatePercent(mGamesPlayed, mWins)
    return listOf(
        Achievement("first", "初", "第一次答题", "完成首场对局", mGamesPlayed >= 1),
        Achievement("ten", "十", "十局达人", "累计完成 10 局", mGamesPlayed >= 10),
        Achievement("win", "魁", "拿个第一", "获得一次第一名", mWins >= 1),
        Achievement("rate", "胜", "常胜将军", "胜率达到 60%", mRate >= 60 && mGamesPlayed >= 5)
    )
}

/** 把 RFC3339 时间格式化为 yyyy-MM-dd，解析失败返回占位符 */
fun formatJoinDate(mIso: String?): String {
    val mText = mIso?.trim().orEmpty()
    if (mText.length >= 10 && mText[4] == '-' && mText[7] == '-') return mText.substring(0, 10)
    return "—"
}

/** 历史记录时间：取日期 + 时分（若有） */
fun formatHistoryTime(mIso: String?): String {
    val mText = mIso?.trim().orEmpty()
    if (mText.length >= 16 && mText[10] == 'T') return mText.substring(0, 10) + " " + mText.substring(11, 16)
    return formatJoinDate(mIso)
}
