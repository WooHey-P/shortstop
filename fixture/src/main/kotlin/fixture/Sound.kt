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
    private var track: AudioTrack? = null

    fun play() {
        if (track != null || manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val tone = ShortArray(RATE) { (sin(2 * PI * 440 * it / RATE) * 3_000).toInt().toShort() }
        track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(tone.size * 2)
            .build()
            .apply {
                write(tone, 0, tone.size)
                setLoopPoints(0, tone.size, -1)
                play()
            }
    }

    fun stop() {
        track?.release() ?: return
        track = null
        manager.abandonAudioFocusRequest(focus)
    }

    private companion object {
        const val RATE = 22_050
    }
}
