package com.example.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground service (mediaProjection) that records the composited Capture Studio screen
 * (HDMI Capture / Dual Cameras / Overlays / Lower Thirds / Ticker) + audio to an MP4 file
 * saved cleanly in Movies/Capture Studio via MediaStore.
 */
class ScreenRecordingService : Service() {

    companion object {
        private const val TAG = "ScreenRecordingService"
        private const val CHANNEL_ID = "capture_studio_recording"
        private const val NOTIFICATION_ID = 4202

        const val ACTION_START = "com.example.capture.ACTION_START_RECORDING"
        const val ACTION_STOP = "com.example.capture.ACTION_STOP_RECORDING"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_WIDTH = "extra_width"
        const val EXTRA_HEIGHT = "extra_height"
        const val EXTRA_DPI = "extra_dpi"
        const val EXTRA_RECORD_AUDIO = "extra_record_audio"

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _durationSec = MutableStateFlow(0)
        val durationSec: StateFlow<Int> = _durationSec.asStateFlow()

        private val _lastSavedMessage = MutableStateFlow<String?>(null)
        val lastSavedMessage: StateFlow<String?> = _lastSavedMessage.asStateFlow()

        private val _errorMessage = MutableStateFlow<String?>(null)
        val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

        fun clearTransientMessages() {
            _lastSavedMessage.value = null
            _errorMessage.value = null
        }

        fun startRecording(
            context: Context,
            resultCode: Int,
            data: Intent,
            width: Int,
            height: Int,
            dpi: Int,
            recordAudio: Boolean
        ) {
            val intent = Intent(context, ScreenRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_WIDTH, width)
                putExtra(EXTRA_HEIGHT, height)
                putExtra(EXTRA_DPI, dpi)
                putExtra(EXTRA_RECORD_AUDIO, recordAudio)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, ScreenRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var outputUri: Uri? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var fallbackFileName: String? = null
    private var startTimeMs = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (_isRecording.value) {
                val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt().coerceAtLeast(0)
                _durationSec.value = elapsed
                handler.postDelayed(this, 500L)
            }
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "MediaProjection stopped by system")
            stopAndSaveRecording()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (_isRecording.value) return START_NOT_STICKY

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        buildNotification("Recording stream to gallery..."),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                } else {
                    startForeground(NOTIFICATION_ID, buildNotification("Recording stream..."))
                }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                val rawWidth = intent.getIntExtra(EXTRA_WIDTH, 1280)
                val rawHeight = intent.getIntExtra(EXTRA_HEIGHT, 720)
                val dpi = intent.getIntExtra(EXTRA_DPI, 320)
                val recordAudio = intent.getBooleanExtra(EXTRA_RECORD_AUDIO, false)

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    _errorMessage.value = "Screen recording permission was denied."
                    stopSelf()
                    return START_NOT_STICKY
                }

                beginRecording(resultCode, resultData, rawWidth, rawHeight, dpi, recordAudio)
            }

            ACTION_STOP -> {
                stopAndSaveRecording()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun beginRecording(
        resultCode: Int,
        resultData: Intent,
        rawWidth: Int,
        rawHeight: Int,
        dpi: Int,
        recordAudio: Boolean
    ) {
        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                _errorMessage.value = "Failed to acquire MediaProjection session."
                stopSelf()
                return
            }
            mediaProjection = projection
            projection.registerCallback(projectionCallback, handler)

            // Scale down safely to 720p/1080p even numbers for H.264 compatibility across all devices
            val maxDim = 1280
            val scale = if (maxOf(rawWidth, rawHeight) > maxDim) {
                maxDim.toFloat() / maxOf(rawWidth, rawHeight).toFloat()
            } else {
                1f
            }
            val w = ((rawWidth * scale).toInt() / 2) * 2
            val h = ((rawHeight * scale).toInt() / 2) * 2
            val finalW = w.coerceAtLeast(320)
            val finalH = h.coerceAtLeast(240)

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "CaptureStudio_$stamp.mp4"
            fallbackFileName = fileName

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Capture Studio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                outputUri = uri
                outputPfd = uri?.let { contentResolver.openFileDescriptor(it, "rw") }
            }

            if (recordAudio) {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)

            val pfd = outputPfd
            if (pfd != null) {
                recorder.setOutputFile(pfd.fileDescriptor)
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
                val outDir = File(dir, "Capture Studio").apply { mkdirs() }
                val outFile = File(outDir, fileName)
                recorder.setOutputFile(outFile.absolutePath)
            }

            recorder.setVideoSize(finalW, finalH)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (recordAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(128_000)
                recorder.setAudioSamplingRate(44_100)
            }
            recorder.setVideoEncodingBitRate(6_000_000)
            recorder.setVideoFrameRate(30)
            recorder.prepare()

            val vd = projection.createVirtualDisplay(
                "CaptureStudioRecorder",
                finalW,
                finalH,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                handler
            )

            mediaRecorder = recorder
            virtualDisplay = vd

            recorder.start()
            startTimeMs = System.currentTimeMillis()
            _durationSec.value = 0
            _isRecording.value = true
            handler.post(timerRunnable)

            Log.i(TAG, "Recording started: ${finalW}x${finalH}, audio=$recordAudio")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start recording: ${t.message}", t)
            _errorMessage.value = "Recording error: ${t.message}"
            cleanupResources(savePendingUri = false)
            stopSelf()
        }
    }

    private fun stopAndSaveRecording() {
        handler.removeCallbacks(timerRunnable)
        val wasRecording = _isRecording.value
        _isRecording.value = false
        _durationSec.value = 0

        try {
            mediaRecorder?.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "mediaRecorder.stop warning: ${t.message}")
        }

        cleanupResources(savePendingUri = wasRecording)

        if (wasRecording) {
            _lastSavedMessage.value = "Saved recording: ${fallbackFileName ?: "CaptureStudio.mp4"}"
        }
    }

    private fun cleanupResources(savePendingUri: Boolean) {
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Throwable) {
        }
        mediaRecorder = null

        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        virtualDisplay = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Throwable) {
        }
        mediaProjection = null

        try {
            outputPfd?.close()
        } catch (_: Throwable) {
        }
        outputPfd = null

        val uri = outputUri
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                if (savePendingUri) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, values, null, null)
                } else {
                    contentResolver.delete(uri, null, null)
                }
            } catch (_: Throwable) {
            }
        }
        outputUri = null
    }

    override fun onDestroy() {
        stopAndSaveRecording()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Capture Studio Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active broadcast recording notification"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Capture Studio • REC")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
}
