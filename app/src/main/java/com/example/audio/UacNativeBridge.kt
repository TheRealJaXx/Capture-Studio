package com.example.audio

import android.util.Log

internal object UacNativeBridge {
    private const val TAG = "UacNativeBridge"

    val isLoaded: Boolean = try {
        System.loadLibrary("capture_uac_audio")
        true
    } catch (e: Throwable) {
        Log.w(TAG, "Native UAC library unavailable: ${e.message}")
        false
    }

    external fun nativeOpenStream(
        fd: Int,
        interfaceNum: Int,
        altSetting: Int,
        endpointAddr: Int,
        maxPacketSize: Int
    ): Long

    external fun nativeReadPcm(
        handle: Long,
        outArray: ByteArray,
        maxBytes: Int
    ): Int

    external fun nativeCloseStream(handle: Long)
}
