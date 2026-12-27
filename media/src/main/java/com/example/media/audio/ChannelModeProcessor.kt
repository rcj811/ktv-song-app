package com.example.media.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

enum class ChannelMode { STEREO, LEFT, RIGHT }

/**
 * 傳統 KTV 影片常把「伴奏」和「有人聲」分別放在左右聲道。
 * 選其中一邊並送到兩個喇叭，就能切換導唱，幾乎不吃效能。
 */
@OptIn(UnstableApi::class)
@Singleton
class ChannelModeProcessor @Inject constructor() : BaseAudioProcessor() {

    @Volatile
    var mode: ChannelMode = ChannelMode.STEREO

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val usable = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.channelCount == 2
        return if (usable) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val current = mode
        if (current == ChannelMode.STEREO) {
            output.put(inputBuffer)
        } else {
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= 4) {
                val left = inputBuffer.short
                val right = inputBuffer.short
                val picked = if (current == ChannelMode.LEFT) left else right
                output.putShort(picked)
                output.putShort(picked)
            }
            inputBuffer.position(inputBuffer.limit())
        }
        output.flip()
    }
}
