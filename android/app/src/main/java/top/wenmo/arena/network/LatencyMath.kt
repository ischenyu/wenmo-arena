package top.wenmo.arena.network

/**
 * 延迟与服务器时间换算。
 *
 * 服务端 pong 的 payload.clientTs 来自客户端上行消息的信封 ts 字段；
 * 早期客户端未发送信封 ts，导致回显 0、now - 0 再强转 Int 溢出成很大的负数。
 * 这里优先使用本地记录的 ping 发送时间计算 RTT，并过滤不合理的样本。
 */
object LatencyMath {

    /** 超过该值的 RTT 视为时钟异常或旧回应，直接丢弃 */
    const val MAX_RTT_MS = 10_000L

    /**
     * 计算往返延迟（毫秒）。两个候选都无效时返回 null，调用方保留上一次有效值。
     * @param mLocalSentAt 本地最近一次发出 ping 的时刻（与 mReceivedAt 同一时钟）
     * @param mEchoClientTs 服务端回显的信封 clientTs
     * @param mReceivedAt 收到 pong 的本地时刻
     */
    fun rttMs(mLocalSentAt: Long?, mEchoClientTs: Long?, mReceivedAt: Long): Int? {
        if (mLocalSentAt != null && mLocalSentAt > 0) {
            val mRtt = mReceivedAt - mLocalSentAt
            if (mRtt in 0..MAX_RTT_MS) return mRtt.toInt()
        }
        if (mEchoClientTs != null && mEchoClientTs > 0) {
            val mRtt = mReceivedAt - mEchoClientTs
            if (mRtt in 0..MAX_RTT_MS) return mRtt.toInt()
        }
        return null
    }

    /**
     * 估算服务器时间偏移（serverTs - 本地时间）。
     * 用「发送时刻 + RTT/2」近似服务端打点时刻，抵消单程网络延迟。
     */
    fun serverOffsetMs(
        mServerTs: Long?,
        mLocalSentAt: Long?,
        mEchoClientTs: Long?,
        mReceivedAt: Long
    ): Long? {
        if (mServerTs == null || mServerTs <= 0) return null
        val mBase = when {
            mLocalSentAt != null && mLocalSentAt > 0 &&
                (mReceivedAt - mLocalSentAt) in 0..MAX_RTT_MS -> mLocalSentAt
            mEchoClientTs != null && mEchoClientTs > 0 &&
                (mReceivedAt - mEchoClientTs) in 0..MAX_RTT_MS -> mEchoClientTs
            else -> mReceivedAt
        }
        val mRtt = (mReceivedAt - mBase).coerceIn(0, MAX_RTT_MS)
        return mServerTs - (mReceivedAt - mRtt / 2)
    }

    /** 直接用服务端下发的 serverNow 校准（connected / question / answer_ack） */
    fun offsetFromServerNow(mServerNow: Long?, mReceivedAt: Long): Long? {
        if (mServerNow == null || mServerNow <= 0) return null
        return mServerNow - mReceivedAt
    }
}
