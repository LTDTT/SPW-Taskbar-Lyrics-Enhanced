@file:OptIn(UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import com.xuncorp.spw.workshop.api.PlaybackExtensionPoint
import com.xuncorp.spw.workshop.api.PluginPermission
import com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.hiki.spwtaskbarlyricsenhanced.Diag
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

    /**
     * 播放速率估计（倍速播放时外推用）。
     *
     * 以前这个类写了但**从没被调用过**：外推永远按 1x 算，1.25x/1.5x 播放时
     * 位置在两次宿主回调之间越走越慢，逐字高亮表现为「略微跟不上唱」，
     * 每秒回调时再猛跳一下。现在按实测速率外推。
     */
    private val rateEstimator = PlaybackRateEstimator()

    /**
     * 显示时钟的误差补偿（毫秒）。
     *
     * 宿主位置回调是粗粒度的（约 1 秒一次，倍速下更是"跳着走"），而文字高亮是
     * 逐帧的。如果每次回调都把显示位置**硬按**回宿主给的值，就会看到高亮先被
     * 拽回去、下一帧再追上来——用户反馈的"偶尔闪现"。
     *
     * 这里把"外推值 vs 回调值"的差记成补偿，按 [BIAS_TAU_MS] 指数衰减到 0：
     * 回调那一刻显示位置保持连续，随后几百毫秒内悄悄对齐真实时间轴。
     */
    @Volatile private var displayBiasMs: Double = 0.0
    @Volatile private var displayBiasAtNanos: Long = 0L

    /** 最近一次返回给渲染线程的位置：播放中不允许倒退（倒退就是"闪现"）。 */
    @Volatile private var lastShownPositionMs: Long = Long.MIN_VALUE
    @Volatile private var songChangedAtMs: Long = 0L

    /**
     * 距最近一次换曲过去了多少毫秒。
     *
     * 渲染器用它判断「现在是不是正在换曲」：宿主换曲时会先报 Idle
     * （连带 isPlaying=false），若据此走无播放隐藏，就会先淡出再淡入，
     * 观感是「点歌后卡一下才出现」。
     */
    val sinceSongChangeMs: Long get() = wallClock() - songChangedAtMs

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
     * 本次插件启用以来是否**真的播放过**。
     *
     * 用处：刚启动、还没播任何东西时，宿主也会推歌词行 / 位置 0，
     * 渲染器如果照常出帧，就会「打开播放器时任务栏闪一下歌词然后消失」。
     * 只有见过真正的播放（宿主报 isPlaying=true 或位置在推进），才允许出画面。
     */
    @Volatile
    var hasPlayedEver: Boolean = false
        private set

    /**
     * 用户**显式**暂停的时刻（纳秒）；0 = 不是显式暂停。
     *
     * 与状态机的 Idle/Buffering 毛刺区分开：后者仍走 1.2s 宽限，
     * 前者要让画面立刻淡出（用户按了暂停却等 1.2s 才消失，观感就是"卡了一下"）。
     */
    @Volatile
    var userPausedAtNanos: Long = 0L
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
        Diag.mark("state", state.name)
        if (state == PlaybackExtensionPoint.State.Idle) {
            // ⚠️ 这里不能走 [onIsPlayingChanged]：那条路会把「显式暂停」标记打上，
            // 而 Idle 只是状态机的毛刺（缓冲、切输出设备都会连打）。毛刺仍走
            // 渲染器的 1.2s 宽限，只有用户真的按暂停才立即淡出。
            setPlaying(false)
        }
        val now = nanoClock()
        // ⚠️ 换曲本身就会连打 Idle → Buffering → Ready（1 秒内三次状态变化），
        // 而那正是「引擎扰动」的形态。若不区分，每次点歌都会把扰动抑制武装 6 秒，
        // 渲染器的显示沿因此被压住，直到位置证据过 400ms 变可信才放行——
        // 现场表现就是「新歌词闪一下 → 空白约 1 秒 → 再出现」。
        // 所以：换曲窗口内不为扰动计时，并顺手解除上一首残留的抑制。
        val switching = wallClock() - songChangedAtMs <= CHURN_EXEMPT_AFTER_SWITCH_MS
        synchronized(lock) {
            if (switching) {
                stateChangeBurst = 0
                engineChurnUntilNanos = 0L
                lastStateChangeAt = now
            } else {
                if (lastStateChangeAt != 0L && now - lastStateChangeAt <= 1_200_000_000L) {
                    stateChangeBurst += 1
                } else {
                    stateChangeBurst = 1
                }
                lastStateChangeAt = now
                if (stateChangeBurst >= 2) {
                    engineChurnUntilNanos = now + 6_000_000_000L
                }
            }
        }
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
                // 换曲不是"引擎扰动"：顺手解除上一首可能残留的抑制，
                // 否则新歌的显示沿会被压住（见 onPlaybackStateChanged 的说明）。
                engineChurnUntilNanos = 0L
                stateChangeBurst = 0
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
            Diag.mark(
                "song.change",
                "key=${key.take(8)} path=${if (mediaItem.path.isBlank()) "EMPTY" else "ok"}"
            )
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
        Diag.count("host.line")
        // 换曲窗口内的行更新是上一首的残余（跨线程乱序送达），丢弃
        if (wallClock() < staleLineGuardUntilMs) return
        // 已经拿到完整时间轴时，忽略累加数据，避免两种来源混在一起
        if (lyricsOriginValue == LyricsOrigin.MANUAL ||
        lyricsOriginValue == LyricsOrigin.EMBEDDED || lyricsOriginValue == LyricsOrigin.SIDECAR
    ) return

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

    /**
     * 用宿主 1.20 的 `Playback.isPlaying()` 补一次播放状态。
     *
     * 宿主偶发漏掉 `onIsPlayingChanged(true)`（启动/换设备/换曲后），
     * 只靠回调会出现"明明在播却按无播放隐藏"。旧宿主没有这个 API 时返回 false。
     *
     * @return 是否真的修正了状态
     */
    fun resyncPlayingFromHost(): Boolean {
        val host = io.github.hiki.spwtaskbarlyricsenhanced.HostCapabilities.hostIsPlaying()
            ?: return false
        if (host && !playingEffective) {
            Diag.mark("playing.resync", "host=true")
            onIsPlayingChanged(true)
            return true
        }
        return false
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        // 暂停→恢复时，positionAtNanosValue 还停在暂停前最后一次位置回调的时刻。
        // 不刷新的话，estimatedPositionMs() 会把整段暂停时间也算进外推
        // （被 MAX_EXTRAPOLATION_MS 截到 2 秒），歌词会先跳两秒再被下一次回调拽回来。
        if (isPlaying) {
            hasPlayedEver = true
            userPausedAtNanos = 0L
            Diag.mark("playing", "true")
            if (!playingValue) {
                val now = nanoClock()
                positionAtNanosValue = now
                // 恢复播放算「在播放」的证据：给停滞判定一个新鲜起点，
                // 等真实的位置推进来接力，避免恢复后歌词迟迟不出现。
                playbackEvidenceAtNanos = now
            }
        } else {
            // 暂停瞬间把显示位置冻结在"最后画到的位置"。
            // 宿主最后一次位置回调通常比画面晚几百毫秒（外推补出来的那一段），
            // 直接回落到 positionMsValue 会让逐字高亮往回跳一大截。
            val shown = lastShownPositionMs
            if (shown != Long.MIN_VALUE && shown > positionMsValue) {
                positionMsValue = shown
            }
            positionAtNanosValue = nanoClock()
            rateEstimator.discontinuity()
            displayBiasMs = 0.0
            // ⚠️ 宿主在**换曲时也会报一次 isPlaying=false**（状态机 Idle 那条路径）。
            // 那不是用户按暂停，但打上「显式暂停」标记会让渲染器**立刻淡出**，
            // 新歌就绪后再淡入——观感正是「点歌后卡一下才出现」。
            // 所以换曲窗口内的暂停信号一律不标；窗口外（真的按了暂停）才标。
            val sinceSwitch = wallClock() - songChangedAtMs
            if (sinceSwitch < SWITCH_PAUSE_WINDOW_MS) {
                Diag.mark("playing", "false(switch ${sinceSwitch}ms, not user pause)")
            } else {
                userPausedAtNanos = nanoClock()
                Diag.mark("playing", "false(user pause)")
            }
        }
        playingValue = isPlaying
    }

    /** 只改播放值，不标记「显式暂停」（状态机毛刺走这条）。 */
    private fun setPlaying(value: Boolean) {
        if (value) {
            hasPlayedEver = true
            userPausedAtNanos = 0L
        }
        playingValue = value
    }

    fun onPositionUpdated(position: Long) {
        // 插件启动时可能错过 onIsPlayingChanged(true)。位置在推进，说明确实在播放。
        // 暂停时宿主即使继续回调，位置也是同一个值，不会误判。
        //
        // ⚠️ 但"位置变了"不一定是播放：暂停状态下拖进度条、点宿主歌词跳句，
        // 宿主会连续回调**不同**的位置。这时必须听宿主的权威 isPlaying，否则会被
        // 当成播放证据：逐字动画跑起来，几秒后播放证据过期，位置又弹回暂停处。
        val hostPlaying = io.github.hiki.spwtaskbarlyricsenhanced.HostCapabilities.hostIsPlaying()
        val advanced = lastPositionMs >= 0 && position != lastPositionMs
        lastPositionMs = position
        seenPositionCallback = true
        Diag.count(
            when {
                !advanced -> "pos.same"
                hostPlaying == false -> "pos.seek"
                else -> "pos.advance"
            }
        )
        if (advanced && hostPlaying != false) {
            if (!playingValue) {
                playingValue = true
            }
            hasPlayedEver = true
            userPausedAtNanos = 0L
            playbackEvidenceAtNanos = nanoClock()
            playbackAdvanceCount += 1
        }
        // 同值回调 = 宿主在说「位置没在走」（暂停、切音频设备后的假播放态）。
        // 此时绝不能继续外推：估算位置会在两次回调之间往前飘、又被下一次回调拽回，
        // 表现就是「歌词反复滚到下一句再跳回上一句」。
        val nowNs = nanoClock()
        val wasAdvancing = positionAdvancing
        val prevAt = positionAtNanosValue
        val predicted = if (wasAdvancing && prevAt != 0L) {
            positionMsValue +
                ((nowNs - prevAt) / 1_000_000.0 * rateEstimator.rate).toLong()
        } else {
            positionMsValue
        }
        // 暂停中跳到别处：不要把显示时钟往前推，否则逐字高亮会"演"一遍再弹回
        positionAdvancing = advanced && hostPlaying != false
        if (advanced) {
            rateEstimator.onAdvance(position, nowNs)
        } else {
            // 同值 = 暂停 / 换音频设备后的假播放：速率样本不可信
            rateEstimator.discontinuity()
        }
        // 暂停期间宿主仍会每秒回调「同一个」位置：那是旧值，不能把画面拽回去
        // （seek 会先把 lastPositionMs 清成 -1 并清掉显示位置，所以不受这条影响）。
        val pausedHold = !advanced && hostPlaying == false &&
            lastShownPositionMs != Long.MIN_VALUE && position < lastShownPositionMs
        val appliedPosition = if (pausedHold) lastShownPositionMs else position
        if (advanced) {
            val error = (position - predicted).toDouble()
            if (kotlin.math.abs(error) <= CLOCK_RESYNC_MS) {
                // 小偏差：让显示时钟保持连续，偏差随后指数衰减
                displayBiasMs = -error
                displayBiasAtNanos = nowNs
                if (predicted > lastShownPositionMs) lastShownPositionMs = predicted
            } else {
                // seek / 换曲 / 时间轴突变：直接对齐
                displayBiasMs = 0.0
                lastShownPositionMs = position
            }
        }
        positionMsValue = appliedPosition
        // 顺带兜一次内嵌歌词：没拿到就会停在「累加模式」，第二行永远是空的
        retryEmbeddedIfNeeded()
        // 记下这次的系统时刻：SPW 每秒才回调一次，两次之间要靠外推补出平滑进度
        positionAtNanosValue = nowNs
    }

    /**
     * 跳转。位置会跳变，不能当成「正在播放」的证据，所以先清掉上一次位置。
     */
    fun onSeekTo(position: Long) {
        lastPositionMs = -1L
        rateEstimator.discontinuity()
        displayBiasMs = 0.0
        lastShownPositionMs = Long.MIN_VALUE
        onPositionUpdated(position)
        // seek 后到下一次「推进」证据之间也允许外推，否则拖动进度条后
        // 歌词会停一秒多才开始动。但暂停时不能外推：停在用户选定的位置。
        val hostPlaying = io.github.hiki.spwtaskbarlyricsenhanced.HostCapabilities.hostIsPlaying()
        positionAdvancing = if (hostPlaying != null) hostPlaying else true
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
        if (!playingEffective || !positionAdvancing) {
            displayBiasMs = 0.0
            lastShownPositionMs = base
            return base
        }
        val at = positionAtNanosValue
        if (at == 0L) {
            return base
        }
        val now = nanoClock()
        val elapsed = (now - at) / 1_000_000.0
        // 回调刚到达（elapsed == 0）时也要把补偿算进去，否则那一帧会先跳回宿主值
        val capped = elapsed.coerceIn(0.0, MAX_EXTRAPOLATION_MS.toDouble())
        var bias = 0.0
        if (displayBiasMs != 0.0) {
            val since = (now - displayBiasAtNanos) / 1_000_000.0
            bias = displayBiasMs * kotlin.math.exp(-since / BIAS_TAU_MS)
        }
        // 倍速播放时要按实测速率外推，否则两次宿主回调之间会持续落后
        var value = base + (capped * rateEstimator.rate).toLong() + bias.toLong()
        // 播放中不允许倒退：倒退在高亮上就是"闪回去"
        if (lastShownPositionMs != Long.MIN_VALUE && value < lastShownPositionMs) {
            value = lastShownPositionMs
        }
        lastShownPositionMs = value
        return value
    }

    fun clear() {
        synchronized(lock) {
            songValue = null
            lyricsStateValue = LyricsState.NONE
            lyricsOriginValue = LyricsOrigin.NONE
            accumulated.clear()
            rateEstimator.reset()
            displayBiasMs = 0.0
            lastShownPositionMs = Long.MIN_VALUE
            linesValue = emptyList()
            hasTranslationValue = false
            playingValue = false
            hasPlayedEver = false
            userPausedAtNanos = 0L
            playbackAdvanceCount = 0L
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
                    Diag.mark("load.cache", "lines=${cached.size}")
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
                    Diag.mark("load.miss", "file missing")
                    return@execute
                }

                val startedAt = System.currentTimeMillis()
                val parsed = parseFrom(audioFile, key)
                Diag.mark(
                    "load.done",
                    "ms=${System.currentTimeMillis() - startedAt} lines=${parsed.lines.size} origin=${parsed.origin}"
                )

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
     * 手动指定/清除歌词文件后重载当前歌曲。
     *
     * 直接复用 [loadEmbeddedAsync] 的 force 分支：清掉内存缓存、按新来源重新解析，
     * 并让修订号前进，渲染线程下一帧就会用上新歌词。
     */
    fun reloadCurrentLyrics() {
        val song = songValue ?: return
        synchronized(memoryCache) { memoryCache.remove(song.key) }
        embeddedRetryCount = 0
        embeddedRetryAtMs = 0L
        lyricsRevisionValue++
        loadEmbeddedAsync(song.key, song.path, force = true)
    }

    /** 手动歌词文件是否可用（设置页按钮与诊断用）。 */
    fun currentManualLyricFile(): File? = SongLyricFiles.get(songValue?.key)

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
        if (lyricsOriginValue == LyricsOrigin.MANUAL ||
            lyricsOriginValue == LyricsOrigin.EMBEDDED ||
            lyricsOriginValue == LyricsOrigin.SIDECAR
        ) {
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

    /** 歌词来源优先级（设置项 general.lyricSource）。 */
    @Volatile
    var lyricSourcePreference: LyricSourcePreference = LyricSourcePreference.AUTO

    internal class ParseResult(val lines: List<LyricLine>, val origin: LyricsOrigin)

    internal fun parseFrom(audioFile: File, songKey: String? = null): ParseResult {
        // 0) 用户手动指定的歌词文件：优先级最高（内嵌标签写错时唯一的补救入口）
        val manual = SongLyricFiles.get(songKey)
        if (manual != null) {
            try {
                val lines = LrcParser.parse(manual.readText(), adaptiveTempo = adaptiveWordTiming)
                if (lines.isNotEmpty()) {
                    return ParseResult(lines, LyricsOrigin.MANUAL)
                }
            } catch (_: Throwable) {
                // 文件被删/没权限：退回其余来源
            }
        }

        // 1) 按用户选的优先级依次尝试：内嵌标签 / 同名 .lrc。
        // 某一种读失败或解析出空结果就换下一种，都不行才交给累加兜底。
        for (origin in lyricSourcePreference.order()) {
            try {
                val raw = when (origin) {
                    LyricsOrigin.EMBEDDED -> EmbeddedLyrics.read(audioFile)
                    LyricsOrigin.SIDECAR -> EmbeddedLyrics.readSidecar(audioFile)
                    else -> null
                }
                if (!raw.isNullOrBlank()) {
                    val lines = LrcParser.parse(raw, adaptiveTempo = adaptiveWordTiming)
                    if (lines.isNotEmpty()) {
                        return ParseResult(lines, origin)
                    }
                }
            } catch (_: Throwable) {
                // 解析失败继续尝试下一种来源
            }
        }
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

    /**
     * 换曲后这个窗口内的 `isPlaying=false` 视为"宿主在换曲"，不是用户暂停。
     *
     * 宿主的状态机会在换曲时先报 Idle（连带 isPlaying=false），紧接着 Buffering/Ready。
     * 如果把它当成"用户按了暂停"，渲染器会立刻淡出，新歌再淡入（0.3s + 0.3s），
     * 用户看到的就是「点歌后卡一下才出现」——而程序预设切歌不走这条 Idle 序列时反而顺。
     */
    private const val SWITCH_PAUSE_WINDOW_MS = 800L

    /**
     * 换曲后这段时间内的状态机连打**不算引擎扰动**。
     *
     * 换曲的固定时序就是 `Idle → Buffering → Ready`（1 秒内三次），
     * 与「切输出设备」的扰动形态完全一样；必须用"是否刚换曲"区分开。
     */
    private const val CHURN_EXEMPT_AFTER_SWITCH_MS = 1_500L

    /** 位置外推上限：超过这个时长就认为回调已经停了，不再往前推。 */
    private const val MAX_EXTRAPOLATION_MS = 2000L

    /** 回调误差超过这个量（毫秒）就不做平滑，直接对齐（seek / 换曲 / 变速）。 */
    private const val CLOCK_RESYNC_MS = 250.0

    /** 显示时钟误差补偿的衰减时间常数。 */
    private const val BIAS_TAU_MS = 260.0
    private val HEX = "0123456789abcdef".toCharArray()
}
