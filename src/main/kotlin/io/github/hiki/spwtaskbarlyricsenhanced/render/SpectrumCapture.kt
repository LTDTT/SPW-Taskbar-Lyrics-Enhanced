package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/**
 * 实时频谱采集助手的编译管理。
 *
 * 助手源码随插件分发（resources/native/spectrum-helper.cs，独立实现、MIT），
 * 首次使用时用 **系统自带** 的 csc.exe（.NET Framework 4 的一部分，Win10/11
 * 都有）编译到临时目录，随后作为外部进程运行——与灵动词岛同架构（外部
 * WASAPI 回环进程），但代码与协议均为本项目自研。
 */
internal object SpectrumCapture {

    @Volatile private var helperPath: Path? = null
    @Volatile private var compileTried = false

    /** 编译（一次性）；成功返回 exe 路径，失败返回 null（调用方回落模拟律动）。 */
    @Synchronized
    fun helper(): Path? {
        helperPath?.let { return it }
        if (compileTried) return null
        compileTried = true
        return try {
            val dir = Files.createTempDirectory("spw-tblyrics-spec")
            val cs = dir.resolve("spectrum-helper.cs")
            val input = SpectrumCapture::class.java.getResourceAsStream("/native/spectrum-helper.cs")
                ?: return null
            input.use { Files.copy(it, cs, StandardCopyOption.REPLACE_EXISTING) }
            val exe = dir.resolve("spectrum-helper.exe")
            val windir = System.getenv("WINDIR") ?: return null
            val csc = listOf(
                "$windir\\Microsoft.NET\\Framework64\\v4.0.30319\\csc.exe",
                "$windir\\Microsoft.NET\\Framework\\v4.0.30319\\csc.exe"
            ).firstOrNull { Files.exists(Path.of(it)) } ?: return null
            val p = ProcessBuilder(csc, "/nologo", "/optimize", "/out:$exe", cs.toString())
                .redirectErrorStream(true)
                .start()
            p.inputStream.readBytes()   // 吸掉编译输出，避免阻塞
            if (!p.waitFor(20, TimeUnit.SECONDS) || p.exitValue() != 0) return null
            helperPath = exe
            exe
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * 真实音频源（WASAPI 回环）：外部助手进程 stdout 输出 `l0,l1,l2,l3`（0..1）。
 * 不可用时 [available] 变 false，[VizLevels] 回落 [SimulatedVizSource]。
 */
internal class RealSpectrumSource : VizSource {

    private val lock = Any()
    private val sample = FloatArray(BANDS)
    private val smooth = FloatArray(BANDS)
    private var smoothAt = 0L
    private var receivedAt = 0L
    private var process: Process? = null
    private var started = false
    private var lastAttemptAt = 0L

    @Volatile
    var available = true
        private set

    private fun ensureStarted() {
        synchronized(lock) {
            if (started) return
            if (!available) {
                // 失败后 60 秒再试一次：音频设备切换/系统更新都可能让
                // 采集进程退出，不该因此永久回落到模拟（修：永不重试）
                if (System.currentTimeMillis() - lastAttemptAt < RETRY_MS) return
                available = true
            }
            started = true
            lastAttemptAt = System.currentTimeMillis()
            val exe = SpectrumCapture.helper() ?: run {
                available = false
                return
            }
            try {
                val p = ProcessBuilder(exe.toString(), ProcessHandle.current().pid().toString()).start()
                process = p
                val t = Thread({ readLoop(p) }, "spw-tblyrics-spectrum")
                t.isDaemon = true
                t.start()
            } catch (_: Throwable) {
                available = false
            }
        }
    }

    private fun readLoop(p: Process) {
        try {
            p.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val v = parseLevels(line)
                    if (v != null) {
                        synchronized(lock) {
                            System.arraycopy(v, 0, sample, 0, v.size)
                            receivedAt = System.currentTimeMillis()
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // 读流失败按不可用处理
        }
        synchronized(lock) {
            if (process === p) {
                process = null
                available = false
                started = false
            }
        }
    }



    /**
     * 平滑取值：助手约 21Hz 的输出**不直接上屏**，而是作为目标值，
     * 每个渲染帧按时间常数（约 90ms）指数逼近——采样间的跳变被插值抹平，
     * 观感顺滑不抽搐。
     */
    override fun levels(nowMs: Long, playing: Boolean, sensitivity: Float): FloatArray {
        ensureStarted()
        val out = FloatArray(BANDS)
        if (!available) return out
        synchronized(lock) {
            val fresh = nowMs - receivedAt < 400
            val dt = if (smoothAt == 0L) 16L else (nowMs - smoothAt).coerceIn(0L, 120L)
            smoothAt = nowMs
            val dtSec = dt / 1000.0
            for (i in 0 until BANDS) {
                val target = if (playing && fresh) sample[i] else 0f
                // 显示端弹道与 SPW-island 的同款速度制：起 28/s（τ≈36ms）、
                // 落 9/s（τ≈111ms）——鼓点利落弹起、回落柔顺不拖沓
                val speed = if (target > smooth[i]) RISE_SPEED else FALL_SPEED
                val k = (1.0 - kotlin.math.exp(-dtSec * speed)).toFloat()
                smooth[i] += (target - smooth[i]) * k
                out[i] = (smooth[i] * sensitivity).coerceIn(0f, 1f)
            }
        }
        return out
    }

    fun stop() {
        synchronized(lock) {
            // 先关 stdin 触发助手的看门狗优雅退出，再销毁兜底
            try { process?.outputStream?.close() } catch (_: Throwable) {}
            process?.destroy()
            process = null
        }
    }

    companion object {
        /** 采集失败后的重试间隔（毫秒）。 */
        private const val RETRY_MS = 60_000L

        /** 显示端弹道速度（与 SPW-island 同值）：起 28/s、落 9/s。 */
        private const val RISE_SPEED = 28.0
        private const val FALL_SPEED = 9.0

        /** 分析频段数（助手输出 9 个对数频段）。 */
        const val BANDS = 9

        /** 解析 `l0,l1,...` 行（1..9 个值，缺位补零）；READY/错误行返回 null。 */
        fun parseLevels(line: String): FloatArray? {
            if (line.isBlank() || !line.contains(',')) return null
            val parts = line.split(',')
            if (parts.size !in 1..BANDS) return null
            val out = FloatArray(BANDS)
            for (i in parts.indices) {
                val v = parts[i].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
                out[i] = v.coerceIn(0f, 1f)
            }
            return out
        }
    }
}