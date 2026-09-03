package com.stemit.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.stemit.app.R
import com.stemit.app.model.StemType
import java.io.File

/** Foreground service that plays stem WAV files and handles stop/pause/seek. */
class PlaybackService : Service(), MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener {

    private val scope = Binder()
    private var player: MediaPlayer? = null
    private var currentType: StemType? = null
    private val binder get() = scope

    inner class PlayBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    override fun onBind(intent: Intent?): IBinder = PlayBinder()

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Playback", NotificationManager.IMPORTANCE_LOW)
                )
        }
    }

    fun play(file: File, type: StemType, startMs: Long = 0L) {
        player?.release()
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setDataSource(file.absolutePath)
            setOnPreparedListener(this@PlaybackService)
            setOnCompletionListener(this@PlaybackService)
            prepare()
            seekTo(startMs.toInt())
            start()
        }
        currentType = type
        startForeground(NOTIF_ID, notification("Playing ${type.label}"))
    }

    fun pause() = player?.takeIf { it.isPlaying }?.pause()
    fun resume() { player?.start() }
    fun seekTo(ms: Long) = player?.seekTo(ms.toInt())

    fun position(): Long = player?.currentPosition?.toLong() ?: 0L
    fun duration(): Long = player?.duration?.toLong() ?: 0L
    fun isPlaying(): Boolean = player?.isPlaying == true
    fun currentStemType(): StemType? = currentType

    override fun onPrepared(mp: MediaPlayer) { /* prepared */ }

    override fun onCompletion(mp: MediaPlayer) {
        stopForeground(true)
        mp.release(); player = null
    }

    override fun onDestroy() {
        player?.release(); player = null
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, com.stemit.app.ui.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stemit)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "stemit_playback"
        const val NOTIF_ID = 2001
    }
}
