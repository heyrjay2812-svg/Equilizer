package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.RaissaPreferencesStore
import com.example.model.EqFrequencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Foreground service keeping Raissa Equalizer active across all installed apps
 * (YouTube, streaming apps, video players, and music players).
 */
class AudioEngineService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionReceiver: ExternalAudioSessionReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerSessionReceiver()
        SystemWideAudioSessionManager.startMonitoring(this)
        serviceScope.launch {
            val saved = RaissaPreferencesStore(applicationContext).fullStateFlow.first()
            SystemWideAudioSessionManager.updateSettings(
                appSettings = saved.appSettings,
                bandMode = saved.bandMode,
                bandGainsDb = EqFrequencies.resampleFrom31(saved.bands31Db, saved.bandMode),
                surround = saved.surround,
                echo = saved.echo,
                channelConfig = saved.channelConfig,
                enhancer = saved.enhancer,
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            SystemWideAudioSessionManager.stopMonitoring(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        SystemWideAudioSessionManager.startMonitoring(this)
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        sessionReceiver?.let { runCatching { unregisterReceiver(it) } }
        sessionReceiver = null
        SystemWideAudioSessionManager.stopMonitoring(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerSessionReceiver() {
        if (sessionReceiver != null) return
        val receiver = ExternalAudioSessionReceiver()
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        sessionReceiver = receiver
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Raissa Equalizer Audio Engine",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active multi-app equalizer, 3D surround & Super Echo DSP"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RAISSA EQUALIZER")
            .setContentText("Multi-app EQ & 3D Surround active for installed apps")
            .setOngoing(true)
            .setContentIntent(pendingOpen)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "raissa_audio_engine"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.audio.START_ENGINE"
        const val ACTION_STOP = "com.example.audio.STOP_ENGINE"
    }
}
