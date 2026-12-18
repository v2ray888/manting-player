package com.manting.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.core.content.ContextCompat
import com.manting.player.R
import com.manting.player.dsp.DspEngine
import com.manting.player.dsp.SystemFx

/**
 * 前台播放服务：ExoPlayer + MediaSession，负责后台播放、通知栏与锁屏控制。
 * 音频处理链：解码 PCM → DspAudioProcessor（慢听自研音效）→ AudioTrack。
 */
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            syncAudioEnvironment()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { syncAudioEnvironment() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { syncAudioEnvironment() }
    }

    /** 读取系统媒体音量比例与当前输出设备类型，下发给 DSP 引擎。 */
    private fun syncAudioEnvironment() {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        DspController.setSystemVolume(if (max > 0) cur.toFloat() / max else 1f)

        var hasBt = false
        var hasWired = false
        var hasSpeaker = false
        try {
            for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (!d.isSink) continue
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> hasBt = true
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_DEVICE,
                    AudioDeviceInfo.TYPE_LINE_ANALOG,
                    AudioDeviceInfo.TYPE_LINE_DIGITAL -> hasWired = true
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> hasSpeaker = true
                }
            }
        } catch (_: Exception) { }
        val profile = when {
            hasBt -> DspEngine.PROFILE_BLUETOOTH
            hasWired -> DspEngine.PROFILE_DEFAULT
            hasSpeaker -> DspEngine.PROFILE_SPEAKER
            else -> DspEngine.PROFILE_DEFAULT
        }
        DspController.setOutputProfile(profile)
    }

    private var lastFramesSeen = 0L
    private var lastConfigureSeen = 0
    private var lastAudioAt = 0L
    private var fallbackOn = false

    private val heartbeat = object : Runnable {
        override fun run() {
            DspStats.serviceTicks++
            try {
                val p = player
                val session = p?.audioSessionId ?: -1
                DspStats.serviceSessionId = session
                DspStats.serviceIsPlaying = p?.isPlaying == true
                DspStats.systemMusicActive = audioManager?.isMusicActive == true

                // 系统级音效兜底：自研 DSP 拿不到音频块时，用系统 AudioEffect 保证任何音源都有音效
                if (session > 0) SystemFx.attach(session)
                val now = android.os.SystemClock.elapsedRealtime()
                val frames = DspStats.frames
                val cfgs = DspStats.configureCalls
                if (frames > lastFramesSeen || cfgs != lastConfigureSeen) {
                    lastFramesSeen = frames
                    lastConfigureSeen = cfgs
                    lastAudioAt = now
                }
                val playing = p?.isPlaying == true
                if (playing) {
                    if (!fallbackOn && now - lastAudioAt > 3000L) {
                        fallbackOn = true
                        DspStats.event("自研音效拿不到音频 → 开系统级音效兜底")
                    } else if (fallbackOn && now - lastAudioAt < 1500L) {
                        fallbackOn = false
                        DspStats.event("自研音效恢复 → 关系统级音效")
                    }
                    SystemFx.setEnabled(fallbackOn, DspController.params.value)
                } else if (fallbackOn) {
                    fallbackOn = false
                    SystemFx.setEnabled(false, null)
                }
            } catch (_: Exception) { }
            handler?.postDelayed(this, 1000)
        }
    }
    private var handler: android.os.Handler? = null

    private fun scheduleHealCheck() { /* 兜底已改为系统级音效，见 heartbeat */ }

    /** 换一套全新的 ExoPlayer（含全新的音频输出通道），把队列、位置、播放状态原样搬过去。 */
    private fun rebuildPlayer() {
        val old = player ?: return
        val session = mediaSession ?: return
        val count = old.mediaItemCount
        val items = (0 until count).map { old.getMediaItemAt(it) }
        val index = old.currentMediaItemIndex.coerceAtLeast(0)
        val pos = old.currentPosition.coerceAtLeast(0L)
        val playing = old.playWhenReady
        try { old.stop() } catch (_: Exception) { }
        val fresh = createPlayer()
        try { session.player = fresh } catch (_: Exception) { }
        player = fresh
        if (items.isNotEmpty()) fresh.setMediaItems(items, index, pos)
        fresh.prepare()
        if (playing) fresh.play()
        try { old.release() } catch (_: Exception) { }
        DspStats.event("已换新播放器 · 配置${DspStats.configureCalls}")
    }

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private fun createPlayer(): ExoPlayer {
        DspStats.event("创建播放器")
        val factory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                DspStats.event("建音频输出通道")
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessorChain(
                        DefaultAudioSink.DefaultAudioProcessorChain(
                            DspAudioProcessor(DspController.engine)
                        )
                    )
                    // float 输出：保留解码后的高精度 PCM，避免统一降到 16-bit
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
        factory.setEnableAudioFloatOutput(true)

        val exoPlayer = ExoPlayer.Builder(this, factory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // 切歌 / 换音源导致解码格式变化时，把界面音效参数重新推给引擎，避免“换了源音效像没了”
        exoPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                DspController.update(DspController.params.value)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    DspController.update(DspController.params.value)
                    lastAudioAt = android.os.SystemClock.elapsedRealtime()
                    lastFramesSeen = DspStats.frames
                    lastConfigureSeen = DspStats.configureCalls
                    scheduleHealCheck()
                }
            }
        })
        return exoPlayer
    }

    override fun onCreate() {
        super.onCreate()
        DspStats.playerPid = android.os.Process.myPid()
        handler = android.os.Handler(android.os.Looper.getMainLooper()).also { it.post(heartbeat) }

        // 监听系统媒体音量与输出设备变化，让等响补偿 / 设备适配实时生效
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        syncAudioEnvironment()
        audioManager?.registerAudioDeviceCallback(deviceCallback, null)
        ContextCompat.registerReceiver(
            this,
            volumeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED
        )

        player = createPlayer()
        DspController.update(DspController.params.value)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_stat_music)
        }
        setMediaNotificationProvider(notificationProvider)

        mediaSession = MediaSession.Builder(this, player!!).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        try { handler?.removeCallbacks(heartbeat) } catch (_: Exception) {}
        handler = null
        try { audioManager?.unregisterAudioDeviceCallback(deviceCallback) } catch (_: Exception) {}
        try { unregisterReceiver(volumeReceiver) } catch (_: Exception) {}
        try { SystemFx.release() } catch (_: Exception) { }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }
}