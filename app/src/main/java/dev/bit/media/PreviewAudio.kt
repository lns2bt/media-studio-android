package dev.bit.media

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Player.volume stops at 100%. Apply the remaining gain to decoded PCM, never to device volume. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PreviewAudio {
    private val boost = object : BaseAudioProcessor() {
        @Volatile var multiplier = 1f

        override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
            if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

        override fun queueInput(inputBuffer: ByteBuffer) {
            // Media3 uses the same shared empty buffer on both sides when draining.
            if (!inputBuffer.hasRemaining()) return
            val output = replaceOutputBuffer(inputBuffer.remaining())
            val scale = multiplier
            if (scale == 1f) output.put(inputBuffer)
            else while (inputBuffer.remaining() >= 2) {
                val value = (inputBuffer.short * scale).roundToInt().coerceIn(-32768, 32767)
                output.putShort(value.toShort())
            }
            output.flip()
        }
    }

    fun createPlayer(context: Context): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(boost)).build()
        }
        return ExoPlayer.Builder(context, renderers).build()
    }

    fun apply(player: ExoPlayer, volume: Int, speed: Float) {
        val gain = volume / 100f
        boost.multiplier = maxOf(1f, gain)
        player.volume = minOf(1f, gain)
        if (player.playbackParameters.speed != speed) player.setPlaybackSpeed(speed)
    }
}
