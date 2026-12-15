package com.example.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.example.data.model.DecoderMode

@OptIn(UnstableApi::class)
class AuraRenderersFactory(
    context: Context,
    private val decoderMode: DecoderMode
) : DefaultRenderersFactory(context) {

    init {
        when (decoderMode) {
            DecoderMode.HW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
                setEnableDecoderFallback(false)
                setMediaCodecSelector(createFilteredSelector(preferSoftware = false, allowFallback = true))
            }

            DecoderMode.HW_PLUS -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setEnableDecoderFallback(true)
                forceEnableMediaCodecAsynchronousQueueing()
                setMediaCodecSelector(createFilteredSelector(preferSoftware = false, allowFallback = true))
            }

            DecoderMode.SW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_PREFER)
                setEnableDecoderFallback(true)
                setMediaCodecSelector(createFilteredSelector(preferSoftware = true, allowFallback = true))
            }
        }
    }

    private fun createFilteredSelector(
        preferSoftware: Boolean,
        allowFallback: Boolean
    ): MediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val allDecoders = MediaCodecUtil.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )

        val softwareDecoders = allDecoders.filter { isSoftwareCodec(it) }
        val hardwareDecoders = allDecoders.filterNot { isSoftwareCodec(it) }

        if (preferSoftware) {
            when {
                softwareDecoders.isNotEmpty() && allowFallback -> softwareDecoders + hardwareDecoders
                softwareDecoders.isNotEmpty() -> softwareDecoders
                else -> allDecoders
            }
        } else {
            when {
                hardwareDecoders.isNotEmpty() && allowFallback -> hardwareDecoders + softwareDecoders
                hardwareDecoders.isNotEmpty() -> hardwareDecoders
                else -> allDecoders
            }
        }
    }

    private fun isSoftwareCodec(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.softwareOnly
        } else {
            val n = info.name.lowercase()
            n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.")
        }
    }
}
