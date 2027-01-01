package top.wenmo.arena.notify

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import top.wenmo.arena.MainActivity
import top.wenmo.arena.R
import top.wenmo.arena.di.ServiceLocator

/**
 * 系统通知：应用在后台且实时连接仍保持时，对局开始 / 新题目 / 结算 / 房间聊天发系统通知。
 * 通知点击后回到应用当前页面；用户可在「设置 - 通知」关闭。
 */
object RoomNotifier {

    private const val CHANNEL_ROOM = "room_events"
    private const val ID_GAME = 2001
    private const val ID_CHAT = 2002
    private const val ACCENT = 0xFF2E9E62.toInt()

    private var mApp: Application? = null
    private var mStartedCount = 0

    /** 应用入口调用一次：注册通知渠道与前后台监听 */
    fun init(mContext: Context) {
        val mApplication = mContext.applicationContext as? Application ?: return
        if (mApp === mApplication) return
        mApp = mApplication
        createChannel(mApplication)
        mApplication.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                mStartedCount++
            }

            override fun onActivityStopped(activity: Activity) {
                if (mStartedCount > 0) mStartedCount--
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun isAppForeground(): Boolean = mStartedCount > 0

    private fun createChannel(mContext: Context) {
        val mManager = mContext.getSystemService(NotificationManager::class.java) ?: return
        val mChannel = NotificationChannel(
            CHANNEL_ROOM,
            "对局与房间通知",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "对局开始、新题目、结算与房间聊天提醒"
            enableLights(true)
            enableVibration(true)
        }
        mManager.createNotificationChannel(mChannel)
    }

    private fun canNotify(): Boolean {
        val mContext = mApp ?: return false
        if (!ServiceLocator.settings.settings.value.isSystemNotify) return false
        if (isAppForeground()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            mContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return true
    }

    /** 对局开始 */
    fun notifyGameStart(mCode: String) {
        post(ID_GAME, "对局开始", "房间 $mCode 已开始对局，快回来作答")
    }

    /** 新题目（所有玩家同时收到，提醒轮到作答） */
    fun notifyQuestion(mCode: String, mIndex: Int, mTotal: Int) {
        val mNo = if (mTotal > 0) "第 ${mIndex + 1}/$mTotal 题" else "新题目"
        post(ID_GAME, "$mNo · 开始作答", "房间 $mCode 正在对局，点击回来作答")
    }

    /** 对局结束 */
    fun notifyGameOver(mCode: String) {
        post(ID_GAME, "对局结束", "房间 $mCode 的对局已结束，点击查看排名")
    }

    /** 房间聊天消息 */
    fun notifyChat(mCode: String, mSender: String, mContent: String) {
        val mText = mContent.trim().take(60)
        if (mText.isEmpty()) return
        post(ID_CHAT, "房间 $mCode 新消息", "$mSender：$mText")
    }

    /** 离开房间时清掉本应用发出的房间通知 */
    fun clear() {
        val mContext = mApp ?: return
        val mManager = mContext.getSystemService(NotificationManager::class.java) ?: return
        mManager.cancel(ID_GAME)
        mManager.cancel(ID_CHAT)
    }

    private fun post(mId: Int, mTitle: String, mText: String) {
        if (!canNotify()) return
        val mContext = mApp ?: return
        val mManager = mContext.getSystemService(NotificationManager::class.java) ?: return
        val mLaunch = mContext.packageManager.getLaunchIntentForPackage(mContext.packageName)
            ?: Intent(mContext, MainActivity::class.java)
        mLaunch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val mPending = PendingIntent.getActivity(
            mContext,
            mId,
            mLaunch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val mNotification = Notification.Builder(mContext, CHANNEL_ROOM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(mTitle)
            .setContentText(mText)
            .setStyle(Notification.BigTextStyle().bigText(mText))
            .setAutoCancel(true)
            .setColor(ACCENT)
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(mPending)
            .build()
        runCatching { mManager.notify(mId, mNotification) }
    }
}
