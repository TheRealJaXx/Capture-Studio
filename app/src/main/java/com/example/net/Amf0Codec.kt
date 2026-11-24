package com.example.net

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin AMF0 encoder/decoder for RTMP command and metadata messages.
 */
object Amf0Codec {
    const val MARKER_NUMBER: Int = 0x00
    const val MARKER_BOOLEAN: Int = 0x01
    const val MARKER_STRING: Int = 0x02
    const val MARKER_OBJECT: Int = 0x03
    const val MARKER_NULL: Int = 0x05
    const val MARKER_UNDEFINED: Int = 0x06
    const val MARKER_ECMA_ARRAY: Int = 0x08
    const val MARKER_OBJECT_END: Int = 0x09

    fun writeNumber(out: ByteArrayOutputStream, value: Double) {
        out.write(MARKER_NUMBER)
        val bits = java.lang.Double.doubleToRawLongBits(value)
        for (shift in 56 downTo 0 step 8) {
            out.write(((bits ushr shift) and 0xFF).toInt())
        }
    }

    fun writeBoolean(out: ByteArrayOutputStream, value: Boolean) {
        out.write(MARKER_BOOLEAN)
        out.write(if (value) 1 else 0)
    }

    fun writeString(out: ByteArrayOutputStream, value: String) {
        out.write(MARKER_STRING)
        writeUtf8Short(out, value)
    }

    fun writeNull(out: ByteArrayOutputStream) {
        out.write(MARKER_NULL)
    }

    fun writeObject(out: ByteArrayOutputStream, properties: Map<String, Any?>) {
        out.write(MARKER_OBJECT)
        for ((key, v) in properties) {
            writeUtf8Short(out, key)
            writeValue(out, v)
        }
        writeObjectEnd(out)
    }

    fun writeEcmaArray(out: ByteArrayOutputStream, properties: Map<String, Any?>) {
        out.write(MARKER_ECMA_ARRAY)
        val count = properties.size
        out.write((count ushr 24) and 0xFF)
        out.write((count ushr 16) and 0xFF)
        out.write((count ushr 8) and 0xFF)
        out.write(count and 0xFF)
        for ((key, v) in properties) {
            writeUtf8Short(out, key)
            writeValue(out, v)
        }
        writeObjectEnd(out)
    }

    fun writeObjectEnd(out: ByteArrayOutputStream) {
        out.write(0x00)
        out.write(0x00)
        out.write(MARKER_OBJECT_END)
    }

    fun writeValue(out: ByteArrayOutputStream, value: Any?) {
        when (value) {
            null -> writeNull(out)
            is Boolean -> writeBoolean(out, value)
            is Number -> writeNumber(out, value.toDouble())
            is String -> writeString(out, value)
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                writeObject(out, value as Map<String, Any?>)
            }
            else -> writeString(out, value.toString())
        }
    }

    private fun writeUtf8Short(out: ByteArrayOutputStream, str: String) {
        val bytes = str.toByteArray(Charsets.UTF_8)
        val len = bytes.size.coerceAtMost(65535)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
        out.write(bytes, 0, len)
    }

    fun readAllValues(data: ByteArray): List<Any?> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val list = mutableListOf<Any?>()
        while (buf.hasRemaining()) {
            list.add(readValue(buf))
        }
        return list
    }

    private fun readValue(buf: ByteBuffer): Any? {
        if (!buf.hasRemaining()) return null
        return when (buf.get().toInt() and 0xFF) {
            MARKER_NUMBER -> {
                if (buf.remaining() < 8) return null
                buf.double
            }
            MARKER_BOOLEAN -> {
                if (!buf.hasRemaining()) return false
                buf.get().toInt() != 0
            }
            MARKER_STRING -> readUtf8Short(buf)
            MARKER_OBJECT -> readObject(buf)
            MARKER_NULL, MARKER_UNDEFINED -> null
            MARKER_ECMA_ARRAY -> {
                if (buf.remaining() >= 4) {
                    buf.int // skip associative count hint
                }
                readObject(buf)
            }
            else -> null
        }
    }

    private fun readUtf8Short(buf: ByteBuffer): String {
        if (buf.remaining() < 2) return ""
        val len = buf.short.toInt() and 0xFFFF
        val safeLen = len.coerceAtMost(buf.remaining())
        val bytes = ByteArray(safeLen)
        buf.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readObject(buf: ByteBuffer): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        while (buf.remaining() >= 3) {
            buf.mark()
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt() and 0xFF
            if (b0 == 0 && b1 == 0 && b2 == MARKER_OBJECT_END) {
                break
            }
            buf.reset()
            val key = readUtf8Short(buf)
            val value = readValue(buf)
            map[key] = value
        }
        return map
    }
}
