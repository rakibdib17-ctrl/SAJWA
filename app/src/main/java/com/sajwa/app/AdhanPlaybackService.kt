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
    private var pausedByAudioFocus = false
    private var activeAlarmOccurrence: Long = 0L
    private val restoreRunnable = Runnable {
        restoreNotificationMode()
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishAfterGracePeriod()
            return START_NOT_STICKY
        }
        // A service instance may receive another prayer after a prior playback.
        // Reset the one-shot completion guard before starting the next Adhan.
        handler.removeCallbacks(restoreRunnable)
        restorePosted = false
        pausedByAudioFocus = false
        val prayer = intent?.getStringExtra("prayer") ?: "Prayer"
        val scheduledAt = intent?.getLongExtra("scheduledAt", 0L) ?: 0L
        if (scheduledAt > 0L) {
            val prefs = getSharedPreferences("sajwa_prayer", MODE_PRIVATE)
            val lastPrayer = prefs.getString("last_started_adhan_prayer", null)
            val lastStartedAt = prefs.getLong("last_started_adhan_wall_time", 0L)
            val now = System.currentTimeMillis()
            // Guard at the playback boundary as well as the receiver: overlapping
            // alarm paths must not restart the same prayer's Adhan a few minutes later.
            if (lastPrayer == prayer && now - lastStartedAt in 0L..600_000L) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            prefs.edit()
                .putString("last_started_adhan_prayer", prayer)
                .putLong("last_started_adhan_wall_time", now)
                .putLong("last_started_adhan_scheduled_at", scheduledAt)
                .apply()
        }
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
            player?.let { old -> try { if (old.isPlaying) old.stop() } catch (_: Exception) { }; old.release() }
            player = null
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
                                    pausedByAudioFocus = true
                                }
                            } catch (_: Exception) { }
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            if (pausedByAudioFocus) {
                                try {
                                    player?.start()
                                    pausedByAudioFocus = false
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
                .putBoolean("silence_active", true)
                .apply()
        }
        try {
            // Audio focus pauses other media players. Vibrate mode silences audible
            // calls/notifications while preserving the user's individual volume levels.
            am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE)
        } catch (_: SecurityException) {
            // Adhan playback must continue even when notification-policy access is absent.
        }
    }

    private fun finishAfterGracePeriod() {
        if (restorePosted) return
        restorePosted = true
        try { player?.release() } catch (_: Exception) { }
        player = null
        handler.removeCallbacks(restoreRunnable)
        handler.postDelayed(restoreRunnable, 2000L)
    }

    private fun restoreNotificationMode() {
        val prefs = getSharedPreferences("sajwa_adhan_audio", MODE_PRIVATE)
        if (prefs.getBoolean("silence_active", false)) {
            val am = audioManager ?: (getSystemService(AUDIO_SERVICE) as AudioManager)
            try {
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
