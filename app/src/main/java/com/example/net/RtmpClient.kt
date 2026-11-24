package com.example.net

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Pure Kotlin RTMP 1.0 / RTMPS client for publishing H.264 + AAC live streams to
 * YouTube Live, Twitch, Kick, Facebook Live, Restream, and Custom RTMP ingest endpoints.
 */
class RtmpClient {

    companion object {
        private const val TAG = "RtmpClient"
        private const val HANDSHAKE_SIZE = 1536
        private const val DEFAULT_SEND_CHUNK_SIZE = 4096

        private const val MSG_SET_CHUNK_SIZE = 1
        private const val MSG_ABORT = 2
        private const val MSG_ACK = 3
        private const val MSG_USER_CONTROL = 4
        private const val MSG_WINDOW_ACK_SIZE = 5
        private const val MSG_SET_PEER_BANDWIDTH = 6
        private const val MSG_AUDIO = 8
        private const val MSG_VIDEO = 9
        private const val MSG_AMF0_DATA = 18
        private const val MSG_AMF0_COMMAND = 20

        private const val CSID_PROTOCOL = 2
        private const val CSID_COMMAND = 3
        private const val CSID_AUDIO = 4
        private const val CSID_VIDEO = 6
        private const val CSID_DATA = 8
    }

    private data class IncomingChunkState(
        var timestamp: Int = 0,
        var timestampDelta: Int = 0,
        var msgLength: Int = 0,
        var msgTypeId: Int = 0,
        var streamId: Int = 0,
        var buffer: ByteArrayOutputStream = ByteArrayOutputStream()
    )

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var readerThread: Thread? = null

    private val isConnected = AtomicBoolean(false)
    private val writeLock = Any()

    private var serverRecvChunkSize = 128
    private var windowAckSize = 2_500_000
    private val totalBytesReceived = AtomicLong(0)
    private var nextAckThreshold = 2_500_000L

    private val bytesSentWindow = AtomicLong(0)
    private var publishedStreamId = 1

    private val pendingResults = ConcurrentHashMap<Int, CountDownLatch>()
    private val resultPayloads = ConcurrentHashMap<Int, List<Any?>>()

    @Volatile
    private var publishLatch: CountDownLatch? = null

    @Volatile
    private var publishError: String? = null

    @Volatile
    var onDisconnected: ((String?) -> Unit)? = null

    fun connectAndPublish(parsed: RtmpUrlParser.ParsedRtmpUrl): Result<Unit> {
        disconnect()
        publishError = null

        return try {
            val rawSocket = createConnectedSocket(parsed)
            socket = rawSocket
            rawSocket.soTimeout = 12_000
            rawSocket.tcpNoDelay = true

            val bis = BufferedInputStream(rawSocket.getInputStream(), 16384)
            val bos = BufferedOutputStream(rawSocket.getOutputStream(), 32768)
            input = bis
            output = bos

            performHandshake(bis, bos)

            isConnected.set(true)
            rawSocket.soTimeout = 0
            startReaderLoop(bis)

            // 1. Set our outgoing chunk size to 4096 bytes for efficient HD video streaming
            sendSetChunkSize(DEFAULT_SEND_CHUNK_SIZE)
            sendWindowAckSize(2_500_000)

            // 2. RTMP connect(app, tcUrl) -> await _result (txn 1)
            val connectLatch = CountDownLatch(1)
            pendingResults[1] = connectLatch
            sendConnectCommand(parsed)
            if (!connectLatch.await(10, TimeUnit.SECONDS)) {
                throw IllegalStateException("RTMP connect timed out waiting for ${parsed.host}")
            }
            val connectResp = resultPayloads.remove(1)
            if (connectResp?.firstOrNull() == "_error") {
                throw IllegalStateException(extractErrorDescription(connectResp) ?: "RTMP connect rejected by server")
            }

            // 3. Standard Flash/YouTube publish preamble
            sendReleaseStream(parsed.streamKey)
            sendFcPublish(parsed.streamKey)

            // 4. createStream -> await _result (txn 4) returning streamId
            val createLatch = CountDownLatch(1)
            pendingResults[4] = createLatch
            sendCreateStream()
            if (!createLatch.await(8, TimeUnit.SECONDS)) {
                throw IllegalStateException("RTMP createStream timed out")
            }
            val createResp = resultPayloads.remove(4)
            if (createResp?.firstOrNull() == "_error") {
                throw IllegalStateException(extractErrorDescription(createResp) ?: "createStream failed")
            }
            val serverStreamId = (createResp?.getOrNull(3) as? Number)?.toInt() ?: 1
            publishedStreamId = serverStreamId.coerceAtLeast(1)

            // 5. publish(streamKey, "live") -> await onStatus NetStream.Publish.Start
            val pLatch = CountDownLatch(1)
            publishLatch = pLatch
            sendPublishCommand(parsed.streamKey, publishedStreamId)
            if (!pLatch.await(10, TimeUnit.SECONDS)) {
                throw IllegalStateException("Timed out waiting for stream key authorization from ${parsed.host}")
            }
            publishError?.let { err ->
                throw IllegalStateException(err)
            }

            Log.i(TAG, "RTMP publishing active on ${parsed.redactedFullUrl} (streamId=$publishedStreamId)")
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "RTMP connect/publish failed: ${t.message}", t)
            disconnect()
            Result.failure(t)
        }
    }

    private fun createConnectedSocket(parsed: RtmpUrlParser.ParsedRtmpUrl): Socket {
        val addr = InetSocketAddress(parsed.host, parsed.port)
        return if (parsed.isTls) {
            val baseSocket = Socket()
            baseSocket.connect(addr, 10_000)
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = sslFactory.createSocket(baseSocket, parsed.host, parsed.port, true) as SSLSocket
            try {
                val params = sslSocket.sslParameters
                params.serverNames = listOf(SNIHostName(parsed.host))
                sslSocket.sslParameters = params
            } catch (_: Throwable) {
            }
            sslSocket.startHandshake()
            sslSocket
        } else {
            Socket().apply {
                connect(addr, 10_000)
            }
        }
    }

    private fun performHandshake(bis: InputStream, bos: OutputStream) {
        val random = Random()
        val c1 = ByteArray(HANDSHAKE_SIZE)
        random.nextBytes(c1)
        // Bytes 0..3 = timestamp (0), bytes 4..7 = zero
        for (i in 0 until 8) c1[i] = 0

        bos.write(0x03) // C0: RTMP version 3
        bos.write(c1)
        bos.flush()

        val s0 = bis.read()
        if (s0 != 0x03) {
            throw IllegalStateException("Unsupported RTMP server version: $s0")
        }
        val s1 = readExact(bis, HANDSHAKE_SIZE)

        // Send C2 echoing S1
        bos.write(s1)
        bos.flush()

        // Drain S2 (1536 bytes)
        readExact(bis, HANDSHAKE_SIZE)
    }

    private fun startReaderLoop(bis: InputStream) {
        val chunkStates = HashMap<Int, IncomingChunkState>()
        readerThread = Thread({
            try {
                while (isConnected.get()) {
                    val b0 = bis.read()
                    if (b0 < 0) break
                    var bytesRead = 1L

                    val fmt = (b0 ushr 6) and 0x03
                    var csid = b0 and 0x3F
                    if (csid == 0) {
                        val b1 = bis.read()
                        if (b1 < 0) break
                        csid = b1 + 64
                        bytesRead += 1
                    } else if (csid == 1) {
                        val b1 = bis.read()
                        val b2 = bis.read()
                        if (b1 < 0 || b2 < 0) break
                        csid = (b2 * 256) + b1 + 64
                        bytesRead += 2
                    }

                    val state = chunkStates.getOrPut(csid) { IncomingChunkState() }
                    var timestamp = state.timestamp

                    when (fmt) {
                        0 -> {
                            val hdr = readExact(bis, 11)
                            bytesRead += 11
                            timestamp = ((hdr[0].toInt() and 0xFF) shl 16) or
                                ((hdr[1].toInt() and 0xFF) shl 8) or
                                (hdr[2].toInt() and 0xFF)
                            state.msgLength = ((hdr[3].toInt() and 0xFF) shl 16) or
                                ((hdr[4].toInt() and 0xFF) shl 8) or
                                (hdr[5].toInt() and 0xFF)
                            state.msgTypeId = hdr[6].toInt() and 0xFF
                            state.streamId = (hdr[7].toInt() and 0xFF) or
                                ((hdr[8].toInt() and 0xFF) shl 8) or
                                ((hdr[9].toInt() and 0xFF) shl 16) or
                                ((hdr[10].toInt() and 0xFF) shl 24)
                            if (timestamp == 0xFFFFFF) {
                                val ext = readExact(bis, 4)
                                bytesRead += 4
                                timestamp = readInt32BE(ext)
                            }
                            state.timestamp = timestamp
                            state.timestampDelta = 0
                        }
                        1 -> {
                            val hdr = readExact(bis, 7)
                            bytesRead += 7
                            var delta = ((hdr[0].toInt() and 0xFF) shl 16) or
                                ((hdr[1].toInt() and 0xFF) shl 8) or
                                (hdr[2].toInt() and 0xFF)
                            state.msgLength = ((hdr[3].toInt() and 0xFF) shl 16) or
                                ((hdr[4].toInt() and 0xFF) shl 8) or
                                (hdr[5].toInt() and 0xFF)
                            state.msgTypeId = hdr[6].toInt() and 0xFF
                            if (delta == 0xFFFFFF) {
                                val ext = readExact(bis, 4)
                                bytesRead += 4
                                delta = readInt32BE(ext)
                            }
                            state.timestampDelta = delta
                            state.timestamp += delta
                        }
                        2 -> {
                            val hdr = readExact(bis, 3)
                            bytesRead += 3
                            var delta = ((hdr[0].toInt() and 0xFF) shl 16) or
                                ((hdr[1].toInt() and 0xFF) shl 8) or
                                (hdr[2].toInt() and 0xFF)
                            if (delta == 0xFFFFFF) {
                                val ext = readExact(bis, 4)
                                bytesRead += 4
                                delta = readInt32BE(ext)
                            }
                            state.timestampDelta = delta
                            state.timestamp += delta
                        }
                        3 -> {
                            if (state.buffer.size() == 0 && state.timestampDelta > 0) {
                                state.timestamp += state.timestampDelta
                            }
                        }
                    }

                    val remaining = (state.msgLength - state.buffer.size()).coerceAtLeast(0)
                    val toRead = remaining.coerceAtMost(serverRecvChunkSize)
                    if (toRead > 0) {
                        val chunkData = readExact(bis, toRead)
                        bytesRead += toRead
                        state.buffer.write(chunkData)
                    }

                    val total = totalBytesReceived.addAndGet(bytesRead)
                    if (windowAckSize > 0 && total >= nextAckThreshold) {
                        nextAckThreshold = total + windowAckSize
                        sendAck((total and 0xFFFFFFFFL).toInt())
                    }

                    if (state.buffer.size() >= state.msgLength) {
                        val fullMsg = state.buffer.toByteArray()
                        state.buffer.reset()
                        handleServerMessage(state.msgTypeId, fullMsg)
                    }
                }
            } catch (t: Throwable) {
                if (isConnected.get()) {
                    Log.w(TAG, "RTMP reader closed: ${t.message}")
                    onDisconnected?.invoke(t.message)
                }
            }
        }, "RtmpReaderThread").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleServerMessage(msgTypeId: Int, payload: ByteArray) {
        when (msgTypeId) {
            MSG_SET_CHUNK_SIZE -> {
                if (payload.size >= 4) {
                    val newSize = readInt32BE(payload) and 0x7FFFFFFF
                    if (newSize in 128..65536) {
                        serverRecvChunkSize = newSize
                    }
                }
            }
            MSG_WINDOW_ACK_SIZE -> {
                if (payload.size >= 4) {
                    windowAckSize = readInt32BE(payload).coerceAtLeast(1024)
                    nextAckThreshold = totalBytesReceived.get() + windowAckSize
                }
            }
            MSG_SET_PEER_BANDWIDTH -> {
                if (payload.size >= 4) {
                    sendWindowAckSize(readInt32BE(payload).coerceAtLeast(250_000))
                }
            }
            MSG_USER_CONTROL -> {
                if (payload.size >= 6) {
                    val eventType = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
                    if (eventType == 6) {
                        // PingRequest -> reply with PingResponse (eventType = 7) + 4-byte timestamp
                        val reply = payload.copyOfRange(0, 6)
                        reply[0] = 0
                        reply[1] = 7
                        writeChunk(CSID_PROTOCOL, 0, MSG_USER_CONTROL, 0, reply)
                    }
                }
            }
            MSG_AMF0_COMMAND -> {
                val values = Amf0Codec.readAllValues(payload)
                val cmd = values.firstOrNull() as? String ?: return
                val txn = (values.getOrNull(1) as? Number)?.toInt() ?: 0
                when (cmd) {
                    "_result", "_error" -> {
                        if (txn > 0) {
                            resultPayloads[txn] = values
                            pendingResults.remove(txn)?.countDown()
                        }
                    }
                    "onStatus" -> {
                        @Suppress("UNCHECKED_CAST")
                        val info = values.getOrNull(3) as? Map<String, Any?>
                        val code = info?.get("code")?.toString() ?: ""
                        val desc = info?.get("description")?.toString() ?: ""
                        val level = info?.get("level")?.toString() ?: ""
                        Log.i(TAG, "RTMP onStatus: level=$level code=$code desc=$desc")

                        if (code == "NetStream.Publish.Start") {
                            publishError = null
                            publishLatch?.countDown()
                        } else if (level == "error" || code.contains("Failed") || code.contains("BadName") || code.contains("Rejected")) {
                            publishError = desc.ifBlank { code.ifBlank { "Stream publish rejected by server" } }
                            publishLatch?.countDown()
                        }
                    }
                }
            }
        }
    }

    private fun extractErrorDescription(values: List<Any?>): String? {
        for (v in values) {
            if (v is Map<*, *>) {
                val desc = v["description"]?.toString()
                val code = v["code"]?.toString()
                if (!desc.isNullOrBlank()) return desc
                if (!code.isNullOrBlank()) return code
            }
        }
        return null
    }

    private fun sendSetChunkSize(chunkSize: Int) {
        val payload = byteArrayOf(
            ((chunkSize ushr 24) and 0xFF).toByte(),
            ((chunkSize ushr 16) and 0xFF).toByte(),
            ((chunkSize ushr 8) and 0xFF).toByte(),
            (chunkSize and 0xFF).toByte()
        )
        writeChunk(CSID_PROTOCOL, 0, MSG_SET_CHUNK_SIZE, 0, payload)
    }

    private fun sendWindowAckSize(size: Int) {
        val payload = byteArrayOf(
            ((size ushr 24) and 0xFF).toByte(),
            ((size ushr 16) and 0xFF).toByte(),
            ((size ushr 8) and 0xFF).toByte(),
            (size and 0xFF).toByte()
        )
        writeChunk(CSID_PROTOCOL, 0, MSG_WINDOW_ACK_SIZE, 0, payload)
    }

    private fun sendAck(seqBytes: Int) {
        val payload = byteArrayOf(
            ((seqBytes ushr 24) and 0xFF).toByte(),
            ((seqBytes ushr 16) and 0xFF).toByte(),
            ((seqBytes ushr 8) and 0xFF).toByte(),
            (seqBytes and 0xFF).toByte()
        )
        writeChunk(CSID_PROTOCOL, 0, MSG_ACK, 0, payload)
    }

    private fun sendConnectCommand(parsed: RtmpUrlParser.ParsedRtmpUrl) {
        val out = ByteArrayOutputStream(256)
        Amf0Codec.writeString(out, "connect")
        Amf0Codec.writeNumber(out, 1.0)
        Amf0Codec.writeObject(
            out,
            linkedMapOf(
                "app" to parsed.app,
                "flashVer" to "FMLE/3.0 (compatible; CaptureStudio/1.0)",
                "tcUrl" to parsed.tcUrl,
                "fpad" to false,
                "capabilities" to 15.0,
                "audioCodecs" to 3191.0,
                "videoCodecs" to 252.0,
                "videoFunction" to 1.0,
                "type" to "nonprivate"
            )
        )
        writeChunk(CSID_COMMAND, 0, MSG_AMF0_COMMAND, 0, out.toByteArray())
    }

    private fun sendReleaseStream(streamKey: String) {
        val out = ByteArrayOutputStream(96)
        Amf0Codec.writeString(out, "releaseStream")
        Amf0Codec.writeNumber(out, 2.0)
        Amf0Codec.writeNull(out)
        Amf0Codec.writeString(out, streamKey)
        writeChunk(CSID_COMMAND, 0, MSG_AMF0_COMMAND, 0, out.toByteArray())
    }

    private fun sendFcPublish(streamKey: String) {
        val out = ByteArrayOutputStream(96)
        Amf0Codec.writeString(out, "FCPublish")
        Amf0Codec.writeNumber(out, 3.0)
        Amf0Codec.writeNull(out)
        Amf0Codec.writeString(out, streamKey)
        writeChunk(CSID_COMMAND, 0, MSG_AMF0_COMMAND, 0, out.toByteArray())
    }

    private fun sendCreateStream() {
        val out = ByteArrayOutputStream(48)
        Amf0Codec.writeString(out, "createStream")
        Amf0Codec.writeNumber(out, 4.0)
        Amf0Codec.writeNull(out)
        writeChunk(CSID_COMMAND, 0, MSG_AMF0_COMMAND, 0, out.toByteArray())
    }

    private fun sendPublishCommand(streamKey: String, streamId: Int) {
        val out = ByteArrayOutputStream(128)
        Amf0Codec.writeString(out, "publish")
        Amf0Codec.writeNumber(out, 5.0)
        Amf0Codec.writeNull(out)
        Amf0Codec.writeString(out, streamKey)
        Amf0Codec.writeString(out, "live")
        writeChunk(CSID_DATA, 0, MSG_AMF0_COMMAND, streamId, out.toByteArray())
    }

    fun sendMetaData(metaPayload: ByteArray) {
        if (!isConnected.get()) return
        writeChunk(CSID_DATA, 0, MSG_AMF0_DATA, publishedStreamId, metaPayload)
    }

    fun sendVideoPacket(flvPayload: ByteArray, timestampMs: Int) {
        if (!isConnected.get()) return
        writeChunk(CSID_VIDEO, timestampMs.coerceAtLeast(0), MSG_VIDEO, publishedStreamId, flvPayload)
    }

    fun sendAudioPacket(flvPayload: ByteArray, timestampMs: Int) {
        if (!isConnected.get()) return
        writeChunk(CSID_AUDIO, timestampMs.coerceAtLeast(0), MSG_AUDIO, publishedStreamId, flvPayload)
    }

    fun drainBytesSent(): Long = bytesSentWindow.getAndSet(0L)

    private fun writeChunk(
        csid: Int,
        timestampMs: Int,
        msgTypeId: Int,
        streamId: Int,
        payload: ByteArray
    ) {
        val out = output ?: return
        val hasExtendedTs = timestampMs >= 0xFFFFFF
        val ts24 = if (hasExtendedTs) 0xFFFFFF else timestampMs
        val len = payload.size

        synchronized(writeLock) {
            if (!isConnected.get()) return
            try {
                var offset = 0
                var writtenBytes = 0L
                while (offset < len || (len == 0 && offset == 0)) {
                    val toWrite = (len - offset).coerceAtMost(DEFAULT_SEND_CHUNK_SIZE)
                    if (offset == 0) {
                        // FMT 0 header (1-byte Basic Header + 11-byte Message Header + optional 4-byte extended TS)
                        out.write(csid and 0x3F)
                        out.write((ts24 ushr 16) and 0xFF)
                        out.write((ts24 ushr 8) and 0xFF)
                        out.write(ts24 and 0xFF)
                        out.write((len ushr 16) and 0xFF)
                        out.write((len ushr 8) and 0xFF)
                        out.write(len and 0xFF)
                        out.write(msgTypeId and 0xFF)
                        // Message Stream ID is Little-Endian in RTMP 1.0!
                        out.write(streamId and 0xFF)
                        out.write((streamId ushr 8) and 0xFF)
                        out.write((streamId ushr 16) and 0xFF)
                        out.write((streamId ushr 24) and 0xFF)
                        writtenBytes += 12
                        if (hasExtendedTs) {
                            writeInt32BE(out, timestampMs)
                            writtenBytes += 4
                        }
                    } else {
                        // FMT 3 continuation chunk header
                        out.write(0xC0 or (csid and 0x3F))
                        writtenBytes += 1
                        if (hasExtendedTs) {
                            writeInt32BE(out, timestampMs)
                            writtenBytes += 4
                        }
                    }

                    if (toWrite > 0) {
                        out.write(payload, offset, toWrite)
                        writtenBytes += toWrite
                    }
                    offset += toWrite
                    if (len == 0) break
                }
                out.flush()
                bytesSentWindow.addAndGet(writtenBytes)
            } catch (t: Throwable) {
                if (isConnected.getAndSet(false)) {
                    Log.w(TAG, "RTMP socket write error: ${t.message}")
                    onDisconnected?.invoke(t.message)
                }
            }
        }
    }

    fun disconnect() {
        val wasConnected = isConnected.getAndSet(false)
        if (wasConnected) {
            try {
                val out = ByteArrayOutputStream(64)
                Amf0Codec.writeString(out, "deleteStream")
                Amf0Codec.writeNumber(out, 6.0)
                Amf0Codec.writeNull(out)
                Amf0Codec.writeNumber(out, publishedStreamId.toDouble())
                output?.let { stream ->
                    synchronized(writeLock) {
                        val data = out.toByteArray()
                        stream.write(CSID_COMMAND)
                        stream.write(0); stream.write(0); stream.write(0)
                        stream.write((data.size ushr 16) and 0xFF)
                        stream.write((data.size ushr 8) and 0xFF)
                        stream.write(data.size and 0xFF)
                        stream.write(MSG_AMF0_COMMAND)
                        stream.write(0); stream.write(0); stream.write(0); stream.write(0)
                        stream.write(data)
                        stream.flush()
                    }
                }
            } catch (_: Throwable) {
            }
        }

        pendingResults.values.forEach { it.countDown() }
        pendingResults.clear()
        resultPayloads.clear()
        publishLatch?.countDown()
        publishLatch = null

        try {
            socket?.close()
        } catch (_: Throwable) {
        }
        socket = null
        input = null
        output = null

        readerThread?.interrupt()
        readerThread = null
    }

    private fun readExact(stream: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = stream.read(buf, offset, count - offset)
            if (n < 0) throw EOFException("Unexpected end of RTMP stream")
            offset += n
        }
        return buf
    }

    private fun readInt32BE(b: ByteArray): Int =
        ((b[0].toInt() and 0xFF) shl 24) or
            ((b[1].toInt() and 0xFF) shl 16) or
            ((b[2].toInt() and 0xFF) shl 8) or
            (b[3].toInt() and 0xFF)

    private fun writeInt32BE(out: OutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
