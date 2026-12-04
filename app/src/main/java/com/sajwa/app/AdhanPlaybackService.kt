package com.sajwa.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class AdhanPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var restorePosted = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishAfterGracePeriod()
            return START_NOT_STICKY
        }
        // A service instance may receive another prayer after a prior playback.
        // Reset the one-shot completion guard before starting the next Adhan.
        restorePosted = false
        val prayer = intent?.getStringExtra("prayer") ?: "Prayer"
        val channelId = "sajwa_adhan_playback"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "SAJWA Adhan playback", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    description = "SAJWA Adhan is playing. Use Stop Adhan to end playback."
                    enableLights(true)
                    lightColor = Color.rgb(217, 189, 130)
                }
            )
        }
        val stopPending = PendingIntent.getBroadcast(
            this, 4202, Intent(this, StopAdhanReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(Color.rgb(8, 43, 35))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentTitle("SAJWA  ·  $prayer Adhan")
            .setContentText("Adhan is playing")
            .setSubText("Prayer time reminder")
            .setStyle(NotificationCompat.BigTextStyle().bigText("SAJWA is playing the Adhan for $prayer. Tap Stop Adhan below to stop playback immediately."))
            .addAction(android.R.drawable.ic_media_pause, "STOP ADHAN", stopPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)

        try {
            player?.release()
            acquireAudioFocus()
            silenceNotificationsIfAllowed()
            val audioResource = if (prayer.equals("Fajr", ignoreCase = true)) R.raw.adhan_fajr else R.raw.adhan
            // Set alarm usage before prepare/start so Android uses alarm routing.
            val afd = resources.openRawResourceFd(audioResource)
            val adhanPlayer = MediaPlayer()
            adhanPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            adhanPlayer.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            adhanPlayer.setOnCompletionListener { finishAfterGracePeriod() }
            adhanPlayer.setOnErrorListener { _, _, _ -> finishAfterGracePeriod(); true }
            adhanPlayer.prepare()
            player = adhanPlayer
            adhanPlayer.start()
        } catch (_: Exception) {
            finishAfterGracePeriod()
        }
        return START_NOT_STICKY
    }


    private fun acquireAudioFocus() {
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS,
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                            try {
                                if (player?.isPlaying == true) {
                                    player?.pause()
                                    getSharedPreferences("sajwa_adhan_audio", MODE_PRIVATE)
                                        .edit().putBoolean("paused_for_audio_focus", true).apply()
                                }
                            } catch (_: Exception) { }
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            val prefs = getSharedPreferences("sajwa_adhan_audio", MODE_PRIVATE)
                            if (prefs.getBoolean("paused_for_audio_focus", false)) {
                                try {
                                    player?.start()
                                    prefs.edit().putBoolean("paused_for_audio_focus", false).apply()
                                } catch (_: Exception) { }
                            }
                        }
                    }
                }
                .build()
            audioManager?.requestAudioFocus(focusRequest!!)
        } else {
            @Suppress("DEPRECATION")
            audioManager?.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun silenceNotificationsIfAllowed() {
        val am = audioManager ?: (getSystemService(AUDIO_SERVICE) as AudioManager)
        val prefs = getSharedPreferences("sajwa_adhan_audio", MODE_PRIVATE)
        if (!prefs.getBoolean("silence_active", false)) {
            prefs.edit()
                .putInt("previous_ringer_mode", am.ringerMode)
                .putInt("previous_music_volume", am.getStreamVolume(AudioManager.STREAM_MUSIC))
                .putInt("previous_ring_volume", am.getStreamVolume(AudioManager.STREAM_RING))
                .putInt("previous_notification_volume", am.getStreamVolume(AudioManager.STREAM_NOTIFICATION))
                .putInt("previous_system_volume", am.getStreamVolume(AudioManager.STREAM_SYSTEM))
                .putBoolean("silence_active", true)
                .apply()
        }
        try {
            // Keep vibration enabled: switch the phone to vibrate mode, not silent/DND.
            am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
        } catch (_: SecurityException) { }
    }

    private fun finishAfterGracePeriod() {
        if (restorePosted) return
        restorePosted = true
        try { player?.release() } catch (_: Exception) { }
        player = null
        handler.postDelayed({
            restoreNotificationMode()
            stopSelf()
        }, 2000L)
    }

    private fun restoreNotificationMode() {
        val prefs = getSharedPreferences("sajwa_adhan_audio", MODE_PRIVATE)
        if (prefs.getBoolean("silence_active", false)) {
            val am = audioManager ?: (getSystemService(AUDIO_SERVICE) as AudioManager)
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, prefs.getInt("previous_music_volume", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0)
                am.setStreamVolume(AudioManager.STREAM_RING, prefs.getInt("previous_ring_volume", am.getStreamMaxVolume(AudioManager.STREAM_RING)), 0)
                am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, prefs.getInt("previous_notification_volume", am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)), 0)
                am.setStreamVolume(AudioManager.STREAM_SYSTEM, prefs.getInt("previous_system_volume", am.getStreamMaxVolume(AudioManager.STREAM_SYSTEM)), 0)
                am.setRingerMode(prefs.getInt("previous_ringer_mode", AudioManager.RINGER_MODE_NORMAL))
            } catch (_: SecurityException) { }
            prefs.edit().clear().apply()
        }
    }

    private fun abandonAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(null)
            }
        } catch (_: Exception) { }
        focusRequest = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.let {
            try { if (it.isPlaying) it.stop() } catch (_: Exception) { }
            it.release()
        }
        player = null
        restoreNotificationMode()
        abandonAudioFocus()
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.sajwa.app.action.STOP_ADHAN"
        const val NOTIFICATION_ID = 4201
    }
}
