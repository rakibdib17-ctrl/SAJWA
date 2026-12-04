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
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.io.File

class AdhanPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var focusHeld = false
    private var finishing = false
    private val handler = Handler(Looper.getMainLooper())
    private val focusListener = AudioManager.OnAudioFocusChangeListener { /* Keep Adhan playback under SAJWA control. */ }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishAfterGracePeriod(stopPlayback = true)
            return START_NOT_STICKY
        }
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
            activateVibrateMode()
            requestExclusiveAlarmAudioFocus()
            player?.release()
            val localFile = File(getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "sajwa_adhan.mp3")
            val uri = if (localFile.exists() && localFile.length() > 0) Uri.fromFile(localFile)
                else intent?.getStringExtra("audio_uri")?.let { Uri.parse(it) }
                ?: Uri.parse("android.resource://$packageName/" + R.raw.adhan)
            player = MediaPlayer().apply {
                // Explicit alarm stream ensures Android uses the Alarm volume, not Media/Music volume.
                @Suppress("DEPRECATION")
                setAudioStreamType(AudioManager.STREAM_ALARM)
                setOnCompletionListener { finishAfterGracePeriod() }
                setOnErrorListener { _, _, _ -> finishAfterGracePeriod(); true }
                setDataSource(this@AdhanPlaybackService, uri)
                setOnPreparedListener { mediaPlayer -> mediaPlayer.start() }
                prepareAsync()
            }
        } catch (_: Exception) {
            finishAfterGracePeriod()
        }
        return START_NOT_STICKY
    }

    private fun activateVibrateMode() {
        if (Build.VERSION.SDK_INT < 23) return
        val notifications = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (!notifications.isNotificationPolicyAccessGranted) return
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val prefs = getSharedPreferences(AUDIO_STATE_PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_RESTORE_PENDING, false)) {
            prefs.edit()
                .putInt(KEY_ORIGINAL_RINGER_MODE, audio.ringerMode)
                .putBoolean(KEY_RESTORE_PENDING, true)
                .apply()
        }
        try {
            audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        } catch (_: SecurityException) { }
    }

    private fun requestExclusiveAlarmAudioFocus() {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        focusHeld = if (Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusListener, handler)
                .setWillPauseWhenDucked(true)
                .build()
            focusRequest = request
            audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_ALARM,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun finishAfterGracePeriod(stopPlayback: Boolean = false) {
        if (finishing) return
        finishing = true
        if (stopPlayback) {
            try { player?.let { if (it.isPlaying) it.pause() } } catch (_: Exception) { }
        }
        // Keep the phone in vibrate mode and retain audio focus for two seconds after playback ends.
        handler.postDelayed({ stopSelf() }, RESTORE_DELAY_MS)
    }

    private fun restoreOriginalRingerMode() {
        val prefs = getSharedPreferences(AUDIO_STATE_PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_RESTORE_PENDING, false)) return
        if (Build.VERSION.SDK_INT >= 23) {
            val notifications = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (!notifications.isNotificationPolicyAccessGranted) return
        }
        val original = prefs.getInt(KEY_ORIGINAL_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL)
        try {
            (getSystemService(AUDIO_SERVICE) as AudioManager).ringerMode = original
            prefs.edit().remove(KEY_ORIGINAL_RINGER_MODE).putBoolean(KEY_RESTORE_PENDING, false).apply()
        } catch (_: SecurityException) { }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.let {
            try { if (it.isPlaying) it.stop() } catch (_: Exception) { }
            it.release()
        }
        player = null
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audio.abandonAudioFocusRequest(it) }
            else {
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(focusListener)
            }
        } catch (_: Exception) { }
        focusHeld = false
        focusRequest = null
        restoreOriginalRingerMode()
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.sajwa.app.action.STOP_ADHAN"
        const val NOTIFICATION_ID = 4201
        private const val RESTORE_DELAY_MS = 2000L
        private const val AUDIO_STATE_PREFS = "sajwa_adhan_audio_state"
        private const val KEY_ORIGINAL_RINGER_MODE = "original_ringer_mode"
        private const val KEY_RESTORE_PENDING = "restore_ringer_mode_pending"
    }
}
