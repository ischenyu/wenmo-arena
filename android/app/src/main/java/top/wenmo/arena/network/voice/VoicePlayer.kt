package top.wenmo.arena.network.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 单个远端玩家的流式播放器（16 kHz mono PCM16）。
 * 队列预缓冲约 60ms；积压超过约 480ms 时丢弃旧帧，避免延迟越积越大。
 */
class VoicePlayer {

    private val mQueue = LinkedBlockingQueue<ShortArray>(MAX_QUEUED_FRAMES + 2)
    private val mRunning = AtomicBoolean(false)
    private var mThread: Thread? = null
    @Volatile
    private var mTrack: AudioTrack? = null

    fun start() {
        if (mRunning.getAndSet(true)) return
        mThread = Thread({ runLoop() }, "wenmo-voice-player").apply {
            isDaemon = true
            start()
        }
    }

    fun enqueue(mSamples: ShortArray) {
        if (mSamples.isEmpty() || !mRunning.get()) return
        while (mQueue.size >= MAX_QUEUED_FRAMES) {
            mQueue.poll()
        }
        mQueue.offer(mSamples)
    }

    fun stop() {
        if (!mRunning.getAndSet(false)) return
        mQueue.clear()
        mThread?.interrupt()
        mThread = null
        // 注意：AudioTrack 的 stop/release 在播放线程 finally 中完成，避免跨线程竞态
    }

    private fun runLoop() {
        val mAudioTrack = createTrack()
        if (mAudioTrack == null) {
            mRunning.set(false)
            return
        }
        mTrack = mAudioTrack
        try {
            // 预缓冲：先攒够 3 帧（60ms）再开始播放
            val mPrebuffer = ArrayList<ShortArray>(PREBUFFER_FRAMES)
            val mDeadline = System.currentTimeMillis() + 400
            while (mRunning.get() && mPrebuffer.size < PREBUFFER_FRAMES &&
                System.currentTimeMillis() < mDeadline
            ) {
                val mFrame = try {
                    mQueue.poll(40, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    null
                }
                if (mFrame != null) mPrebuffer.add(mFrame)
            }
            if (!mRunning.get()) return
            for (mFrame in mPrebuffer) {
                mAudioTrack.write(mFrame, 0, mFrame.size)
            }
            mAudioTrack.play()
            var mIdleStreak = 0
            while (mRunning.get()) {
                val mFrame = try {
                    mQueue.poll(120, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    null
                }
                if (mFrame == null) {
                    mIdleStreak++
                    if (mIdleStreak >= 3) {
                        // 持续无新帧时暂停并清空缓冲，等待下一次预缓冲
                        if (mAudioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            runCatching { mAudioTrack.pause() }
                            runCatching { mAudioTrack.flush() }
                        }
                        mIdleStreak = 0
                        // 重新等待下一个预缓冲
                        val mNext = try {
                            mQueue.poll(500, TimeUnit.MILLISECONDS)
                        } catch (e: InterruptedException) {
                            null
                        }
                        if (mNext == null) continue
                        mAudioTrack.write(mNext, 0, mNext.size)
                        if (mRunning.get()) runCatching { mAudioTrack.play() }
                    }
                    continue
                }
                mIdleStreak = 0
                if (mAudioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { mAudioTrack.play() }
                }
                mAudioTrack.write(mFrame, 0, mFrame.size)
            }
        } catch (t: Throwable) {
            // 播放异常静默降级，不影响答题
        } finally {
            runCatching { mAudioTrack.pause() }
            runCatching { mAudioTrack.flush() }
            runCatching { mAudioTrack.release() }
            mTrack = null
        }
    }

    private fun createTrack(): AudioTrack? {
        return try {
            val mMin = AudioTrack.getMinBufferSize(
                VoiceFrameCodec.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(VoiceFrameCodec.FRAME_BYTES * 4)
            val mTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(VoiceFrameCodec.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(mMin * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (mTrack.state != AudioTrack.STATE_INITIALIZED) {
                mTrack.release()
                null
            } else {
                mTrack
            }
        } catch (t: Throwable) {
            null
        }
    }

    companion object {
        private const val PREBUFFER_FRAMES = 3
        private const val MAX_QUEUED_FRAMES = 24
    }
}
