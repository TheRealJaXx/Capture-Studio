package com.example.net

/**
 * Parses and validates RTMP / RTMPS ingest URLs paired with a stream key.
 */
object RtmpUrlParser {

    data class ParsedRtmpUrl(
        val isTls: Boolean,
        val host: String,
        val port: Int,
        val app: String,
        val tcUrl: String,
        val streamKey: String,
        val redactedFullUrl: String
    )

    fun parse(serverUrl: String, streamKey: String): Result<ParsedRtmpUrl> {
        val cleanUrl = serverUrl.trim()
        val cleanKey = streamKey.trim()

        if (cleanUrl.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server ingest URL cannot be empty."))
        }
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your Stream Key before going live."))
        }

        val lower = cleanUrl.lowercase()
        val isTls: Boolean
        val withoutScheme: String
        when {
            lower.startsWith("rtmps://") -> {
                isTls = true
                withoutScheme = cleanUrl.substring(8)
            }
            lower.startsWith("rtmp://") -> {
                isTls = false
                withoutScheme = cleanUrl.substring(7)
            }
            else -> {
                return Result.failure(IllegalArgumentException("Server URL must start with rtmp:// or rtmps://"))
            }
        }

        val slashIndex = withoutScheme.indexOf('/')
        val hostPortPart = if (slashIndex >= 0) withoutScheme.substring(0, slashIndex) else withoutScheme
        val rawAppPart = if (slashIndex >= 0) withoutScheme.substring(slashIndex + 1) else ""

        if (hostPortPart.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid RTMP host in server URL."))
        }

        val colonIndex = hostPortPart.lastIndexOf(':')
        val host: String
        val port: Int
        if (colonIndex > 0) {
            host = hostPortPart.substring(0, colonIndex).trim()
            val portStr = hostPortPart.substring(colonIndex + 1).trim()
            val parsedPort = portStr.toIntOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid RTMP port: $portStr"))
            if (parsedPort !in 1..65535) {
                return Result.failure(IllegalArgumentException("RTMP port out of range: $parsedPort"))
            }
            port = parsedPort
        } else {
            host = hostPortPart.trim()
            port = if (isTls) 443 else 1935
        }

        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("RTMP server hostname is missing."))
        }

        // Preserve query parameters (e.g. ?backup=1) while trimming extra trailing slashes
        val trimmedApp = rawAppPart.trim('/')
        val app = trimmedApp.ifEmpty { "live" }
        val scheme = if (isTls) "rtmps" else "rtmp"
        val defaultPort = if (isTls) 443 else 1935
        val portSuffix = if (port == defaultPort) "" else ":$port"
        val tcUrl = "$scheme://$host$portSuffix/$app"

        val maskedKey = maskStreamKey(cleanKey)
        val redacted = "$tcUrl/$maskedKey"

        return Result.success(
            ParsedRtmpUrl(
                isTls = isTls,
                host = host,
                port = port,
                app = app,
                tcUrl = tcUrl,
                streamKey = cleanKey,
                redactedFullUrl = redacted
            )
        )
    }

    fun maskStreamKey(key: String): String {
        val trimmed = key.trim()
        if (trimmed.length <= 6) return "••••••"
        return "${trimmed.take(3)}••••${trimmed.takeLast(3)}"
    }
}
