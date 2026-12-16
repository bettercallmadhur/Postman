package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Real Android audio recording and playback controller for voice notes.
 * Handles runtime MediaRecorder and MediaPlayer lifecycles safely.
 */
class VoiceNoteManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeRecordingFile: File? = null
    private var recordingStartMs: Long = 0L

    var playingPath: String? = null
        private set

    fun startRecording(): Result<File> = runCatching {
        stopRecordingInternal(deleteFile = true)
        val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
        val outFile = File(dir, "vn_${System.currentTimeMillis()}.m4a")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mediaRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(24000)
            setAudioEncodingBitRate(32000)
            setOutputFile(outFile.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
        activeRecordingFile = outFile
        recordingStartMs = System.currentTimeMillis()
        outFile
    }

    fun currentAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0.08f, 1f)
        } catch (_: Exception) {
            0.15f
        }
    }

    fun elapsedRecordingSeconds(): Long {
        if (recordingStartMs == 0L) return 0L
        return ((System.currentTimeMillis() - recordingStartMs) / 1000L).coerceAtLeast(1L)
    }

    fun stopAndFinalizeRecording(): Pair<File, Long>? {
        val file = activeRecordingFile ?: return null
        val duration = elapsedRecordingSeconds()
        stopRecordingInternal(deleteFile = false)
        return if (file.exists() && file.length() > 0L) file to duration else null
    }

    fun cancelRecording() {
        stopRecordingInternal(deleteFile = true)
    }

    private fun stopRecordingInternal(deleteFile: Boolean) {
        try {
            recorder?.stop()
        } catch (e: Exception) {
            Log.w("VoiceNoteManager", "Stop recorder ignored: ${e.message}")
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        if (deleteFile) {
            activeRecordingFile?.delete()
        }
        activeRecordingFile = null
        recordingStartMs = 0L
    }

    fun togglePlayback(
        source: String,
        speed: Float = 1.0f,
        cacheKey: String = "voice",
        onCompleted: () -> Unit
    ): Boolean {
        if (playingPath == cacheKey && player?.isPlaying == true) {
            stopPlayback()
            return false
        }
        stopPlayback()
        val file: File = if (source.startsWith("data:")) {
            ChatMediaCodec.materializeDataUriToCache(
                context = context,
                cacheKey = "vn_$cacheKey",
                mediaUri = source,
                fallbackFileName = "voice.m4a"
            ).getOrNull()?.first ?: run {
                onCompleted()
                return false
            }
        } else {
            File(source)
        }
        if (!file.exists() || file.length() <= 0L) {
            onCompleted()
            return false
        }
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = playbackParams.setSpeed(speed)
                }
                setOnCompletionListener {
                    stopPlayback()
                    onCompleted()
                }
                start()
            }
            player = mp
            playingPath = cacheKey
            true
        } catch (e: Exception) {
            Log.w("VoiceNoteManager", "Playback failed: ${e.message}")
            stopPlayback()
            onCompleted()
            false
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && player?.isPlaying == true) {
                player?.playbackParams = player!!.playbackParams.setSpeed(speed)
            }
        } catch (_: Exception) {
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        playingPath = null
    }

    fun release() {
        stopRecordingInternal(deleteFile = true)
        stopPlayback()
    }
}
