package com.example.studio

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

data class RtmpEndpoint(
    val useTls: Boolean,
    val host: String,
    val port: Int,
    val app: String,
    val streamKey: String,
    val tcUrl: String
)

/**
 * Pure-Kotlin RTMP/RTMPS + FLV publisher supporting H.264/AVC video and AAC audio.
 */
class RtmpPublisher(
    private val onStatusChanged: (connected: Boolean, statusText: String) -> Unit
) {
    companion object {
        private const val TAG = "RtmpPublisher"
        private const val RTMP_VERSION: Byte = 3
        private const val HANDSHAKE_SIZE = 1536
        private const val CHUNK_SIZE = 4096

        private const val MSG_SET_CHUNK_SIZE = 1
        private const val MSG_WINDOW_ACK_SIZE = 5
        private const val MSG_SET_PEER_BANDWIDTH = 6
        private const val MSG_AUDIO = 8
        private const val MSG_VIDEO = 9
        private const val MSG_DATA_AMF0 = 18
        private const val MSG_CMD_AMF0 = 20

        fun parseRtmpUrl(rawUrl: String): RtmpEndpoint? {
            val trimmed = rawUrl.trim()
            val useTls: Boolean
            val rest: String
            when {
                trimmed.startsWith("rtmps://", ignoreCase = true) -> {
                    useTls = true
                    rest = trimmed.substring(8)
                }
                trimmed.startsWith("rtmp://", ignoreCase = true) -> {
                    useTls = false
                    rest = trimmed.substring(7)
                }
                else -> return null
            }

            val firstSlash = rest.indexOf('/')
            if (firstSlash <= 0) return null
            val authority = rest.substring(0, firstSlash)
            val pathAndKey = rest.substring(firstSlash + 1).trimStart('/')
            if (pathAndKey.isEmpty()) return null

            val colonIdx = authority.lastIndexOf(':')
            val host: String
            val port: Int
            if (colonIdx > 0) {
                host = authority.substring(0, colonIdx)
                port = authority.substring(colonIdx + 1).toIntOrNull() ?: if (useTls) 443 else 1935
            } else {
                host = authority
                port = if (useTls) 443 else 1935
            }
            if (host.isBlank()) return null

            val lastSlash = pathAndKey.lastIndexOf('/')
            val app: String
            val streamKey: String
            if (lastSlash >= 0) {
                app = pathAndKey.substring(0, lastSlash).trim('/')
                streamKey = pathAndKey.substring(lastSlash + 1)
            } else {
                app = pathAndKey
                streamKey = ""
            }
            if (app.isBlank() || streamKey.isBlank()) return null

            val scheme = if (useTls) "rtmps" else "rtmp"
            val defaultPort = if (useTls) 443 else 1935
            val tcUrl = if (port == defaultPort) {
                "$scheme://$host/$app"
            } else {
                "$scheme://$host:$port/$app"
            }
            return RtmpEndpoint(
                useTls = useTls,
                host = host,
                port = port,
                app = app,
                streamKey = streamKey,
                tcUrl = tcUrl
            )
        }

        /**
         * Parses Annex-B byte stream (00 00 01 or 00 00 00 01 prefixed NALUs)
         * into length-prefixed AVCC NALU sequence for FLV/RTMP.
         */
        fun annexBToAvcc(data: ByteArray, length: Int): ByteArray {
            val out = ByteArrayOutputStream(length + 16)
            var i = 0
            while (i < length) {
                val scLen = startCodeLength(data, i, length)
                if (scLen == 0) {
                    i++
                    continue
                }
                val naluStart = i + scLen
                var next = naluStart
                while (next < length && startCodeLength(data, next, length) == 0) {
                    next++
                }
                val naluLen = next - naluStart
                if (naluLen > 0) {
                    out.write((naluLen ushr 24) and 0xFF)
                    out.write((naluLen ushr 16) and 0xFF)
                    out.write((naluLen ushr 8) and 0xFF)
                    out.write(naluLen and 0xFF)
                    out.write(data, naluStart, naluLen)
                }
                i = next
            }
            // Fallback: if no Annex-B start codes found, assume single raw NALU
            if (out.size() == 0 && length > 0) {
                out.write((length ushr 24) and 0xFF)
                out.write((length ushr 16) and 0xFF)
                out.write((length ushr 8) and 0xFF)
                out.write(length and 0xFF)
                out.write(data, 0, length)
            }
            return out.toByteArray()
        }

        fun extractSpsPpsFromCsd(csd0: ByteArray, csd1: ByteArray?): Pair<ByteArray?, ByteArray?> {
            val nalus = mutableListOf<ByteArray>()
            fun collect(buf: ByteArray?) {
                if (buf == null || buf.isEmpty()) return
                var i = 0
                var found = false
                while (i < buf.size) {
                    val sc = startCodeLength(buf, i, buf.size)
                    if (sc > 0) {
                        found = true
                        val start = i + sc
                        var end = start
                        while (end < buf.size && startCodeLength(buf, end, buf.size) == 0) {
                            end++
                        }
                        if (end > start) {
                            nalus.add(buf.copyOfRange(start, end))
                        }
                        i = end
                    } else {
                        i++
                    }
                }
                if (!found) nalus.add(buf)
            }
            collect(csd0)
            collect(csd1)
            val sps = nalus.firstOrNull { (it[0].toInt() and 0x1F) == 7 }
            val pps = nalus.firstOrNull { (it[0].toInt() and 0x1F) == 8 }
            return sps to pps
        }

        private fun startCodeLength(data: ByteArray, index: Int, limit: Int): Int {
            if (index + 2 >= limit) return 0
            if (data[index] == 0.toByte() && data[index + 1] == 0.toByte()) {
                if (data[index + 2] == 1.toByte()) return 3
                if (index + 3 < limit && data[index + 2] == 0.toByte() && data[index + 3] == 1.toByte()) return 4
            }
            return 0
        }

        fun buildAvcDecoderConfig(sps: ByteArray, pps: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(16 + sps.size + pps.size)
            out.write(0x01) // configurationVersion
            out.write(if (sps.size > 1) sps[1].toInt() else 0x42) // AVCProfileIndication
            out.write(if (sps.size > 2) sps[2].toInt() else 0x00) // profile_compatibility
            out.write(if (sps.size > 3) sps[3].toInt() else 0x1F) // AVCLevelIndication
            out.write(0xFF) // 4-byte lengthSizeMinusOne (3)
            out.write(0xE1) // numOfSequenceParameterSets = 1
            out.write((sps.size ushr 8) and 0xFF)
            out.write(sps.size and 0xFF)
            out.write(sps)
            out.write(0x01) // numOfPictureParameterSets = 1
            out.write((pps.size ushr 8) and 0xFF)
            out.write(pps.size and 0xFF)
            out.write(pps)
            return out.toByteArray()
        }
    }

    private data class QueuedPacket(
        val msgType: Int,
        val csid: Int,
        val timestampMs: Int,
        val streamId: Int,
        val payload: ByteArray
    )

    private val running = AtomicBoolean(false)
    private val connected = AtomicBoolean(false)
    private val queue = ArrayBlockingQueue<QueuedPacket>(180)
    private var workerThread: Thread? = null
    @Volatile private var socket: Socket? = null
    @Volatile private var startTimeMs = 0L

    fun isConnected(): Boolean = connected.get()

    fun start(
        ingestUrl: String,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int
    ): Boolean {
        val endpoint = parseRtmpUrl(ingestUrl)
        if (endpoint == null) {
            onStatusChanged(false, "Invalid RTMP URL or missing stream key")
            return false
        }
        if (running.getAndSet(true)) return true
        startTimeMs = System.currentTimeMillis()
        queue.clear()

        workerThread = Thread({
            runRtmpSession(endpoint, width, height, fps, videoBitrateKbps)
        }, "RtmpPublisherThread").apply { start() }
        return true
    }

    fun sendVideoConfig(sps: ByteArray, pps: ByteArray) {
        if (!connected.get()) return
        val avcConfig = buildAvcDecoderConfig(sps, pps)
        val payload = ByteArray(5 + avcConfig.size)
        payload[0] = 0x17 // Keyframe + AVC
        payload[1] = 0x00 // AVC sequence header
        payload[2] = 0x00
        payload[3] = 0x00
        payload[4] = 0x00
        System.arraycopy(avcConfig, 0, payload, 5, avcConfig.size)
        enqueue(QueuedPacket(MSG_VIDEO, 6, 0, 1, payload))
    }

    fun sendVideoFrame(annexBData: ByteArray, length: Int, isKeyFrame: Boolean, ptsMs: Int) {
        if (!connected.get()) return
        val avcc = annexBToAvcc(annexBData, length)
        val payload = ByteArray(5 + avcc.size)
        payload[0] = if (isKeyFrame) 0x17 else 0x27
        payload[1] = 0x01 // AVC NALU
        payload[2] = 0x00
        payload[3] = 0x00
        payload[4] = 0x00
        System.arraycopy(avcc, 0, payload, 5, avcc.size)
        enqueue(QueuedPacket(MSG_VIDEO, 6, ptsMs.coerceAtLeast(0), 1, payload))
    }

    fun sendAudioConfig(audioSpecificConfig: ByteArray) {
        if (!connected.get()) return
        val payload = ByteArray(2 + audioSpecificConfig.size)
        payload[0] = 0xAF.toByte() // AAC, 44/48kHz, 16-bit, stereo
        payload[1] = 0x00 // AAC sequence header
        System.arraycopy(audioSpecificConfig, 0, payload, 2, audioSpecificConfig.size)
        enqueue(QueuedPacket(MSG_AUDIO, 4, 0, 1, payload))
    }

    fun sendAudioFrame(aacData: ByteArray, length: Int, ptsMs: Int) {
        if (!connected.get()) return
        val payload = ByteArray(2 + length)
        payload[0] = 0xAF.toByte()
        payload[1] = 0x01 // Raw AAC frame
        System.arraycopy(aacData, 0, payload, 2, length)
        enqueue(QueuedPacket(MSG_AUDIO, 4, ptsMs.coerceAtLeast(0), 1, payload))
    }

    private fun enqueue(packet: QueuedPacket) {
        if (!queue.offer(packet)) {
            // Drop oldest packet cleanly to keep encoder & capture real-time
            queue.poll()
            queue.offer(packet)
        }
    }

    fun stop() {
        running.set(false)
        connected.set(false)
        try {
            socket?.close()
        } catch (_: Throwable) {
        }
        try {
            workerThread?.interrupt()
            workerThread?.join(500)
        } catch (_: Throwable) {
        }
        workerThread = null
        socket = null
        queue.clear()
        onStatusChanged(false, "Offline")
    }

    private fun runRtmpSession(
        endpoint: RtmpEndpoint,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int
    ) {
        try {
            onStatusChanged(false, "Connecting to ${endpoint.host}...")
            val s: Socket = if (endpoint.useTls) {
                SSLSocketFactory.getDefault().createSocket().apply {
                    connect(InetSocketAddress(endpoint.host, endpoint.port), 6000)
                }
            } else {
                Socket().apply {
                    connect(InetSocketAddress(endpoint.host, endpoint.port), 6000)
                }
            }
            s.tcpNoDelay = true
            s.soTimeout = 10000
            socket = s

            val input = BufferedInputStream(s.getInputStream())
            val out = DataOutputStream(s.getOutputStream())

            performHandshake(input, out)
            sendSetChunkSize(out, CHUNK_SIZE)

            // 1. connect
            val connectBytes = buildAmfConnect(endpoint)
            writeChunkedMessage(out, csid = 3, timestampMs = 0, msgType = MSG_CMD_AMF0, streamId = 0, data = connectBytes)
            drainControlUntilTxOrTimeout(input, out, txId = 1.0)

            // 2. releaseStream + FCPublish + createStream
            writeChunkedMessage(out, 3, 0, MSG_CMD_AMF0, 0, buildAmfStringCmd("releaseStream", 2.0, endpoint.streamKey))
            writeChunkedMessage(out, 3, 0, MSG_CMD_AMF0, 0, buildAmfStringCmd("FCPublish", 3.0, endpoint.streamKey))
            writeChunkedMessage(out, 3, 0, MSG_CMD_AMF0, 0, buildAmfSimpleCmd("createStream", 4.0))
            drainControlUntilTxOrTimeout(input, out, txId = 4.0)

            // 3. publish on streamId 1
            writeChunkedMessage(out, 8, 0, MSG_CMD_AMF0, 1, buildAmfPublish(endpoint.streamKey))
            drainControlUntilPublishStart(input, out)

            // 4. metadata
            writeChunkedMessage(out, 4, 0, MSG_DATA_AMF0, 1, buildAmfMetadata(width, height, fps, videoBitrateKbps))

            connected.set(true)
            onStatusChanged(true, "LIVE • ${endpoint.host}")

            // Keep socket timeout generous for outgoing bursts
            s.soTimeout = 15000

            while (running.get() && !s.isClosed) {
                val pkt = try {
                    queue.take()
                } catch (_: InterruptedException) {
                    break
                }
                writeChunkedMessage(out, pkt.csid, pkt.timestampMs, pkt.msgType, pkt.streamId, pkt.payload)
                if (queue.isEmpty()) out.flush()
            }
        } catch (e: Throwable) {
            if (running.get()) {
                Log.w(TAG, "RTMP session error: ${e.message}")
                onStatusChanged(false, "Stream Error: ${e.message ?: "Connection closed"}")
            }
        } finally {
            connected.set(false)
            running.set(false)
            try {
                socket?.close()
            } catch (_: Throwable) {
            }
            socket = null
        }
    }

    private fun performHandshake(input: InputStream, out: DataOutputStream) {
        out.writeByte(RTMP_VERSION.toInt())
        val c1 = ByteArray(HANDSHAKE_SIZE)
        Random.nextBytes(c1)
        // timestamp=0, zero=0 at start of C1
        for (i in 0 until 8) c1[i] = 0
        out.write(c1)
        out.flush()

        val s0 = input.read()
        if (s0 < 0) throw EOFException("RTMP S0 missing")
        val s1 = readExact(input, HANDSHAKE_SIZE)
        val s2 = readExact(input, HANDSHAKE_SIZE)
        if (s2.size != HANDSHAKE_SIZE) throw EOFException("Incomplete S2")
        // Send C2 echoing S1
        out.write(s1)
        out.flush()
    }

    private fun sendSetChunkSize(out: DataOutputStream, size: Int) {
        val buf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(size).array()
        writeChunkedMessage(out, 2, 0, MSG_SET_CHUNK_SIZE, 0, buf)
        out.flush()
    }

    private fun writeChunkedMessage(
        out: DataOutputStream,
        csid: Int,
        timestampMs: Int,
        msgType: Int,
        streamId: Int,
        data: ByteArray
    ) {
        val len = data.size
        var offset = 0
        var first = true
        while (offset < len || (first && len == 0)) {
            val chunkLen = (len - offset).coerceAtMost(CHUNK_SIZE)
            if (first) {
                first = false
                // fmt = 0 (12-byte Type 0 header)
                out.writeByte(csid and 0x3F)
                val ts = timestampMs.coerceAtMost(0xFFFFFF)
                out.writeByte((ts ushr 16) and 0xFF)
                out.writeByte((ts ushr 8) and 0xFF)
                out.writeByte(ts and 0xFF)
                out.writeByte((len ushr 16) and 0xFF)
                out.writeByte((len ushr 8) and 0xFF)
                out.writeByte(len and 0xFF)
                out.writeByte(msgType and 0xFF)
                // Stream ID is little-endian in RTMP header
                out.writeByte(streamId and 0xFF)
                out.writeByte((streamId ushr 8) and 0xFF)
                out.writeByte((streamId ushr 16) and 0xFF)
                out.writeByte((streamId ushr 24) and 0xFF)
            } else {
                // fmt = 3 (1-byte continuation header)
                out.writeByte(0xC0 or (csid and 0x3F))
            }
            if (chunkLen > 0) {
                out.write(data, offset, chunkLen)
            }
            offset += chunkLen
            if (len == 0) break
        }
    }

    private fun drainControlUntilTxOrTimeout(input: BufferedInputStream, out: DataOutputStream, txId: Double) {
        // Minimal non-hanging read of handshake/ack window from server
        val prevTimeout = socket?.soTimeout ?: 10000
        socket?.soTimeout = 2500
        var peerChunkSize = 128
        try {
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline && running.get()) {
                val b0 = input.read()
                if (b0 < 0) break
                val fmt = (b0 ushr 6) and 0x03
                var csid = b0 and 0x3F
                if (csid == 0) csid = 64 + input.read()
                else if (csid == 1) csid = 64 + input.read() + 256 * input.read()

                val headerLen = when (fmt) {
                    0 -> 11
                    1 -> 7
                    2 -> 3
                    else -> 0
                }
                val hdr = if (headerLen > 0) readExact(input, headerLen) else ByteArray(0)
                if (fmt == 0 || fmt == 1) {
                    val msgLen = ((hdr[3].toInt() and 0xFF) shl 16) or
                        ((hdr[4].toInt() and 0xFF) shl 8) or
                        (hdr[5].toInt() and 0xFF)
                    val msgType = hdr[6].toInt() and 0xFF
                    val body = readExact(input, msgLen.coerceAtMost(peerChunkSize))
                    // Consume any continuation chunks cleanly if message exceeded chunk size
                    var remaining = msgLen - body.size
                    while (remaining > 0) {
                        val cont = input.read()
                        if (cont < 0) break
                        val step = remaining.coerceAtMost(peerChunkSize)
                        readExact(input, step)
                        remaining -= step
                    }
                    if (msgType == MSG_SET_CHUNK_SIZE && body.size >= 4) {
                        peerChunkSize = ByteBuffer.wrap(body).order(ByteOrder.BIG_ENDIAN).int.coerceIn(128, 65536)
                    } else if (msgType == MSG_WINDOW_ACK_SIZE) {
                        val ack = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(2_500_000).array()
                        writeChunkedMessage(out, 2, 0, MSG_WINDOW_ACK_SIZE, 0, ack)
                        out.flush()
                    } else if (msgType == MSG_CMD_AMF0) {
                        val text = String(body, Charsets.UTF_8)
                        if (text.contains("_error")) {
                            throw IllegalStateException("RTMP server rejected command (tx $txId)")
                        }
                        if (text.contains("_result")) {
                            return
                        }
                    }
                }
            }
        } catch (_: java.net.SocketTimeoutException) {
            // Proceed cleanly if server ACK was delayed past window
        } finally {
            try {
                socket?.soTimeout = prevTimeout
            } catch (_: Throwable) {
            }
        }
    }

    private fun drainControlUntilPublishStart(input: BufferedInputStream, out: DataOutputStream) {
        drainControlUntilTxOrTimeout(input, out, txId = 0.0)
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(buf, read, count - read)
            if (n < 0) throw EOFException("Unexpected EOF reading $count bytes")
            read += n
        }
        return buf
    }

    // --- AMF0 Helpers ---
    private fun writeAmfString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeByte(0x02)
        out.writeShort(bytes.size)
        out.write(bytes)
    }

    private fun writeAmfNumber(out: DataOutputStream, value: Double) {
        out.writeByte(0x00)
        out.writeDouble(value)
    }

    private fun writeAmfBoolean(out: DataOutputStream, value: Boolean) {
        out.writeByte(0x01)
        out.writeByte(if (value) 1 else 0)
    }

    private fun writeAmfPropName(out: DataOutputStream, name: String) {
        val bytes = name.toByteArray(Charsets.UTF_8)
        out.writeShort(bytes.size)
        out.write(bytes)
    }

    private fun writeAmfObjectEnd(out: DataOutputStream) {
        out.writeShort(0)
        out.writeByte(0x09)
    }

    private fun buildAmfConnect(ep: RtmpEndpoint): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        writeAmfString(out, "connect")
        writeAmfNumber(out, 1.0)
        out.writeByte(0x03) // AMF0 Object
        writeAmfPropName(out, "app")
        writeAmfString(out, ep.app)
        writeAmfPropName(out, "type")
        writeAmfString(out, "nonprivate")
        writeAmfPropName(out, "flashVer")
        writeAmfString(out, "FMLE/3.0 (compatible; CaptureStudio)")
        writeAmfPropName(out, "tcUrl")
        writeAmfString(out, ep.tcUrl)
        writeAmfObjectEnd(out)
        out.flush()
        return baos.toByteArray()
    }

    private fun buildAmfSimpleCmd(name: String, txId: Double): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        writeAmfString(out, name)
        writeAmfNumber(out, txId)
        out.writeByte(0x05) // null
        out.flush()
        return baos.toByteArray()
    }

    private fun buildAmfStringCmd(name: String, txId: Double, arg: String): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        writeAmfString(out, name)
        writeAmfNumber(out, txId)
        out.writeByte(0x05) // null
        writeAmfString(out, arg)
        out.flush()
        return baos.toByteArray()
    }

    private fun buildAmfPublish(streamKey: String): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        writeAmfString(out, "publish")
        writeAmfNumber(out, 0.0)
        out.writeByte(0x05) // null
        writeAmfString(out, streamKey)
        writeAmfString(out, "live")
        out.flush()
        return baos.toByteArray()
    }

    private fun buildAmfMetadata(width: Int, height: Int, fps: Int, videoBitrateKbps: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        writeAmfString(out, "@setDataFrame")
        writeAmfString(out, "onMetaData")
        out.writeByte(0x08) // ECMA Array
        out.writeInt(9)
        writeAmfPropName(out, "width")
        writeAmfNumber(out, width.toDouble())
        writeAmfPropName(out, "height")
        writeAmfNumber(out, height.toDouble())
        writeAmfPropName(out, "videodatarate")
        writeAmfNumber(out, videoBitrateKbps.toDouble())
        writeAmfPropName(out, "framerate")
        writeAmfNumber(out, fps.toDouble())
        writeAmfPropName(out, "videocodecid")
        writeAmfNumber(out, 7.0) // AVC/H.264
        writeAmfPropName(out, "audiodatarate")
        writeAmfNumber(out, 128.0)
        writeAmfPropName(out, "audiosamplerate")
        writeAmfNumber(out, 48000.0)
        writeAmfPropName(out, "audiosamplesize")
        writeAmfNumber(out, 16.0)
        writeAmfPropName(out, "stereo")
        writeAmfBoolean(out, true)
        writeAmfObjectEnd(out)
        out.flush()
        return baos.toByteArray()
    }
}
