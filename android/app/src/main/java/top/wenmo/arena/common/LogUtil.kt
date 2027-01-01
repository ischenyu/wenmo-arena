package top.wenmo.arena.common

import android.util.Log
import top.wenmo.arena.BuildConfig

/** 统一日志工具，DEBUG 受 BuildConfig 控制，统一 TAG */
object LogUtil {

    private const val TAG = "WenmoApp"

    private val mIsDebug: Boolean = BuildConfig.DEBUG

    fun i(msg: String) {
        if (mIsDebug) Log.i(TAG, msg)
    }

    fun w(msg: String) {
        if (mIsDebug) Log.w(TAG, msg)
    }

    fun e(msg: String, tr: Throwable? = null) {
        if (mIsDebug) Log.e(TAG, msg, tr)
    }
}
