package fixture

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/** 영상 앱처럼 오디오 포커스를 얻어 소리를 내고, 빼앗기면 멈춘다. */
class Sound(context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) stop() }
        .build()

    // 진짜 플레이어처럼 멈췄다가 이어 쓴다. 매번 새로 만들면 멈춘 상태가 남는 문제를 못 본다.
    private val track by lazy {
        val tone = ShortArray(RATE) { (sin(2 * PI * 440 * it / RATE) * 3_000).toInt().toShort() }
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(tone.size * 2)
            .build()
            .apply {
                write(tone, 0, tone.size)
                setLoopPoints(0, tone.size, -1)
            }
    }
    private var isPlaying = false

    fun play() {
        if (isPlaying || manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        track.play()
        isPlaying = true
    }

    fun stop() {
        if (!isPlaying) return
        track.pause()
        isPlaying = false
        manager.abandonAudioFocusRequest(focus)
    }

    private companion object {
        const val RATE = 22_050
    }
}
