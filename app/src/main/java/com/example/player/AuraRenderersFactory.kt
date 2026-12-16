package com.example.player

import android.content.Context
import android.os.Build
import android.util.Log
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
) : DefaultRenderersFactory(context.applicationContext) {

    init {
        when (decoderMode) {
            DecoderMode.HW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
                // Allow safe MediaCodec fallback if a specific hardware profile fails initialization
                setEnableDecoderFallback(true)
                setMediaCodecSelector(createFilteredSelector(preferSoftware = false, allowFallback = true))
            }

            DecoderMode.HW_PLUS -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setEnableDecoderFallback(true)
                // Only enable async MediaCodec buffer queueing on Android 12+ where HAL support is stable;
                // forcing it on Android 8-11 causes native MediaCodec deadlocks/crashes on many chipsets.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    forceEnableMediaCodecAsynchronousQueueing()
                }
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
        val allDecoders = runCatching {
            MediaCodecUtil.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )
        }.onFailure { err ->
            Log.w(TAG, "Decoder query failed for $mimeType: ${err.message}")
        }.getOrDefault(emptyList())

        if (allDecoders.isEmpty()) {
            return@MediaCodecSelector emptyList()
        }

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

    companion object {
        private const val TAG = "AuraRenderersFactory"
    }
}
