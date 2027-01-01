package top.wenmo.arena.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import top.wenmo.arena.MainActivity
import top.wenmo.arena.R
import top.wenmo.arena.network.dto.UserDto

/** 小组件数据缓存与统一刷新 */
object WidgetUpdater {
    private const val PREFS = "wenmo_widget_data"
    private const val KEY_NICK = "nickname"
    private const val KEY_SCORE = "score"
    private const val KEY_GAMES = "games"
    private const val KEY_WINS = "wins"
    private const val KEY_MEMBER = "member"

    fun pushUser(mContext: Context, mUser: UserDto?) {
        val mApp = mContext.applicationContext
        val mNick = mUser?.nickname?.takeIf { it.isNotBlank() } ?: mUser?.username ?: "语文大比拼"
        val mMember = mUser != null && mUser.isGuest != true && !mUser.username.isNullOrBlank()
        mApp.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NICK, mNick)
            .putInt(KEY_SCORE, mUser?.totalScore ?: 0)
            .putInt(KEY_GAMES, mUser?.gamesPlayed ?: 0)
            .putInt(KEY_WINS, mUser?.wins ?: 0)
            .putBoolean(KEY_MEMBER, mMember)
            .apply()
        refreshAll(mApp)
    }

    fun refreshAll(mContext: Context) {
        runCatching {
            val mApp = mContext.applicationContext
            val mMgr = AppWidgetManager.getInstance(mApp) ?: return
            val mStatsProvider = ComponentName(mApp, WenmoStatsWidgetProvider::class.java)
            val mStatsIds = mMgr.getAppWidgetIds(mStatsProvider)
            if (mStatsIds.isNotEmpty()) updateStats(mApp, mMgr, mStatsIds)

            val mQuickProvider = ComponentName(mApp, WenmoQuickWidgetProvider::class.java)
            val mQuickIds = mMgr.getAppWidgetIds(mQuickProvider)
            if (mQuickIds.isNotEmpty()) updateQuick(mApp, mMgr, mQuickIds)
        }
    }

    fun updateStats(mContext: Context, mMgr: AppWidgetManager, mIds: IntArray) {
        val mPrefs = mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mNick = mPrefs.getString(KEY_NICK, "语文大比拼") ?: "语文大比拼"
        val mScore = mPrefs.getInt(KEY_SCORE, 0)
        val mGames = mPrefs.getInt(KEY_GAMES, 0)
        val mWins = mPrefs.getInt(KEY_WINS, 0)
        val mMember = mPrefs.getBoolean(KEY_MEMBER, false)
        val mViews = RemoteViews(mContext.packageName, R.layout.widget_wenmo_stats)
        mViews.setTextViewText(R.id.widget_mark, WidgetTexts.markChar(mNick))
        mViews.setTextViewText(R.id.widget_nickname, mNick)
        mViews.setTextViewText(R.id.widget_subtitle, WidgetTexts.subtitle(mMember))
        mViews.setTextViewText(R.id.widget_score, mScore.toString())
        mViews.setTextViewText(R.id.widget_stats, WidgetTexts.statsLine(mScore, mGames, mWins))
        mViews.setOnClickPendingIntent(R.id.widget_root, openIntent(mContext, "profile", 1))
        mViews.setOnClickPendingIntent(R.id.widget_btn_practice, openIntent(mContext, "practice", 2))
        mViews.setOnClickPendingIntent(R.id.widget_btn_room, openIntent(mContext, "room", 3))
        mIds.forEach { mMgr.updateAppWidget(it, mViews) }
    }

    fun updateQuick(mContext: Context, mMgr: AppWidgetManager, mIds: IntArray) {
        val mViews = RemoteViews(mContext.packageName, R.layout.widget_wenmo_quick)
        mViews.setOnClickPendingIntent(R.id.quick_home, openIntent(mContext, "home", 11))
        mViews.setOnClickPendingIntent(R.id.quick_practice, openIntent(mContext, "practice", 12))
        mViews.setOnClickPendingIntent(R.id.quick_room, openIntent(mContext, "room", 13))
        mViews.setOnClickPendingIntent(R.id.quick_rank, openIntent(mContext, "leaderboard", 14))
        mIds.forEach { mMgr.updateAppWidget(it, mViews) }
    }

    private fun openIntent(mContext: Context, mRoute: String, mReqCode: Int): PendingIntent {
        val mIntent = Intent(mContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_FROM_WIDGET
            putExtra(WidgetTexts.EXTRA_ROUTE, mRoute)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            mContext, mReqCode, mIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    const val ACTION_OPEN_FROM_WIDGET = "top.wenmo.arena.action.OPEN_FROM_WIDGET"
}

class WenmoStatsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(mContext: Context, mAppWidgetManager: AppWidgetManager, mAppWidgetIds: IntArray) {
        super.onUpdate(mContext, mAppWidgetManager, mAppWidgetIds)
        WidgetUpdater.updateStats(mContext, mAppWidgetManager, mAppWidgetIds)
    }
}

class WenmoQuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(mContext: Context, mAppWidgetManager: AppWidgetManager, mAppWidgetIds: IntArray) {
        super.onUpdate(mContext, mAppWidgetManager, mAppWidgetIds)
        WidgetUpdater.updateQuick(mContext, mAppWidgetManager, mAppWidgetIds)
    }
}
