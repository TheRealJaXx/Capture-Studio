package com.example.net

import java.io.ByteArrayOutputStream

/**
 * Packages encoded H.264 (AVC) and AAC frames into FLV tag payloads compatible with
 * YouTube Live, Twitch, Kick, Facebook Live, and standard RTMP ingest servers.
 */
object FlvMuxer {

    fun buildMetaDataPayload(
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int,
        audioBitrateKbps: Int,
        audioSampleRateHz: Int
    ): ByteArray {
        val out = ByteArrayOutputStream(256)
        Amf0Codec.writeString(out, "@setDataFrame")
        Amf0Codec.writeString(out, "onMetaData")
        Amf0Codec.writeEcmaArray(
            out,
            linkedMapOf(
                "width" to width.toDouble(),
                "height" to height.toDouble(),
                "videodatarate" to videoBitrateKbps.toDouble(),
                "framerate" to fps.toDouble(),
                "videocodecid" to 7.0, // AVC (H.264)
                "audiodatarate" to audioBitrateKbps.toDouble(),
                "audiosamplerate" to audioSampleRateHz.toDouble(),
                "audiosamplesize" to 16.0,
                "stereo" to true,
                "audiocodecid" to 10.0, // AAC
                "encoder" to "CaptureStudioRTMP/1.0"
            )
        )
        return out.toByteArray()
    }

    /**
     * Extracts individual NAL units from an Annex-B byte array (handling 3-byte or 4-byte start codes).
     */
    fun splitAnnexBNalUnits(data: ByteArray): List<ByteArray> {
        val nalus = mutableListOf<ByteArray>()
        var i = 0
        var naluStart = -1

        while (i < data.size) {
            val isFourByte = i + 3 < data.size &&
                data[i].toInt() == 0 && data[i + 1].toInt() == 0 &&
                data[i + 2].toInt() == 0 && data[i + 3].toInt() == 1
            val isThreeByte = !isFourByte && i + 2 < data.size &&
                data[i].toInt() == 0 && data[i + 1].toInt() == 0 &&
                data[i + 2].toInt() == 1

            if (isFourByte || isThreeByte) {
                if (naluStart >= 0 && i > naluStart) {
                    nalus.add(data.copyOfRange(naluStart, i))
                }
                i += if (isFourByte) 4 else 3
                naluStart = i
            } else {
                i++
            }
        }

        if (naluStart >= 0 && naluStart < data.size) {
            nalus.add(data.copyOfRange(naluStart, data.size))
        } else if (nalus.isEmpty() && data.isNotEmpty()) {
            nalus.add(data)
        }
        return nalus
    }

    /**
     * Builds the FLV AVC Sequence Header packet (AVCDecoderConfigurationRecord) from SPS and PPS NALUs.
     */
    fun buildAvcSequenceHeader(sps: ByteArray, pps: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(16 + sps.size + pps.size)
        // FrameType=1 (keyframe), CodecID=7 (AVC) => 0x17
        out.write(0x17)
        // AVCPacketType = 0 (AVC sequence header)
        out.write(0x00)
        // CompositionTime = 0 (3 bytes)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)

        // AVCDecoderConfigurationRecord
        out.write(0x01) // configurationVersion
        out.write(if (sps.size > 1) sps[1].toInt() and 0xFF else 0x42) // AVCProfileIndication
        out.write(if (sps.size > 2) sps[2].toInt() and 0xFF else 0x00) // profile_compatibility
        out.write(if (sps.size > 3) sps[3].toInt() and 0xFF else 0x1F) // AVCLevelIndication
        out.write(0xFF) // lengthSizeMinusOne = 3 (4-byte lengths)

        // numOfSequenceParameterSets = 1 (0xE1)
        out.write(0xE1)
        out.write((sps.size ushr 8) and 0xFF)
        out.write(sps.size and 0xFF)
        out.write(sps)

        // numOfPictureParameterSets = 1
        out.write(0x01)
        out.write((pps.size ushr 8) and 0xFF)
        out.write(pps.size and 0xFF)
        out.write(pps)

        return out.toByteArray()
    }

    /**
     * Wraps one or more H.264 NAL units into an FLV AVC NALU tag payload (length-prefixed).
     */
    fun buildAvcNaluPacket(nalus: List<ByteArray>, isKeyFrame: Boolean): ByteArray {
        val out = ByteArrayOutputStream(nalus.sumOf { it.size + 4 } + 5)
        out.write(if (isKeyFrame) 0x17 else 0x27)
        out.write(0x01) // AVC NALU
        out.write(0x00) // CTS
        out.write(0x00)
        out.write(0x00)

        for (nalu in nalus) {
            if (nalu.isEmpty()) continue
            val len = nalu.size
            out.write((len ushr 24) and 0xFF)
            out.write((len ushr 16) and 0xFF)
            out.write((len ushr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(nalu)
        }
        return out.toByteArray()
    }

    fun buildAacSequenceHeader(audioSpecificConfig: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(2 + audioSpecificConfig.size)
        // SoundFormat=10 (AAC), SoundRate=3 (44kHz), SoundSize=1 (16-bit), SoundType=1 (Stereo) => 0xAF
        out.write(0xAF)
        out.write(0x00) // AAC sequence header
        out.write(audioSpecificConfig)
        return out.toByteArray()
    }

    fun buildAacRawPacket(aacFrame: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(2 + aacFrame.size)
        out.write(0xAF)
        out.write(0x01) // AAC raw
        out.write(aacFrame)
        return out.toByteArray()
    }
}
