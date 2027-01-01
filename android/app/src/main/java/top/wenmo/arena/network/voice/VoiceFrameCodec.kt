package top.wenmo.arena.network.voice

/**
 * 服务器中转语音帧编解码（对照 docs/VOICE.md 5.2 与服务端 voice.go）。
 *
 * 帧格式（小端）：
 *   [0]='V'(0x56) [1]='M'(0x4D) [2]=version(1) [3]=slot
 *   [4..7]=seq(uint32 LE) [8]=flags [9]=reserved [10..]=PCM16LE mono
 *
 * 采集参数：16 kHz / 单声道 / 16 bit，20ms 一帧 = 320 采样 = 640 字节。
 */
object VoiceFrameCodec {

    const val MAGIC0 = 0x56
    const val MAGIC1 = 0x4D
    const val VERSION = 1
    const val HEADER_SIZE = 10
    const val SAMPLE_RATE = 16_000
    const val FRAME_SAMPLES = 320
    const val FRAME_BYTES = FRAME_SAMPLES * 2
    const val FRAME_DURATION_MS = 20
    const val MAX_FRAME_BYTES = 4096
    const val MAX_PCM_BYTES = MAX_FRAME_BYTES - HEADER_SIZE

    data class Frame(
        val slot: Int,
        val seq: Long,
        val flags: Int,
        val pcm: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Frame) return false
            return slot == other.slot && seq == other.seq && flags == other.flags &&
                pcm.contentEquals(other.pcm)
        }

        override fun hashCode(): Int {
            var mResult = slot
            mResult = 31 * mResult + seq.hashCode()
            mResult = 31 * mResult + flags
            mResult = 31 * mResult + pcm.contentHashCode()
            return mResult
        }
    }

    /** 组装一帧：发送端 slot 固定填 0，服务端会覆写为真实房间槽位 */
    fun build(
        mSeq: Long,
        mPcm: ByteArray,
        mOffset: Int = 0,
        mLength: Int = mPcm.size - mOffset,
        mSlot: Int = 0,
        mFlags: Int = 0
    ): ByteArray {
        require(mLength >= 2 && mLength <= MAX_PCM_BYTES && mLength % 2 == 0) {
            "PCM 长度非法: $mLength"
        }
        val mOut = ByteArray(HEADER_SIZE + mLength)
        mOut[0] = MAGIC0.toByte()
        mOut[1] = MAGIC1.toByte()
        mOut[2] = VERSION.toByte()
        mOut[3] = (mSlot and 0xFF).toByte()
        mOut[4] = (mSeq and 0xFF).toByte()
        mOut[5] = ((mSeq shr 8) and 0xFF).toByte()
        mOut[6] = ((mSeq shr 16) and 0xFF).toByte()
        mOut[7] = ((mSeq shr 24) and 0xFF).toByte()
        mOut[8] = (mFlags and 0xFF).toByte()
        mOut[9] = 0
        System.arraycopy(mPcm, mOffset, mOut, HEADER_SIZE, mLength)
        return mOut
    }

    /** 解析下行中转帧，头部不合法或长度越界返回 null */
    fun parse(mData: ByteArray): Frame? {
        if (mData.size <= HEADER_SIZE || mData.size > MAX_FRAME_BYTES) return null
        if ((mData[0].toInt() and 0xFF) != MAGIC0) return null
        if ((mData[1].toInt() and 0xFF) != MAGIC1) return null
        if ((mData[2].toInt() and 0xFF) != VERSION) return null
        val mSlot = mData[3].toInt() and 0xFF
        val mSeq = (mData[4].toLong() and 0xFF) or
            ((mData[5].toLong() and 0xFF) shl 8) or
            ((mData[6].toLong() and 0xFF) shl 16) or
            ((mData[7].toLong() and 0xFF) shl 24)
        val mFlags = mData[8].toInt() and 0xFF
        val mPcmSize = (mData.size - HEADER_SIZE) and 1.inv()
        val mPcm = mData.copyOfRange(HEADER_SIZE, HEADER_SIZE + mPcmSize)
        return Frame(mSlot, mSeq, mFlags, mPcm)
    }

    /** PCM16LE 单帧均方根音量，归一化到 0..1 */
    fun rmsLevel(mPcm: ByteArray, mOffset: Int = 0, mLength: Int = mPcm.size - mOffset): Float {
        val mCount = mLength / 2
        if (mCount <= 0) return 0f
        var mSum = 0.0
        var mIdx = 0
        while (mIdx < mCount) {
            val mLo = mPcm[mOffset + mIdx * 2].toInt() and 0xFF
            val mHi = mPcm[mOffset + mIdx * 2 + 1].toInt()
            val mSample = ((mHi shl 8) or mLo).toShort().toInt()
            val mNorm = mSample / 32768f
            mSum += mNorm.toDouble() * mNorm
            mIdx++
        }
        return kotlin.math.sqrt(mSum / mCount).toFloat().coerceIn(0f, 1f)
    }

    /** Short 采样转 PCM16LE 字节 */
    fun shortsToBytes(mShorts: ShortArray, mCount: Int): ByteArray {
        val mOut = ByteArray(mCount * 2)
        for (mIdx in 0 until mCount) {
            val mValue = mShorts[mIdx].toInt()
            mOut[mIdx * 2] = (mValue and 0xFF).toByte()
            mOut[mIdx * 2 + 1] = ((mValue shr 8) and 0xFF).toByte()
        }
        return mOut
    }

    /** PCM16LE 字节转 Short 采样（播放端） */
    fun bytesToShorts(mPcm: ByteArray, mOffset: Int = 0, mLength: Int = mPcm.size - mOffset): ShortArray {
        val mCount = mLength / 2
        val mOut = ShortArray(mCount)
        for (mIdx in 0 until mCount) {
            val mLo = mPcm[mOffset + mIdx * 2].toInt() and 0xFF
            val mHi = mPcm[mOffset + mIdx * 2 + 1].toInt()
            mOut[mIdx] = ((mHi shl 8) or mLo).toShort()
        }
        return mOut
    }
}
