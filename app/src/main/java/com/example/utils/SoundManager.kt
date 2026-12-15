package com.example.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.Ringtone
import android.media.RingtoneManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object SoundManager {
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var ringtone: Ringtone? = null
    private var customRingtonePlayer: android.media.MediaPlayer? = null

    fun init(context: Context) {
        try {
            appContext = context.applicationContext
            audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (_: Throwable) {
            // Ignore init errors safely
        }
    }

    fun playClickSound() {
        try {
            audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.5f)
        } catch (_: Throwable) {}
    }

    fun playMessageSendSound(context: Context) {
        try {
            val ctx = appContext ?: context.applicationContext
            com.example.repository.AppSoundConfigRepository.playConfiguredSound(
                context = ctx,
                slot = com.example.repository.AppSoundConfigRepository.SLOT_MESSENGER_SEND,
                volume = 0.65f,
                usage = AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                looping = false
            ) {
                try {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val r = RingtoneManager.getRingtone(ctx, uri)
                    r?.play()
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    fun playSplashSound(context: Context) {
        try {
            val ctx = appContext ?: context.applicationContext
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val r = RingtoneManager.getRingtone(ctx, uri)
            r?.play()
        } catch (_: Throwable) {}
    }

    /**
     * Bright synthesized metallic triple coin-clink sound when coins are collected.
     * Runs off main thread via PCM AudioTrack so there is zero frame drop.
     */
    fun playCoinCollectSound(context: Context? = null) {
        if (context != null && appContext == null) init(context)
        playSynthesizedSequence(
            notes = listOf(
                Triple(1318.5, 0.00, 0.14), // E6 coin tap
                Triple(1760.0, 0.07, 0.18), // A6 coin shimmer
                Triple(2637.0, 0.14, 0.28)  // E7 bright sparkle
            ),
            totalSeconds = 0.48
        )
    }

    /**
     * Rich cascading gold-coin fanfare when a withdrawal or cashout is submitted.
     */
    fun playCoinWithdrawSound(context: Context? = null) {
        if (context != null && appContext == null) init(context)
        playSynthesizedSequence(
            notes = listOf(
                Triple(1046.5, 0.00, 0.14), // C6
                Triple(1318.5, 0.06, 0.16), // E6
                Triple(1567.98, 0.12, 0.18), // G6
                Triple(2093.0, 0.18, 0.34), // C7 gold finish
                Triple(2637.0, 0.25, 0.24)  // E7 coin sparkle tail
            ),
            totalSeconds = 0.56
        )
    }

    private fun playSynthesizedSequence(
        notes: List<Triple<Double, Double, Double>>,
        totalSeconds: Double
    ) {
        try {
            val sampleRate = 22050
            val totalSamples = (sampleRate * totalSeconds).toInt().coerceAtLeast(1)
            val pcm = ShortArray(totalSamples)
            val twoPi = 2.0 * PI

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate
                var sample = 0.0
                for ((freq, startSec, durSec) in notes) {
                    val localT = t - startSec
                    if (localT >= 0.0 && localT <= durSec) {
                        val attack = (localT / 0.004).coerceIn(0.0, 1.0)
                        val decay = exp(-localT * (9.5 / durSec.coerceAtLeast(0.08)))
                        // Fundamental + bright metallic 2x + 3.01x overtone
                        val wave = sin(twoPi * freq * localT) * 0.65 +
                            sin(twoPi * freq * 2.0 * localT) * 0.25 +
                            sin(twoPi * freq * 3.01 * localT) * 0.10
                        sample += wave * attack * decay
                    }
                }
                val scaled = (sample * 11500.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i] = scaled.toShort()
            }

            Thread {
                var track: AudioTrack? = null
                try {
                    val minBuf = AudioTrack.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(pcm.size * 2)
                    track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(pcm.size * 2.coerceAtLeast(minBuf))
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                    track.write(pcm, 0, pcm.size)
                    track.play()
                    Thread.sleep((totalSeconds * 1000).toLong() + 120L)
                } catch (_: Throwable) {
                } finally {
                    try { track?.stop() } catch (_: Throwable) {}
                    try { track?.release() } catch (_: Throwable) {}
                }
            }.apply {
                isDaemon = true
                name = "SocialIndiaCoinAudio"
                start()
            }
        } catch (_: Throwable) {
            // Safe no-op on non-Android/unit-test environments
        }
    }

    fun startRingtone(context: Context, isOutgoing: Boolean) {
        try {
            stopRingtone()
            val ctx = appContext ?: context.applicationContext
            val slot = if (isOutgoing) {
                com.example.repository.AppSoundConfigRepository.SLOT_CALL_OUTGOING
            } else {
                com.example.repository.AppSoundConfigRepository.SLOT_CALL_INCOMING
            }
            customRingtonePlayer = com.example.repository.AppSoundConfigRepository.playConfiguredSound(
                context = ctx,
                slot = slot,
                volume = if (isOutgoing) 0.75f else 0.95f,
                usage = AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
                looping = true
            ) {
                try {
                    val uri = if (isOutgoing) {
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    } else {
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    }
                    ringtone = RingtoneManager.getRingtone(ctx, uri)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        ringtone?.isLooping = true
                    }
                    ringtone?.play()
                } catch (_: Throwable) {}
            }
            if (!isOutgoing) {
                startIncomingVibration(ctx)
            }
        } catch (_: Throwable) {}
    }

    private fun startIncomingVibration(ctx: Context) {
        try {
            val pattern = longArrayOf(0L, 450L, 350L, 450L, 900L)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                vm?.defaultVibrator?.vibrate(android.os.VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    v?.vibrate(android.os.VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(pattern, 0)
                }
            }
        } catch (_: Throwable) {}
    }

    fun stopRingtone() {
        try {
            customRingtonePlayer?.let { mp ->
                runCatching { if (mp.isPlaying) mp.stop() }
                runCatching { mp.release() }
            }
            customRingtonePlayer = null
            ringtone?.stop()
            ringtone = null
            appContext?.let { ctx ->
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                    vm?.defaultVibrator?.cancel()
                } else {
                    @Suppress("DEPRECATION")
                    (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.cancel()
                }
            }
        } catch (_: Throwable) {}
    }

    fun release() {
        try {
            stopRingtone()
            audioManager = null
            appContext = null
        } catch (_: Throwable) {}
    }
}
