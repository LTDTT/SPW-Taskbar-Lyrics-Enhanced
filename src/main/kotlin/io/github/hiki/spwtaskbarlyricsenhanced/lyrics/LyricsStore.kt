@file:OptIn(UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import com.xuncorp.spw.workshop.api.PlaybackExtensionPoint
import com.xuncorp.spw.workshop.api.PluginPermission
import com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi
import com.xuncorp.spw.workshop.api.WorkshopApi
import java.io.File
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * 插件侧的歌词状态中心。播放扩展点写进来，渲染线程读出去。
 *
 * ## 取词策略：内嵌解析优先，累加兜底
 *
 * SPW 1.18.x 只通过 `onLyricsLineUpdated` 吐「当前行」，拿不到完整时间轴。
 * 但本地音乐普遍把歌词内嵌在文件标签里，插件可以直接解析文件——一次拿到完整时间轴，
 * 也就不存在「前半段采集不到」的问题。
 *
 * 实测本机音乐库（298 首：294 FLAC + 4 MP3）：
 * - 内嵌歌词覆盖率 **100%**
 * - 同目录 .lrc **0 个** → 不存在与播放器显示不一致的歧义
 * - 全部是行级 LRC，**没有字级标签**，逐字时间由 [SyllableSynthesizer] 合成
 *
 * 因此流程是：
 * 1. 换曲 → 异步解析内嵌歌词 → 命中则直接 READY（完整时间轴）
 * 2. 解析不到 → 回退到按 `onLyricLineUpdated` 边播边攒
 * 3. 攒也攒不到 → 超过时间窗后判定为 NONE
 *
 * ## 关于缓存
 *
 * **不做落盘缓存**：内嵌解析本身就能给出完整时间轴，落盘是多余的。
 * 只保留一层内存缓存（最近若干首），避免同一首歌反复读文件与解析。
 */
object LyricsStore {

    private val lock = Any()

    /** 单调时钟；测试可替换。生产环境就是 [System.nanoTime]。 */
    internal var nanoClock: () -> Long = System::nanoTime
    /** 墙钟；测试可替换。生产环境就是 [System.currentTimeMillis]。 */
    internal var wallClock: () -> Long = System::currentTimeMillis

    /** 累加兜底用的时间轴，按行开始时间索引 */
    private val accumulated = TreeMap<Long, LyricLine>()

    /**
     * 内存缓存：播放过的歌曲 → 已解析的完整时间轴。LRU，条数有上限。
     *
     * 每行都带着逐字单元（一个字一个对象），一首歌的额外对象轻松上百 KB，
     * 所以不按“越多越好”设：8 首（约一张专辑）足够覆盖“切走再切回来”，
     * 再多只是白占播放器进程的堆。
     */
    private val memoryCache = object : LinkedHashMap<String, List<LyricLine>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>>): Boolean =
            size > MEMORY_CACHE_ENTRIES
    }

    @Volatile private var songValue: LyricSong? = null
    @Volatile private var songRevisionValue: Long = 0L
    @Volatile private var lyricsStateValue: LyricsState = LyricsState.NONE
    @Volatile private var lyricsOriginValue: LyricsOrigin = LyricsOrigin.NONE
    @Volatile private var lyricsRevisionValue: Long = 0L
    @Volatile private var linesValue: List<LyricLine> = emptyList()
    @Volatile private var hasTranslationValue: Boolean = false
    @Volatile private var playingValue: Boolean = false
    @Volatile private var positionMsValue: Long = 0L
    @Volatile private var positionAtNanosValue: Long = 0L
    @Volatile private var songChangedAtMs: Long = 0L

    /** 上一次位置回调的值，用于判断位置是否真的在前进（补启动时漏掉的 isPlaying=true）。 */
    @Volatile private var lastPositionMs: Long = -1L

    /**
     * 「确实在播放」的最近一次证据时刻（纳秒）：位置真实推进、恢复播放。
     * 0 = 还没有任何证据。用于停滞判定——切换音频设备后宿主可能一直报
     * 「正在播放 + 位置不变」，没有它，无播放隐藏永远不生效。
     */
    @Volatile private var playbackEvidenceAtNanos: Long = 0L

    /** 最近一次位置证据是否在向前走；宿主报同一个位置（暂停/卡住）会置 false。 */
    @Volatile private var positionAdvancing: Boolean = false

    /** 宿主是否回调过 onPositionUpdated；从不回调的老宿主维持旧行为，不做停滞判定。 */
    @Volatile private var seenPositionCallback: Boolean = false
    /** 宿主已报告这首歌的歌词加载流程结束（有或没有歌词都算）。换曲清零。 */
    @Volatile private var hostLoadFinished: Boolean = false

    /**
     * 换曲后丢弃迟到行回调的截止时刻（墙钟）。
     *
     * 行回调与加载回调来自宿主的不同线程：随机播放切歌时，上一首的行回调
     * 可能晚一步才送到——晚到的旧行会被当成新歌的歌词累加进去，表现就是
     * 「新歌封面 + 旧歌歌词」的混合画面（纯音乐时会一直卡着）。
     */
    @Volatile private var staleLineGuardUntilMs: Long = 0L

    /** 内嵌歌词没拿到时的重试计时/次数（换曲清零）。 */
    @Volatile private var embeddedRetryCount: Int = 0
    @Volatile private var embeddedRetryAtMs: Long = 0L

    /**
     * 内嵌歌词解析线程。
     *
     * 每次插件启用时重建（[start]），停用时在 [clear] 里关掉：这个线程会持有
     * 所在插件的 classloader，宿主热重载插件时若不关，旧 classloader 会一直被
     * 一条 daemon 线程拽着。
     */
    @Volatile
    private var ioExecutor: ExecutorService = newIoExecutor()

    private fun newIoExecutor(): ExecutorService =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "spw-taskbar-lyrics-io").apply { isDaemon = true }
        }

    /** 插件启用时调用：重建已被 [clear] 关掉的解析线程。 */
    fun start() {
        synchronized(lock) {
            if (ioExecutor.isShutdown) {
                ioExecutor = newIoExecutor()
            }
        }
    }

    /**
     * 插件启动时补一次「当前歌曲」查询。
     *
     * 宿主 1.19 的 `getCurrentMediaItem()` 需要 `LIBRARY_READ`。拿到真实 MediaItem 后，
     * 首曲也能读内嵌封面/歌词（不再依赖临时会话）。权限未授予或查询失败时静默降级，
     * 仍由 [onLyricsLinesReplayed] / 行回调的临时会话显示歌词。
     */
    fun requestCurrentSong(onReady: () -> Unit = {}) {
        val executor = ioExecutor
        try {
            executor.execute {
                val item = runCatching {
                    if (!WorkshopApi.manager.isPermissionGranted(PluginPermission.LIBRARY_READ)) {
                        null
                    } else {
                        WorkshopApi.playback.getCurrentMediaItem()
                    }
                }.getOrNull()
                if (item != null) {
                    onSongChanged(item)
                }
                onReady()
            }
        } catch (_: RejectedExecutionException) {
            // 插件刚好在停用
        }
    }

    val song: LyricSong? get() = songValue
    val songRevision: Long get() = songRevisionValue
    val lyricsState: LyricsState get() = lyricsStateValue
    val lyricsOrigin: LyricsOrigin get() = lyricsOriginValue
    val lyricsRevision: Long get() = lyricsRevisionValue
    val lines: List<LyricLine> get() = linesValue

    /** 整首歌词里是否至少有一句带翻译。解析时算一次，避免渲染线程逐帧全表扫描。 */
    val hasTranslation: Boolean get() = hasTranslationValue
    val playing: Boolean get() = playingValue

    /**
     * 「真的在播放吗」——[playing] 的进取版本，供「无播放隐藏」与位置外推使用。
     *
     * [playingValue] 只有宿主明确报「暂停」时才会翻成 false；切换音频设备后
     * 宿主可能既不停回调、又一直报「正在播放 + 位置不变」，[playingValue] 就永远
     * 是 true，无播放隐藏形同虚设。这里用「位置推进证据」兜底：
     * 超过 [PLAYBACK_STALE_NANOS] 没有任何推进证据，就当没在播放。
     *
     * 从不回调 onPositionUpdated 的老宿主维持旧行为（信 [playing] 本身）。
     */
    val playingEffective: Boolean get() {
        if (!playingValue) return false
        if (!seenPositionCallback) return true
        val evidence = playbackEvidenceAtNanos
        if (evidence == 0L) return true
        return nanoClock() - evidence <= PLAYBACK_STALE_NANOS
    }

    /**
     * 位置累计推进次数。显示沿用它区分**真播放**（位置连续推进）与
     * **假播放毛刺**（最多跳变 1 次就停）。
     */
    @Volatile
    var playbackAdvanceCount: Long = 0L
        private set

    /**
     * 引擎扰动抑制截止时刻（纳秒）；0 = 无扰动。
     *
     * 在 SPW 音频引擎界面切换输出设备时，播放状态机会在 1 秒内连打多发
     * （Ready/Idle/Buffering 连跳），并夹带 isPlaying=true 毛刺——这正是
     * 「暂停后切设备，歌词闪现一下又消失」的元凶。正常的暂停→播放最多
     * 零到一发状态变化，不会触发。
     */
    @Volatile
    var engineChurnUntilNanos: Long = 0L
        private set

    /** 平滑锚定的纠偏吸收比例：小纠偏只吸收 20%（锯齿缩 5 倍、轨迹连续）。 */
    private const val ANCHOR_SLEW = 0.2

    /** 纠偏量达到此值视为 seek / 换曲，硬对齐。 */
    private const val ANCHOR_SNAP_MS = 500L

    /** seek 确认窗口时长（观测自宿主行为：确认前会补发一发旧时钟）。 */
    private const val SEEK_ACK_WINDOW_NS = 2_500_000_000L

    /** 确认窗口内判定「旧时钟」的偏离容差。 */
    private const val SEEK_ACK_TOLERANCE_MS = 2_000L

    /** 播放速率估计（倍速适配）；外推 = 锚点 + 流逝 × rate。 */
    private val rateEstimator = PlaybackRateEstimator()

    /** seek 确认窗口：截止时刻前大幅偏离 seek 目标的回调是旧时钟尾巴，直接丢。 */
    @Volatile
    private var pendingSeekUntilNanos = 0L

    @Volatile
    private var pendingSeekMs = 0L

    /**
     * 宿主明确报过「暂停」。暂停期间推进回调不得翻转播放态、不得移动锚点——
     * 否则暂停后迟到的野回调会「推进即在播放」点亮状态再锚定，冻结失效。
     */
    @Volatile
    private var userPaused = false

    /** seek 后的首回调需要硬锚定（位置跳变不能当推进证据）。 */
    @Volatile
    private var seekPending = false

    /** 连续同值回调计数（≥2 判定「位置没在走」）。 */
    private var repeatCount = 0

    /** 最近一次任何位置回调的发到时刻（区分「回调断了」与「回调在来但不动」）。 */
    @Volatile
    private var lastCallbackAtNanos = 0L

    @Volatile
    private var lastStateChangeAt = 0L
    private var stateChangeBurst = 0

    /**
     * 播放证据是否「出生在引擎扰动平息之后」。
     *
     * 事件追踪（v1.1.5 的现场日志）显示：在 SPW 音频引擎界面切输出设备时，
     * 引擎会在约 80ms 内重建位置锚点，连打多发位置跳变——任何「次数型」
     * 判据（如推进 ≥2 次）都会被引擎抖动刷穿。而假播放的全部信号都诞生在
     * 状态机连打的窗口**之内**，真播放的证据则诞生在扰动平息**之后**。
     * 因此：扰动平息 400ms 内诞生的播放证据一律不认。
     */
    val playbackEvidenceTrusted: Boolean
        get() = playbackEvidenceAtNanos > lastStateChangeAt + 400_000_000L

    /** 播放状态机变化（Idle / Buffering / Ready / Ended）。 */
    fun onPlaybackStateChanged(state: PlaybackExtensionPoint.State) {
        if (state == PlaybackExtensionPoint.State.Idle) {
            // Idle 是状态机的常驻毛刺（现场日志：正常播放中也频繁出现），
            // 只软暂停（不闩 userPaused），下一发位置推进即可自愈
            onIsPlayingChanged(false, explicit = false)
        }
        val now = nanoClock()
        trace("state:" + state.name)
        synchronized(lock) {
            if (lastStateChangeAt != 0L && now - lastStateChangeAt <= 1_200_000_000L) {
                stateChangeBurst += 1
            } else {
                stateChangeBurst = 1
            }
            lastStateChangeAt = now
            if (stateChangeBurst >= 2) {
                engineChurnUntilNanos = now + 6_000_000_000L
                trace("churn-armed")
            }
        }
    }

    /**
     * 诊断追踪：只记事件类型与时间（不记歌词内容），追加到临时文件，
     * 超 128KB 自动清空。排查「切设备闪现」这类时序问题的现场记录。
     */
    internal fun trace(event: String) {
        try {
            val f = java.io.File(System.getProperty("java.io.tmpdir"), "spw-taskbar-lyrics-events.log")
            if (f.length() > 131_072) f.delete()
            f.appendText((System.currentTimeMillis() % 1_000_000_000).toString() + " " + event + "\n")
        } catch (_: Throwable) {}
    }

    val positionMs: Long get() = positionMsValue

    /**
     * 原子取「歌曲 + 歌词 + 状态」快照。
     *
     * 换曲时 songValue 与 linesValue 是分两次写的，渲染线程分两次读可能拼出
     * 「新歌封面 + 旧歌歌词」的混合帧；一次快照消除这个窗口。
     */
    fun contentSnapshot(): Triple<LyricSong?, List<LyricLine>, LyricsState> =
        synchronized(lock) { Triple(songValue, linesValue, lyricsStateValue) }

    /** 换曲。SPW 在歌词加载前会先调这里。 */
    fun onSongChanged(mediaItem: PlaybackExtensionPoint.MediaItem) {
        // 注意：1.18.x 的 MediaItem 只有 title/artist/album/albumArtist/path 五个字段，
        // 没有 id 也没有 duration，不要引用。
        val key = songKeyOf(mediaItem)
        val sameSong = songValue?.key == key

        synchronized(lock) {
            songValue = LyricSong(
                key = key,
                title = mediaItem.title,
                artist = mediaItem.artist,
                album = mediaItem.album,
                path = mediaItem.path
            )
            if (!sameSong) {
                songRevisionValue++
                accumulated.clear()
                linesValue = emptyList()
                hasTranslationValue = false
                lyricsOriginValue = LyricsOrigin.NONE
                lyricsStateValue = LyricsState.PENDING
                lyricsRevisionValue++
                // 真正换曲才清播放位置：SPW 切换音频设备等场合会对同一首歌重新走
                // onBeforeLoadLyrics，此时把位置清零会让歌词跳回上一句再走回来。
                positionMsValue = 0L
                lastPositionMs = -1L
                positionAdvancing = false
                hostLoadFinished = false
                staleLineGuardUntilMs = wallClock() + LINE_STALE_GUARD_MS
            }
            songChangedAtMs = wallClock()
        }

        if (!sameSong) {
            embeddedRetryCount = 0
            embeddedRetryAtMs = 0L
            loadEmbeddedAsync(key, mediaItem.path)
        } else if (lyricsOriginValue != LyricsOrigin.EMBEDDED &&
            lyricsOriginValue != LyricsOrigin.SIDECAR
        ) {
            // 同一首歌被重新加载、而之前没能解析出内嵌歌词：再试一次。
            // 走 [retryEmbeddedIfNeeded] 是为了复用同一套限流（宿主可能频繁回调这里）。
            retryEmbeddedIfNeeded()
        }
    }

    /** 当前行变化。内嵌/完整时间轴不可用时作为兜底数据源。 */
    fun onLyricLineUpdated(line: PlaybackExtensionPoint.LyricsLine?) {
        if (line == null) return
        // 换曲窗口内的行更新是上一首的残余（跨线程乱序送达），丢弃
        if (wallClock() < staleLineGuardUntilMs) return
        // 已经拿到完整时间轴时，忽略累加数据，避免两种来源混在一起
        if (lyricsOriginValue == LyricsOrigin.EMBEDDED || lyricsOriginValue == LyricsOrigin.SIDECAR) return

        val mapped = toLyricLine(line)

        synchronized(lock) {
            // 插件启动晚于首曲的 onBeforeLoadLyrics 时，song 是 null。
            // 这里补一个临时会话，让当前行和后续行能显示出来；
            // 宿主 1.19 的 onLyricsLinesUpdated 重放会补上更完整的时间轴。
            if (songValue == null) {
                songValue = provisionalSong()
                songRevisionValue++
                songChangedAtMs = wallClock()
                lyricsStateValue = LyricsState.READY
                lyricsOriginValue = LyricsOrigin.ACCUMULATED
                lyricsRevisionValue++
            }
            // 没有位置回调时，用当前行的开始时间当提示，先把它显示出来
            if (songValue?.key == PROVISIONAL_KEY && positionAtNanosValue == 0L) {
                positionMsValue = mapped.startMs
                positionAtNanosValue = nanoClock()
                lastPositionMs = mapped.startMs
            }
            if (accumulated[mapped.startMs] != mapped) {
                accumulated[mapped.startMs] = mapped
                val lines = accumulated.values.toList()
                linesValue = lines
                hasTranslationValue = anyTranslation(lines)
                lyricsOriginValue = LyricsOrigin.ACCUMULATED
                lyricsStateValue = LyricsState.READY
                lyricsRevisionValue++
            }
        }
    }

    /**
     * SPW 1.19+ 在插件启动/重新启用后异步重放的完整歌词时间轴。
     *
     * 这是「首曲没有歌词」的正解：首曲的 onBeforeLoadLyrics 可能在扩展注册前
     * 就发生过了，但宿主会把当前完整列表再推一次。此时拿不到 MediaItem，
     * 先用 [provisionalSong] 建一个临时会话，歌词即可显示（暂无封面）；
     * 下一次换曲的 onBeforeLoadLyrics 会把它替换成真实歌曲。
     */
    fun onLyricsLinesReplayed(lines: List<PlaybackExtensionPoint.LyricsLine>) {
        if (lines.isEmpty()) return
        val mapped = lines.map { toLyricLine(it) }
        synchronized(lock) {
            val provisional = songValue?.key == PROVISIONAL_KEY
            // 已经有真实歌曲：不覆盖插件自己的内嵌解析结果
            if (songValue != null && !provisional) return
            if (songValue == null) {
                songValue = provisionalSong()
                songRevisionValue++
                songChangedAtMs = wallClock()
            }
            accumulated.clear()
            for (line in mapped) accumulated[line.startMs] = line
            val timeline = accumulated.values.toList()
            linesValue = timeline
            hasTranslationValue = anyTranslation(timeline)
            lyricsOriginValue = LyricsOrigin.ACCUMULATED
            lyricsStateValue = LyricsState.READY
            lyricsRevisionValue++
        }
    }

    private fun provisionalSong(): LyricSong =
        LyricSong(PROVISIONAL_KEY, "", "", "", "")

    /** 把宿主的歌词行转成插件模型；没有字级数据时按字数合成。 */
    private fun toLyricLine(line: PlaybackExtensionPoint.LyricsLine): LyricLine {
        val cells = line.lyricsCells.map {
            LyricCell(it.startTime, it.endTime, it.text)
        }.ifEmpty {
            SyllableSynthesizer.synthesize(line.pureMainText, line.startTime, line.endTime)
        }
        return LyricLine(
            startMs = line.startTime,
            endMs = line.endTime,
            text = line.pureMainText,
            translation = line.pureSubText?.takeIf { it.isNotBlank() },
            cells = cells
        )
    }

    /**
     * 判定「确实没有歌词」。
     *
     * SPW 不会明确告知加载失败，所以只能用时间窗推断：
     * 换曲后超过窗口仍没有任何来源的歌词，就认为没有。
     */
    fun onSongSettled(): Boolean {
        val changed = synchronized(lock) {
            if (lyricsStateValue != LyricsState.PENDING || accumulated.isNotEmpty()) {
                return@synchronized false
            }
            val waited = wallClock() - songChangedAtMs
            // 快速通道：宿主明确说「这首歌的歌词加载完了」而我们这边仍一无所有，
            // 就是「确认无歌词」（纯音乐）——不必干等满 PENDING_GRACE_MS。
            // 留一小段宽限给迟到的歌词推送。
            val confirmed = hostLoadFinished && waited >= FAST_SETTLE_GRACE_MS
            if (confirmed || waited >= PENDING_GRACE_MS) {
                lyricsStateValue = LyricsState.NONE
                lyricsOriginValue = LyricsOrigin.NONE
                lyricsRevisionValue++
                true
            } else {
                false
            }
        }
        // 翻转了才叫醒渲染线程：状态没变时的调用（每秒的位置回调）不产生唤醒
        if (changed) {
            settleListener()
        }
        return changed
    }

    /**
     * 宿主报告这首歌的歌词加载流程结束（有或没有都算）。
     *
     * 这是「确认无歌词」的确定性信号：纯音乐的「无歌词」提示靠它秒出，
     * 而不是靠时间窗猜。[mediaItem] 用来丢弃换曲竞态下的过期回调。
     */
    fun onLyricsLoadFinished(mediaItem: PlaybackExtensionPoint.MediaItem) {
        synchronized(lock) {
            val current = songValue ?: return
            if (songKeyOf(mediaItem) != current.key) return
            hostLoadFinished = true
        }
        if (lyricsState == LyricsState.PENDING && !onSongSettled()) {
            // 宽限还没到：到点自己来收一次，不能干等下一次位置回调（1Hz）——
            // 那会把提示的出现拖后整整一秒。
            settleScheduler(FAST_SETTLE_GRACE_MS + 50) { onSongSettled() }
        }
    }

    fun onIsPlayingChanged(isPlaying: Boolean, explicit: Boolean = true) {
        rateEstimator.discontinuity()
        // 暂停→恢复时，positionAtNanosValue 还停在暂停前最后一次位置回调的时刻。
        // 不刷新的话，estimatedPositionMs() 会把整段暂停时间也算进外推
        // （被 MAX_EXTRAPOLATION_MS 截到 2 秒），歌词会先跳两秒再被下一次回调拽回来。
        if (isPlaying && !playingValue) {
            val now = nanoClock()
            positionAtNanosValue = now
            // 恢复播放算「在播放」的证据：给停滞判定一个新鲜起点，
            // 等真实的位置推进来接力，避免恢复后歌词迟迟不出现。
            playbackEvidenceAtNanos = now
        }
        val wasPlaying = playingValue
        playingValue = isPlaying
        // 「显式暂停」只认 true→false 的转换：宿主初始化/中性态的 false 不是
        // 用户暂停，不能闩住「推进即在播放」的自愈（插件中途安装时靠它补状态）
        // userPaused 只认真实 isPlaying 回调的 true→false；状态机 Idle 毛刺
        // （explicit=false，正常播放中成对出现——现场日志实锤）不许闩锁，
        // 否则一次毛刺就把「推进即在播放」的自愈锁死，显隐随之翻车
        userPaused = if (isPlaying) false else if (explicit) wasPlaying else userPaused
    }

    fun onPositionUpdated(position: Long) {
        val now = nanoClock()
        // seek 确认窗口（约 2.5s，容差 2s）：SPW 会在 seek 确认前补发一发旧时钟，
        // 窗口内大幅偏离 seek 目标的回调直接丢弃，免得画面被拽回旧位置。
        if (pendingSeekUntilNanos != 0L && now < pendingSeekUntilNanos &&
            kotlin.math.abs(position - pendingSeekMs) > SEEK_ACK_TOLERANCE_MS
        ) {
            return
        }
        pendingSeekUntilNanos = 0L
        val isSeek = seekPending
        seekPending = false
        // 推进判定：seek 的首回调不算推进（位置会跳变）；重复回调清零计数
        val advanced = !isSeek && lastPositionMs >= 0 && position != lastPositionMs
        if (advanced) {
            repeatCount = 0
        } else if (!isSeek && lastPositionMs >= 0) {
            repeatCount += 1
        } else {
            repeatCount = 0
        }
        lastPositionMs = position
        seenPositionCallback = true
        lastCallbackAtNanos = now
        if (advanced) {
            // 「推进即在播放」只在未被显式暂停时成立：暂停后迟到的野回调
            // 不许借推进翻转播放态（否则暂停冻结失效）
            if (!playingValue && !userPaused) {
                playingValue = true
            }
            playbackEvidenceAtNanos = now
            playbackAdvanceCount += 1
        }
        // 单次同值回调 = 位置取整/量化抖动（没走满一格），继续外推、不碰锚点；
        // 连续两次同值才认定「位置真没在走」（暂停、假播放），冻结外推。
        // （旧行为遇一次同值就冻结 1 秒，锯齿卡顿的来源之一。）
        positionAdvancing = advanced || repeatCount < 2

        when {
            // seek：硬锚定（含暂停中的拖动进度），并断开速率样本连续性
            isSeek -> {
                rateEstimator.discontinuity()
                positionMsValue = position
                positionAtNanosValue = now
            }
            // 暂停冻结：**任何**回调都不许移动锚点、抖动画面（锚点未初始化时采纳一次）
            userPaused || !playingValue -> {
                if (positionAtNanosValue == 0L) {
                    positionMsValue = position
                    positionAtNanosValue = now
                }
            }
            // 正常推进：采样速率 + 平滑锚定（消除 1Hz 回调的硬回拽锯齿与平均滞后）
            advanced -> {
                rateEstimator.onAdvance(position, now)
                smoothAnchor(position, now)
            }
            // 连续停滞 / 锚点未初始化：硬锚定；单次量化重复且在播放：不碰锚点。
            repeatCount >= 2 || positionAtNanosValue == 0L -> {
                positionMsValue = position
                positionAtNanosValue = now
            }
        }
        // 顺带兜一次内嵌歌词：没拿到就会停在「累加模式」，第二行永远是空的
        retryEmbeddedIfNeeded()
    }

    /**
     * 平滑锚定（用户反馈：不够顺滑、略微滞后）。
     *
     * SPW 的位置回调 1Hz 一发，直接硬锚定会在每发回调把外推线拽回报告值；
     * 而报告普遍比真实播放滞后一拍（管线延迟 / 位置取整）——每秒一次的
     * 「回拽」造成肉眼可见的锯齿，拽回后从滞后的锚点起步又形成平均滞后。
     *
     * 这里只吸收纠偏量的 [ANCHOR_SLEW]（20%）：锯齿幅度缩小 5 倍、轨迹连续，
     * 同时保留对真实漂移的持续校正；报告滞后的一拍不再拖住时间轴（外推线
     * 保持在报告值前方约 80% 滞后量处，更贴近真实演唱）。
     * 大跳变（≥ [ANCHOR_SNAP_MS]）视为 seek，硬对齐。
     */
    private fun smoothAnchor(position: Long, now: Long) {
        val at = positionAtNanosValue
        if (at == 0L) {
            positionMsValue = position
            positionAtNanosValue = now
            return
        }
        val expected = positionMsValue + ((now - at) / 1_000_000.0 * rateEstimator.rate).toLong()
        val delta = position - expected
        if (kotlin.math.abs(delta) >= ANCHOR_SNAP_MS) {
            positionMsValue = position
        } else {
            positionMsValue = expected + (delta * ANCHOR_SLEW).toLong()
        }
        positionAtNanosValue = now
    }

    /**
     * 跳转。位置会跳变，不能当成「正在播放」的证据，所以先清掉上一次位置。
     */
    fun onSeekTo(position: Long) {
        lastPositionMs = -1L
        seekPending = true
        rateEstimator.discontinuity()
        onPositionUpdated(position)
        // 确认窗口登记（必须在内部调用**之后**：否则 seek 自己那发回调就把窗口清了）
        pendingSeekMs = position
        pendingSeekUntilNanos = nanoClock() + SEEK_ACK_WINDOW_NS
        // seek 后到下一次「推进」证据之间也允许外推，否则拖动进度条后
        // 歌词会停一秒多才开始动。
        positionAdvancing = true
    }

    /**
     * 估算的当前播放位置（毫秒）。
     *
     * SPW 的 `onPositionUpdated` **每秒才回调一次**，直接用会在任务栏上一秒一跳。
     * 这里按两次回调之间的真实流逝时间外推，得到平滑的进度。
     *
     * 上限 [MAX_EXTRAPOLATION_MS] 是必要的：万一宿主在播放中被卡住不再回调，
     * 没有这个上限位置会一直往前跑，歌词会飘到歌曲结尾。
     */
    fun estimatedPositionMs(): Long {
        val base = positionMsValue
        // 两个前提缺一不可：
        // · playingEffective——播放证据过期（切音频设备后的「假播放」）就当没在播放；
        // · positionAdvancing——宿主连续报同一个位置就是在说「没在走」，再外推
        //   就会在回调间隙往前飘、又被拽回，歌词反复横跳。
        if (!playingValue) {
            return base
        }
        // 冻结判定只认「回调仍在来、但位置连续不动」（切设备假播放，位置真停）；
        // 回调干旱（宿主偶发跳发/合并回调）绝不冻结——冻结再蹦回来会让换行
        // 迟到近一秒、新行带着错误扫描状态滚入（现场实锤：あぶく 迟到 1003ms）。
        val callbacksFresh = lastCallbackAtNanos != 0L &&
            nanoClock() - lastCallbackAtNanos <= 1_500_000_000L
        if (callbacksFresh && !positionAdvancing) {
            return base
        }
        val at = positionAtNanosValue
        if (at == 0L) {
            return base
        }
        val elapsed = (nanoClock() - at) / 1_000_000L
        if (elapsed <= 0L) {
            return base
        }
        // 速率感知外推：倍速播放时位置推进快于墙钟，乘 rate 才贴唱
        val scaled = (elapsed * rateEstimator.rate).toLong()
        return base + scaled.coerceAtMost(MAX_EXTRAPOLATION_MS)
    }

    fun clear() {
        synchronized(lock) {
            songValue = null
            lyricsStateValue = LyricsState.NONE
            lyricsOriginValue = LyricsOrigin.NONE
            accumulated.clear()
            linesValue = emptyList()
            hasTranslationValue = false
            playingValue = false
            positionMsValue = 0L
            positionAtNanosValue = 0L
            songChangedAtMs = 0L
            lastPositionMs = -1L
            playbackEvidenceAtNanos = 0L
            positionAdvancing = false
            seenPositionCallback = false
            hostLoadFinished = false
            staleLineGuardUntilMs = 0L
            settleListener = {}
            settleScheduler = defaultSettleScheduler
            embeddedRetryCount = 0
            embeddedRetryAtMs = 0L
            seekPending = false
            repeatCount = 0
            userPaused = false
            pendingSeekUntilNanos = 0L
            pendingSeekMs = 0L
            rateEstimator.reset()
            songRevisionValue++
            lyricsRevisionValue++
        }
        synchronized(memoryCache) { memoryCache.clear() }
        ioExecutor.shutdownNow()
    }

    /** 稳定的歌曲标识：优先文件路径，其次标题+歌手+专辑。 */
    fun songKeyOf(mediaItem: PlaybackExtensionPoint.MediaItem): String {
        val source = if (mediaItem.path.isNotBlank()) {
            "path:" + mediaItem.path
        } else {
            "meta:" + mediaItem.title + "|" + mediaItem.artist + "|" + mediaItem.album
        }
        return sha256Prefix(source)
    }

    // ── 内嵌解析 ────────────────────────────────────────────────────────────

    private fun loadEmbeddedAsync(key: String, path: String, force: Boolean = false) {
        if (path.isBlank()) {
            return
        }

        if (!force) {
            synchronized(memoryCache) {
                memoryCache[key]?.let { cached ->
                    // 空结果不进缓存，所以这里命中就一定是有内容的
                    applyLines(key, cached, LyricsOrigin.EMBEDDED)
                    return
                }
            }
        }

        val executor = ioExecutor
        try {
            executor.execute {
                val audioFile = File(path)
                if (!audioFile.isFile) {
                    return@execute
                }

                val parsed = parseFrom(audioFile)

                // ⚠️ 解析结果为空时**不要**写缓存：读取可能会因为文件被占用、标签解析异常
                // 而偶发失败，缓存了空结果就等于这首歌以后永远没有内嵌时间轴了。
                if (parsed.lines.isNotEmpty()) {
                    synchronized(memoryCache) { memoryCache[key] = parsed.lines }
                }
                applyLines(key, parsed.lines, parsed.origin)
            }
        } catch (_: RejectedExecutionException) {
            // 插件刚好在停用：任务丢掉即可，下次启用会重新解析
        }
    }

    /**
     * 内嵌歌词没拿到时的兜底重试（由每秒的位置回调驱动）。
     *
     * 症状很具体：某些歌会一直停在 [LyricsOrigin.ACCUMULATED]——宿主只把**当前行**
     * 推过来，下一句要等它变成当前行才知道，于是第二行永远是空的；切到下一首再切回来
     * 会重新加载一次，看起来就"好了"。
     *
     * 这里不再指望用户去切歌：最多重试 [MAX_EMBEDDED_RETRY] 次、每次间隔 4 秒，
     * 拿到完整时间轴后自然停止（来源变成 EMBEDDED）。
     */
    private fun retryEmbeddedIfNeeded() {
        if (lyricsOriginValue == LyricsOrigin.EMBEDDED || lyricsOriginValue == LyricsOrigin.SIDECAR) {
            return
        }
        val song = songValue ?: return
        if (song.path.isBlank()) {
            return
        }
        if (embeddedRetryCount >= MAX_EMBEDDED_RETRY) {
            return
        }
        val now = wallClock()
        if (embeddedRetryAtMs != 0L && now - embeddedRetryAtMs < EMBEDDED_RETRY_INTERVAL_MS) {
            return
        }
        embeddedRetryAtMs = now
        embeddedRetryCount++
        loadEmbeddedAsync(song.key, song.path, force = true)
    }

    /**
     * 逐字节奏自适应开关（设置项 typography.adaptiveWordTiming）。
     * 由 PluginSettings.snapshot() 在配置读取时同步。
     */
    @Volatile
    var adaptiveWordTiming: Boolean = true

    private class ParseResult(val lines: List<LyricLine>, val origin: LyricsOrigin)

    private fun parseFrom(audioFile: File): ParseResult {
        // 1) 内嵌标签
        try {
            val embedded = EmbeddedLyrics.read(audioFile)
            if (!embedded.isNullOrBlank()) {
                val lines = LrcParser.parse(embedded, adaptiveTempo = adaptiveWordTiming)
                if (lines.isNotEmpty()) {
                    return ParseResult(lines, LyricsOrigin.EMBEDDED)
                }
            }
        } catch (_: Throwable) {
            // 解析失败继续尝试下一种来源
        }

        // 2) 同目录 .lrc（实测本机为 0，保留作兜底）
        try {
            val sidecar = EmbeddedLyrics.readSidecar(audioFile)
            if (!sidecar.isNullOrBlank()) {
                val lines = LrcParser.parse(sidecar, adaptiveTempo = adaptiveWordTiming)
                if (lines.isNotEmpty()) {
                    return ParseResult(lines, LyricsOrigin.SIDECAR)
                }
            }
        } catch (_: Throwable) {
        }

        // 3) 都没有 → 交给累加兜底
        return ParseResult(emptyList(), LyricsOrigin.NONE)
    }

    private fun applyLines(key: String, lines: List<LyricLine>, origin: LyricsOrigin) {
        synchronized(lock) {
            // 期间可能已经换歌，丢弃过期结果
            if (songValue?.key != key) {
                return
            }
            if (lines.isEmpty()) {
                // 保持 PENDING，让累加兜底有机会补上
                return
            }
            linesValue = lines
            hasTranslationValue = anyTranslation(lines)
            lyricsOriginValue = origin
            lyricsStateValue = LyricsState.READY
            lyricsRevisionValue++
            embeddedRetryCount = 0
        }
    }

    private fun anyTranslation(lines: List<LyricLine>): Boolean =
        lines.any { !it.translation.isNullOrBlank() }

    private fun sha256Prefix(value: String): String = try {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX[b ushr 4]).append(HEX[b and 0x0F])
        }
        sb.toString()
    } catch (_: Throwable) {
        Integer.toHexString(value.hashCode())
    }

    private const val PENDING_GRACE_MS = 5000L
    /**
     * 「宿主已确认加载完成」的快速判定宽限：给迟到的歌词推送留一小段时间，
     * 到点仍一无所有就判无歌词。纯音乐的提示延迟约等于这个值 + 300ms 淡入。
     */
    internal const val FAST_SETTLE_GRACE_MS = 300L

    /** 换曲后丢弃迟到行回调的窗口。足够覆盖跨线程回调的乱序，不至于误伤新歌自己的行。 */
    internal const val LINE_STALE_GUARD_MS = 400L

    /** 延迟补检的默认调度：短命守护线程，到点跑一次判定。 */
    private val defaultSettleScheduler: (Long, () -> Unit) -> Unit = { delayMs, block ->
        Thread({
            try {
                Thread.sleep(delayMs)
            } catch (_: InterruptedException) {
                return@Thread
            }
            block()
        }, "spw-taskbar-lyrics-settle").apply {
            isDaemon = true
            start()
        }
    }

    /** 延迟补检调度器；测试可替换。 */
    internal var settleScheduler: (Long, () -> Unit) -> Unit = defaultSettleScheduler

    /** 判定状态翻转时的回调（唤醒渲染线程）；由 PluginRuntime 挂上。 */
    @Volatile
    internal var settleListener: () -> Unit = {}

    /** 「真的在播放」证据的保质期：超过这个时间没有任何位置推进，就视为没在播放。 */
    internal const val PLAYBACK_STALE_NANOS = 3_000_000_000L

    /**
     * 宿主没有给出 MediaItem 时的临时会话 key（首曲启动竞态）。
     * 真实歌曲的 key 是路径/元数据的 SHA-256，不会与它撞。
     */
    private const val PROVISIONAL_KEY = "provisional-current"

    /** 内存里最多留多少首歌的完整时间轴。8 首约等于一张专辑。 */
    private const val MEMORY_CACHE_ENTRIES = 8

    /** 内嵌歌词失败后的重试节奏：每 4 秒一次，最多 5 次（约 20 秒后放弃）。 */
    private const val EMBEDDED_RETRY_INTERVAL_MS = 4_000L
    private const val MAX_EMBEDDED_RETRY = 5

    /** 位置外推上限：超过这个时长就认为回调已经停了，不再往前推。 */
    private const val MAX_EXTRAPOLATION_MS = 2000L
    private val HEX = "0123456789abcdef".toCharArray()
}
