package com.example.net

/**
 * Supported live streaming sites with their official RTMP / RTMPS ingest addresses
 * and stream key guidance.
 */
enum class StreamingPlatform(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val defaultServerUrl: String,
    val encryptedServerUrl: String,
    val backupServerUrl: String?,
    val keyHint: String,
    val setupHint: String,
    val accentHex: Long
) {
    YOUTUBE(
        id = "youtube",
        displayName = "YouTube Live",
        shortLabel = "YOUTUBE",
        defaultServerUrl = "rtmp://a.rtmp.youtube.com/live2",
        encryptedServerUrl = "rtmps://a.rtmps.youtube.com/live2",
        backupServerUrl = "rtmp://b.rtmp.youtube.com/live2?backup=1",
        keyHint = "xxxx-xxxx-xxxx-xxxx-xxxx",
        setupHint = "YouTube Studio → Go Live → Stream Key",
        accentHex = 0xFFFF0000
    ),
    TWITCH(
        id = "twitch",
        displayName = "Twitch",
        shortLabel = "TWITCH",
        defaultServerUrl = "rtmp://live.twitch.tv/app",
        encryptedServerUrl = "rtmps://live.twitch.tv:443/app",
        backupServerUrl = null,
        keyHint = "live_123456789_xxxxxxxxxx",
        setupHint = "Twitch Creator Dashboard → Settings → Stream",
        accentHex = 0xFF9146FF
    ),
    KICK(
        id = "kick",
        displayName = "Kick",
        shortLabel = "KICK",
        defaultServerUrl = "rtmps://fa723fc1b171.global-contribute.live-video.net/app",
        encryptedServerUrl = "rtmps://fa723fc1b171.global-contribute.live-video.net/app",
        backupServerUrl = null,
        keyHint = "sk_us-west_xxxxxxxxxx",
        setupHint = "Kick Creator Dashboard → Settings → Stream Key",
        accentHex = 0xFF22C55E
    ),
    FACEBOOK(
        id = "facebook",
        displayName = "Facebook Live",
        shortLabel = "FACEBOOK",
        defaultServerUrl = "rtmps://live-api-s.facebook.com:443/rtmp/",
        encryptedServerUrl = "rtmps://live-api-s.facebook.com:443/rtmp/",
        backupServerUrl = null,
        keyHint = "FB-1234567890-0-AbCdEf...",
        setupHint = "Meta Live Producer → Stream Setup → Stream Key",
        accentHex = 0xFF1877F2
    ),
    TIKTOK(
        id = "tiktok",
        displayName = "TikTok Live",
        shortLabel = "TIKTOK",
        defaultServerUrl = "rtmp://push.tiktokv.com/live/",
        encryptedServerUrl = "rtmps://push.tiktokv.com/live/",
        backupServerUrl = null,
        keyHint = "stream-xxxxxxxxxx",
        setupHint = "TikTok LIVE Producer → Copy Server URL & Stream Key",
        accentHex = 0xFFFE2C55
    ),
    INSTAGRAM(
        id = "instagram",
        displayName = "Instagram Live",
        shortLabel = "INSTAGRAM",
        defaultServerUrl = "rtmps://live-upload.instagram.com:443/rtmp/",
        encryptedServerUrl = "rtmps://live-upload.instagram.com:443/rtmp/",
        backupServerUrl = null,
        keyHint = "IG-xxxxxxxxxx",
        setupHint = "Instagram Live Producer → Stream URL & Key",
        accentHex = 0xFFE4405F
    ),
    RESTREAM(
        id = "restream",
        displayName = "Restream.io",
        shortLabel = "RESTREAM",
        defaultServerUrl = "rtmp://live.restream.io/live",
        encryptedServerUrl = "rtmps://live.restream.io/live",
        backupServerUrl = null,
        keyHint = "re_xxxxxxxxxx",
        setupHint = "Restream Dashboard → Channels → RTMP Settings",
        accentHex = 0xFF2563EB
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom RTMP",
        shortLabel = "RTMP",
        defaultServerUrl = "",
        encryptedServerUrl = "",
        backupServerUrl = null,
        keyHint = "your-stream-key",
        setupHint = "Enter any custom RTMP or RTMPS ingest server & stream key",
        accentHex = 0xFF64748B
    );

    companion object {
        fun fromId(id: String?): StreamingPlatform =
            values().firstOrNull { it.id == id } ?: YOUTUBE
    }
}

enum class StreamPreset(
    val id: String,
    val label: String,
    val shortLabel: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int
) {
    P480_1500("480p", "480p SD • 1.5 Mbps", "480p", 854, 480, 30, 1_500_000, 128_000),
    P720_2500("720p_std", "720p • 2.5 Mbps", "720p", 1280, 720, 30, 2_500_000, 128_000),
    P720_4500("720p_hd", "720p HD • 4.5 Mbps", "720p HD", 1280, 720, 30, 4_500_000, 128_000),
    P1080_6000("1080p", "1080p FHD • 6.0 Mbps", "1080p", 1920, 1080, 30, 6_000_000, 128_000);

    companion object {
        fun fromId(id: String?): StreamPreset =
            values().firstOrNull { it.id == id } ?: P720_4500
    }
}
