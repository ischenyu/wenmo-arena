package top.wenmo.arena

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.MutableStateFlow
import top.wenmo.arena.ui.nav.AppRoot
import top.wenmo.arena.ui.theme.WenmoAppTheme

class MainActivity : ComponentActivity() {

    /** 深链解析出的房间号：分享链接 https://game.alistnas.top/room/{code} 打开时自动进房 */
    private val mPendingRoomCode = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        mPendingRoomCode.value = parseRoomCode(intent)
        setContent {
            WenmoAppTheme {
                AppRoot(
                    mPendingRoomCode = mPendingRoomCode,
                    mOnRoomCodeConsumed = { mPendingRoomCode.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseRoomCode(intent)?.let { mPendingRoomCode.value = it }
    }

    private fun parseRoomCode(mIntent: Intent?): String? {
        if (mIntent?.action != Intent.ACTION_VIEW) return null
        val mData = mIntent.data ?: return null
        val mHost = Uri.parse(BuildConfig.API_BASE_URL).host ?: return null
        if (mData.host != mHost) return null
        val mSegments: List<String> = mData.pathSegments ?: emptyList()
        if (mSegments.firstOrNull() != "room") return null
        val mCode = mSegments.getOrNull(1)?.trim()?.uppercase().orEmpty()
        return mCode.takeIf { it.length == 6 && it.all { ch -> ch.isLetterOrDigit() } }
    }
}
