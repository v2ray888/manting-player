package com.manting.player.player

/**
 * DSP 运行状态快照：由 [DspAudioProcessor] 在音频线程写入，供界面自检显示。
 * 目的很直接——用户能一眼看到「当前这首歌到底有没有走音效链、以什么格式在走」。
 */
object DspStats {
    @Volatile var sampleRate: Int = 0
    @Volatile var channels: Int = 0
    @Volatile var encoding: Int = 0
    @Volatile var frames: Long = 0L
    @Volatile var buffers: Long = 0L
    @Volatile var effectOn: Boolean = false
    @Volatile var presetId: String = ""
    /** 最近一次被跳过的格式说明（例如 "24bit 解码失败"），空串表示一切正常。 */
    @Volatile var note: String = ""
    /** 播放服务所在进程 id，用于确认 UI 与音频处理是否在同一进程 */
    @Volatile var playerPid: Int = 0
    /** 本进程内是否曾经有音频真正流过音效链（用来判断“首播没接上”，避免反复重建通道） */
    @Volatile var everHadAudio: Boolean = false
    /** onConfigure 被调用次数 */
    @Volatile var configureCalls: Int = 0
    /** 处理实时率：处理 1 秒音频平均需要多少秒 CPU（>1 就一定会卡） */
    @Volatile var realtimeRatio: Float = 0f
    /** flush / reset 次数：这两个数一直涨说明播放器在反复重建音频通道（会卡顿） */
    @Volatile var flushCalls: Long = 0L
    @Volatile var resetCalls: Long = 0L
    /** queueInput 被调用总次数（含被跳过的格式） */
    @Volatile var calls: Long = 0L
    /** 累计喂进来的原始字节数 */
    @Volatile var bytes: Long = 0L
    private val t0 = android.os.SystemClock.elapsedRealtime()
    private val log = ArrayDeque<String>()

    /** 记录一条带时间戳的事件，供音效自检页直接看时间线。 */
    fun event(msg: String) {
        val t = (android.os.SystemClock.elapsedRealtime() - t0) / 1000f
        synchronized(log) {
            log.addLast(String.format("%.1fs %s", t, msg))
            while (log.size > 24) log.removeFirst()
        }
    }

    fun timeline(): List<String> = synchronized(log) { log.toList() }

    /** 播放器 AudioTrack 的会话号：0 表示音频输出通道压根没建（说明声音不是这个播放器发出的） */
    @Volatile var serviceSessionId: Int = -1
    @Volatile var serviceIsPlaying: Boolean = false
    /** 系统层面是否真的有音乐在响 */
    @Volatile var systemMusicActive: Boolean = false
    /** 播放服务的秒级心跳：用来判断播放服务到底有没有在这个进程里跑 */
    @Volatile var serviceTicks: Long = 0

    fun onConfigure(sampleRate: Int, channels: Int, encoding: Int) {
        this.sampleRate = sampleRate
        this.channels = channels
        this.encoding = encoding
        frames = 0L
        buffers = 0L
        note = ""
        configureCalls += 1
        event("configure $sampleRate/${channels}ch/${encodingLabel()}")
    }

    fun onProcess(frames: Int, effectOn: Boolean, presetId: String) {
        everHadAudio = true
        this.frames += frames
        buffers += 1
        this.effectOn = effectOn
        this.presetId = presetId
    }

    fun encodingLabel(): String = when (encoding) {
        androidx.media3.common.C.ENCODING_PCM_8BIT -> "8bit"
        androidx.media3.common.C.ENCODING_PCM_16BIT -> "16bit"
        androidx.media3.common.C.ENCODING_PCM_24BIT -> "24bit"
        androidx.media3.common.C.ENCODING_PCM_32BIT -> "32bit"
        androidx.media3.common.C.ENCODING_PCM_FLOAT -> "float32"
        else -> "enc$encoding"
    }

    fun rateLabel(): String = if (sampleRate <= 0) "—" else String.format("%.1fkHz", sampleRate / 1000f)

    fun channelLabel(): String = when (channels) {
        0 -> "—"
        1 -> "单声道"
        2 -> "立体声"
        else -> "${channels}ch"
    }
}