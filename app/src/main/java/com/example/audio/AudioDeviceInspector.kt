package com.example.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.model.AudioHardwareReport
import com.example.model.MediaSourceMetadata
import com.example.model.OutputDeviceSummary

/**
 * Inspects real Android AudioManager output devices, supported bitstream/PCM encodings,
 * channel masks, and MediaExtractor container/codec metadata without making false claims.
 */
object AudioDeviceInspector {

    fun inspectHardware(context: Context, selectedDeviceId: Int? = null): AudioHardwareReport {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val systemSampleRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.toIntOrNull() ?: 48000

        val summaries = outputs.map { dev ->
            OutputDeviceSummary(
                id = dev.id,
                name = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: deviceTypeLabel(dev.type),
                typeLabel = deviceTypeLabel(dev.type),
                channelCounts = dev.channelCounts.toList().ifEmpty { listOf(2) },
                sampleRates = dev.sampleRates.toList().ifEmpty { listOf(systemSampleRate) },
                encodings = dev.encodings.map { encodingLabel(it) }.distinct(),
            )
        }

        val activeDevice = summaries.firstOrNull { it.id == selectedDeviceId }
            ?: summaries.firstOrNull {
                it.typeLabel.contains("HDMI") ||
                    it.typeLabel.contains("Headphones") ||
                    it.typeLabel.contains("Bluetooth") ||
                    it.typeLabel.contains("USB")
            }
            ?: summaries.firstOrNull()

        val allEncodings = outputs.flatMap { it.encodings.toList() }.toSet()
        val maxChannels = outputs.flatMap { it.channelCounts.toList() }.maxOrNull() ?: 2
        val maxSampleRate = outputs.flatMap { it.sampleRates.toList() }.maxOrNull() ?: systemSampleRate

        val formatSupport = linkedMapOf(
            "Dolby Digital (AC-3)" to allEncodings.contains(AudioFormat.ENCODING_AC3),
            "Dolby Digital Plus (E-AC-3)" to allEncodings.contains(AudioFormat.ENCODING_E_AC3),
            "Dolby Atmos (E-AC-3 JOC)" to (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    allEncodings.contains(AudioFormat.ENCODING_E_AC3_JOC)
                ),
            "DTS" to allEncodings.contains(AudioFormat.ENCODING_DTS),
            "DTS-HD" to allEncodings.contains(AudioFormat.ENCODING_DTS_HD),
            "PCM" to (
                allEncodings.contains(AudioFormat.ENCODING_PCM_16BIT) ||
                    allEncodings.contains(AudioFormat.ENCODING_PCM_FLOAT) ||
                    allEncodings.isEmpty()
                ),
            "Stereo (2.0 CH)" to (maxChannels >= 2),
            "5.1 CH Discrete" to (maxChannels >= 6),
            "7.1 CH Discrete" to (maxChannels >= 8),
            "AAC" to allEncodings.any {
                it == AudioFormat.ENCODING_AAC_LC ||
                    it == AudioFormat.ENCODING_AAC_HE_V1 ||
                    it == AudioFormat.ENCODING_AAC_HE_V2
            },
            "MP3" to allEncodings.contains(AudioFormat.ENCODING_MP3),
            "FLAC" to false, // Android decodes FLAC to PCM before AudioTrack sink
        )

        return AudioHardwareReport(
            activeOutputName = activeDevice?.name ?: "Built-in Speaker",
            activeOutputType = activeDevice?.typeLabel ?: "Device Speaker",
            hardwareMaxChannels = maxChannels,
            hardwareSampleRateHz = maxSampleRate,
            supportsPhysicalMultichannel = maxChannels >= 6,
            supportedFormats = formatSupport,
            connectedDevices = summaries,
        )
    }

    fun inspectMediaUri(context: Context, uri: Uri): MediaSourceMetadata {
        val displayName = resolveDisplayName(context, uri)
        val ext = displayName.substringAfterLast('.', "").uppercase()
        val container = when (ext) {
            "MKV" -> "MKV (Matroska)"
            "MP4", "M4A", "M4V" -> "MP4 / MPEG-4"
            "FLAC" -> "FLAC Container"
            "MP3" -> "MP3 Stream"
            "AAC" -> "AAC ADTS"
            "WAV" -> "WAV / RIFF PCM"
            else -> ext.ifBlank { "Media Container" }
        }

        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioFormat: MediaFormat? = null
            var hasVideo = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/") && audioFormat == null) {
                    audioFormat = fmt
                } else if (mime.startsWith("video/")) {
                    hasVideo = true
                }
            }

            if (audioFormat == null) {
                MediaSourceMetadata(
                    displayName = displayName,
                    isBuiltInDemo = false,
                    containerLabel = container,
                    codecLabel = "No audio track detected",
                )
            } else {
                val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: "audio/unknown"
                val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 48000
                val channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else 2
                val bitrate = if (audioFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    audioFormat.getInteger(MediaFormat.KEY_BIT_RATE) / 1000
                } else null
                val pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    audioFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ) {
                    when (audioFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                        AudioFormat.ENCODING_PCM_8BIT -> "8-bit PCM"
                        AudioFormat.ENCODING_PCM_16BIT -> "16-bit PCM"
                        AudioFormat.ENCODING_PCM_FLOAT -> "32-bit Float PCM"
                        else -> "16-bit Decoded PCM"
                    }
                } else {
                    "16-bit Decoded PCM"
                }

                val codecLabel = when {
                    mime.contains("eac3-joc") -> "Dolby Digital Plus w/ Atmos (E-AC-3 JOC)"
                    mime.contains("eac3") -> "Dolby Digital Plus (E-AC-3)"
                    mime.contains("ac3") -> "Dolby Digital (AC-3)"
                    mime.contains("dts-hd") || mime.contains("dtshd") -> "DTS-HD"
                    mime.contains("dts") -> "DTS"
                    mime.contains("flac") -> "FLAC Lossless"
                    mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
                    mime.contains("mp4a") || mime.contains("aac") -> "AAC"
                    mime.contains("raw") -> "Linear PCM"
                    else -> mime
                }

                val badges = buildSet {
                    if (mime.contains("eac3-joc")) add("Dolby Atmos")
                    if (mime.contains("eac3")) add("Dolby Digital Plus")
                    if (mime.contains("ac3")) add("Dolby Digital")
                    if (mime.contains("dts-hd") || mime.contains("dtshd")) add("DTS-HD")
                    if (mime.contains("dts")) add("DTS")
                    if (mime.contains("flac")) add("FLAC")
                    if (mime.contains("mpeg") || mime.contains("mp3")) add("MP3")
                    if (mime.contains("mp4a") || mime.contains("aac")) add("AAC")
                    if (mime.contains("raw")) add("PCM")
                    if (ext == "MKV") add("MKV")
                    if (ext == "MP4" || ext == "M4A" || hasVideo) add("MP4")
                    when (channels) {
                        2 -> add("Stereo")
                        6 -> add("5.1 CH")
                        8 -> add("7.1 CH")
                    }
                }

                val chLabel = when (channels) {
                    1 -> "Mono (1.0 CH)"
                    2 -> "Stereo (2.0 CH)"
                    6 -> "5.1 Surround (6 CH)"
                    8 -> "7.1 Surround (8 CH)"
                    else -> "$channels Channels"
                }

                MediaSourceMetadata(
                    displayName = displayName,
                    isBuiltInDemo = false,
                    containerLabel = if (hasVideo) "$container (Video+Audio)" else container,
                    codecLabel = codecLabel,
                    sampleRateHz = sampleRate,
                    channelCount = channels,
                    channelLayoutLabel = chLabel,
                    bitDepthLabel = pcmEncoding,
                    bitrateKbps = bitrate,
                    detectedFormatBadges = badges,
                )
            }
        } catch (_: Throwable) {
            MediaSourceMetadata(
                displayName = displayName,
                isBuiltInDemo = false,
                containerLabel = container,
                codecLabel = "Metadata inaccessible",
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment ?: "Selected Media"
    }

    private fun deviceTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker / TV"
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI Output"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
        AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio DAC"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Optical / S/PDIF"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog Line Out"
        else -> "Audio Output ($type)"
    }

    private fun encodingLabel(enc: Int): String = when (enc) {
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM Float"
        AudioFormat.ENCODING_AC3 -> "Dolby Digital (AC-3)"
        AudioFormat.ENCODING_E_AC3 -> "Dolby Digital Plus (E-AC-3)"
        AudioFormat.ENCODING_E_AC3_JOC -> "Dolby Atmos (E-AC-3 JOC)"
        AudioFormat.ENCODING_DTS -> "DTS"
        AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
        AudioFormat.ENCODING_MP3 -> "MP3"
        AudioFormat.ENCODING_AAC_LC -> "AAC-LC"
        AudioFormat.ENCODING_DOLBY_TRUEHD -> "Dolby TrueHD"
        else -> "Encoding #$enc"
    }
}
