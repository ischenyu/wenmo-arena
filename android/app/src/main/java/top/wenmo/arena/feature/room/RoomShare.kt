package top.wenmo.arena.feature.room

import android.app.Activity
import android.content.Context
import android.content.Intent
import top.wenmo.arena.BuildConfig

/** 房间邀请链接（与 Web 端 /room/:code 深链一致） */
fun roomInviteLink(mCode: String): String = "${BuildConfig.API_BASE_URL.trimEnd('/')}/room/$mCode"

/** 分享房间号与邀请链接文案 */
fun roomShareText(mCode: String): String =
    "来「语文大比拼」和我一起答题！房间号：$mCode\n${roomInviteLink(mCode)}"

/** 调起系统分享面板分享房间 */
fun shareRoom(mContext: Context, mCode: String) {
    val mIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "语文大比拼 · 房间 $mCode")
        putExtra(Intent.EXTRA_TEXT, roomShareText(mCode))
    }
    val mChooser = Intent.createChooser(mIntent, "分享房间")
    if (mContext !is Activity) mChooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    mContext.startActivity(mChooser)
}
