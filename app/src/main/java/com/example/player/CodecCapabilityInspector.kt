package com.example.player

import android.media.MediaCodecList
import android.os.Build
import com.example.data.model.CodecCapabilityInfo

object CodecCapabilityInspector {

    private val inspectedCodecs = listOf(
        "video/avc" to "H.264 / AVC (MP4, MKV, FLV, TS)",
        "video/hevc" to "H.265 / HEVC (4K / 8K HDR)",
        "video/x-vnd.on2.vp9" to "VP9 (WebM, 4K)",
        "video/av01" to "AV1 (Next-Gen 4K / 8K)",
        "video/mp4v-es" to "MPEG-4 / DivX (AVI, MOV)",
        "audio/mp4a-latm" to "AAC (M4A, MP4, HLS)",
        "audio/mpeg" to "MP3 (MPEG Audio)",
        "audio/flac" to "FLAC (Lossless Audio)",
        "audio/opus" to "Opus (WebM, MKV, OGG)",
        "audio/vorbis" to "Vorbis (OGG, WebM)",
        "audio/ac3" to "AC-3 / Dolby Digital",
        "audio/eac3" to "E-AC-3 / Dolby Digital Plus"
    )

    fun inspectDeviceCapabilities(): List<CodecCapabilityInfo> {
        val codecList = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }
            .getOrDefault(emptyArray())

        return inspectedCodecs.map { (mime, label) ->
            val hwNames = mutableListOf<String>()
            val swNames = mutableListOf<String>()
            var maxW = 0
            var maxH = 0

            for (info in codecList) {
                if (info.isEncoder) continue
                if (!info.supportedTypes.any { it.equals(mime, ignoreCase = true) }) continue

                val isSw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    info.name.startsWith("OMX.google.", ignoreCase = true) ||
                        info.name.startsWith("c2.android.", ignoreCase = true)
                }

                if (isSw) {
                    swNames.add(info.name)
                } else {
                    hwNames.add(info.name)
                }

                if (mime.startsWith("video/")) {
                    runCatching {
                        val caps = info.getCapabilitiesForType(mime).videoCapabilities
                        if (caps != null) {
                            maxW = maxOf(maxW, caps.supportedWidths.upper)
                            maxH = maxOf(maxH, caps.supportedHeights.upper)
                        }
                    }
                }
            }

            val tier = when {
                !mime.startsWith("video/") -> if (hwNames.isNotEmpty() || swNames.isNotEmpty()) "Supported" else "Not Present"
                maxW >= 7680 || maxH >= 4320 -> "Up to 8K UHD (${maxW}×${maxH})"
                maxW >= 3840 || maxH >= 2160 -> "Up to 4K UHD (${maxW}×${maxH})"
                maxW >= 1920 || maxH >= 1080 -> "Up to Full HD 1080p"
                maxW >= 1280 || maxH >= 720 -> "Up to HD 720p"
                maxW > 0 -> "${maxW}×${maxH}"
                else -> "Unavailable"
            }

            CodecCapabilityInfo(
                mimeType = mime,
                friendlyName = label,
                hardwareDecoders = hwNames.distinct(),
                softwareDecoders = swNames.distinct(),
                maxWidth = maxW,
                maxHeight = maxH,
                maxResolutionTier = tier
            )
        }
    }

    fun getCompatibilityNotes(): List<String> = listOf(
        "HW Mode: Uses dedicated device MediaCodec hardware accelerators for lowest battery usage and smooth 4K/8K playback when supported by the SoC.",
        "HW+ Mode: Combines hardware video decoding with asynchronous buffer queueing and automatic fallback to software decoders for mixed container streams (MKV, AVI, FLV, TS).",
        "SW Mode: Forces Android C2/Google software MediaCodec decoders (c2.android.* / OMX.google.*). Best for fixing hardware glitches on exotic profiles; 4K/8K software decoding depends on CPU throughput.",
        "Hardware/Codec Limits: Proprietary formats such as DTS, TrueHD, Dolby Vision, or 8K 60fps require platform-provided hardware decoders or OEM licenses. MKV/AVI/FLV/TS playback relies on Media3 extractors and available device codecs."
    )
}
