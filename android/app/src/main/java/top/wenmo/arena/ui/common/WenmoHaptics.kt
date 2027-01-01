package top.wenmo.arena.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import top.wenmo.arena.ui.theme.LocalHapticEnabled

/** 触感反馈场景 */
enum class WenmoHapticType { LIGHT, TOGGLE, CONFIRM, SUCCESS, ERROR }

/** 纯函数映射：便于单元测试校验场景与系统常量对应关系 */
fun hapticConstantFor(mType: WenmoHapticType, mSdkInt: Int = Build.VERSION.SDK_INT): Int = when (mType) {
    WenmoHapticType.LIGHT -> HapticFeedbackConstants.KEYBOARD_TAP
    WenmoHapticType.TOGGLE -> HapticFeedbackConstants.CLOCK_TICK
    WenmoHapticType.CONFIRM -> HapticFeedbackConstants.VIRTUAL_KEY
    WenmoHapticType.SUCCESS ->
        if (mSdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    WenmoHapticType.ERROR ->
        if (mSdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
}

/** 执行一次系统触感反馈（尊重系统触感开关与用户应用内开关） */
fun performViewHaptic(mView: View, mType: WenmoHapticType, mEnabled: Boolean = true) {
    if (!mEnabled) return
    runCatching { mView.performHapticFeedback(hapticConstantFor(mType)) }
}

/** 组合一个带振动反馈的点击回调 */
@Composable
fun hapticClick(mType: WenmoHapticType = WenmoHapticType.LIGHT, mOnClick: () -> Unit): () -> Unit {
    val mView = LocalView.current
    val mEnabled = LocalHapticEnabled.current
    return {
        performViewHaptic(mView, mType, mEnabled)
        mOnClick()
    }
}
