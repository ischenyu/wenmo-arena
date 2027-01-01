package top.wenmo.arena.ui.common

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 从系统图片选择器返回的 Uri 读取字节与 MIME 类型 */
data class PickedImage(
    val bytes: ByteArray,
    val mimeType: String,
    val fileName: String
)

suspend fun readPickedImage(mContext: Context, mUri: Uri): PickedImage? = withContext(Dispatchers.IO) {
    try {
        val mResolver = mContext.contentResolver
        val mMime = mResolver.getType(mUri) ?: "image/jpeg"
        val mBytes = mResolver.openInputStream(mUri)?.use { it.readBytes() } ?: return@withContext null
        var mName = "image_${System.currentTimeMillis()}"
        runCatching {
            mResolver.query(mUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { mCursor ->
                if (mCursor.moveToFirst()) {
                    val mIdx = mCursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (mIdx >= 0) mCursor.getString(mIdx)?.let { mName = it }
                }
            }
        }
        PickedImage(mBytes, mMime, mName)
    } catch (_: Exception) {
        null
    }
}
