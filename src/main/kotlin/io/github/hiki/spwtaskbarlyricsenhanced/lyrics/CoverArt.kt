package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import javax.imageio.ImageIO

/**
 * 内嵌封面读取。
 *
 * 本机音乐库实测：294 个 FLAC **全部**带 PICTURE 元数据块，
 * 所以封面可以直接从文件里拿，不需要联网、也不需要曲库权限。
 *
 * 两级缓存：按歌曲缓存**解码后的原图**（长边最多 512），再按 (尺寸, 圆角)
 * 缓存缩放结果。任务栏上封面只有几十像素，既不能每帧缩放原图，也不能
 * 每换一个尺寸就重读文件、重新解码。
 */
object CoverArt {

    private const val MAX_ENTRIES = 8


    /**
     * 原图长边上限（像素）。
     *
     * 任务栏上的封面最大也就任务栏那么高（几十到一百像素），没必要把
     * 1500×1500 的原图整张留在堆里。512 对最高档设置也绰绰有余，
     * 单张 ARGB 约 1MB，两张缓存总共约 2MB。
     */
    private const val MAX_SOURCE_SIDE = 512

    /**
     * 单张内嵌封面的字节上限（32MB）。
     *
     * ID3 头的 syncsafe 长度最多能声明到 256MB，而封面侧此前**没有任何上限**：
     * 一个畸形（或只是超大）的 APIC 就是一次 256MB 的 `ByteArray` 分配，
     * 且分配发生在后台 IO 线程上——`runCatching` 兜得住异常，兜不住堆炸。
     * 歌词侧早有 4MB 夹取（`LyricsSource.MAX_ID3_BYTES`），这里对齐为 8MB（32MB 会让畸形标签一次性吃掉几十 MB）。
     */
    private const val MAX_COVER_BYTES = 8 * 1024 * 1024

    /** 所有缓存共用一把锁：渲染线程与探针都可能调用。 */
    private val lock = Any()

    /**
     * 「缩放后、未磨角」的正方形缓存，键 `path@size`。
     *
     * 拆出来的理由：拖「封面圆角」时边长不变，没必要时每一步都重新做一遍
     * 多级 bicubic 重采样。热路径上的两个键（尺寸 / 圆角）各自独立命中。
     */
    private val scaledCache = object : LinkedHashMap<String, BufferedImage>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage>?): Boolean =
            size > MAX_ENTRIES
    }

    private val cache = object : LinkedHashMap<String, BufferedImage?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage?>?): Boolean =
            size > MAX_ENTRIES
    }

    /**
     * 已「居中裁正方形 + 转 INT_ARGB」的原图，按路径缓存。
     *
     * 以前每次缩放都要重新 `getSubimage` + `toArgb`（512² 的一份整图拷贝），
     * 拖动封面大小时每步都要付一次这笔钱。
     */
    private val squareCache = object : LinkedHashMap<String, BufferedImage>(2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage>?): Boolean =
            size > 4
    }

    /**
     * 多级缩放的**中间层级**缓存，键 `path@width`。
     *
     * `scaleSquare` 是「反复减半直到 2 倍以内，最后一次缩到目标」。相邻的两个目标尺寸
     * 会共享前面绝大多数层级（比如 50 与 46 都走 512→256→128→64），
     * 记忆化之后拖动尺寸只需要算最后一步，**输出逐位不变**（同样的 resize 序列，
     * 同样的 sharpen 判据）。
     */
    private val levelCache = object : LinkedHashMap<String, BufferedImage>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage>?): Boolean =
            size > 24
    }

    /**
     * 已解码、已居中裁成正方形的原图，由 [AsyncCoverSource] 在后台线程解码。
     * 键是文件路径，不含尺寸——拖「封面尺寸 / 圆角」只是从内存原图重新缩放。
     */
    private val sources = AsyncCoverSource({ path -> decodeSource(File(path)) })

    /** 这首歌的封面是否正在后台解码。渲染端据此把切歌落地推迟到封面就位。 */
    fun isDecoding(path: String): Boolean = sources.isDecoding(path)

    /** 挂上「封面解码完成」的回调（用于唤醒渲染线程补画）。 */
    fun start(onReady: () -> Unit = {}) {
        sources.start(onReady)
    }

    /**
     * 取已缩放到 [targetSize]、且圆角已烘焙好的封面；没有则返回 null。
     *
     * [cornerRadius] 是**半径**（像素）。圆角在这里烘焙进位图，而不是绘制时用 clip 裁——
     * 原因：Java2D 的 `Graphics2D.clip` 对非矩形形状**不做抗锯齿**，
     * 裁出来的角是硬边、发毛。用 `AlphaComposite.DstIn` 乘一张抗锯齿蒙版才是光滑的。
     * 而且烘焙后绘制端只要 1:1 贴图，每帧也省了一次合成。
     *
     * **读盘 + 解码在后台线程**（见 [AsyncCoverSource]）：渲染线程拿不到就先
     * 返回 null，解好后被唤醒补画。之后拖动「封面尺寸 / 圆角 / 整体缩放」
     * 只是从内存原图重新缩放，不会重读文件。
     */
    fun forSong(
        songKey: String,
        path: String,
        targetSize: Int,
        cornerRadius: Int
    ): BufferedImage? {
        if (path.isBlank() || targetSize <= 0) return null
        val key = "$songKey@$targetSize@$cornerRadius"
        synchronized(lock) {
            if (cache.containsKey(key)) return cache[key]

            // 原图由后台线程解码：没就绪先返回 null，解好后唤醒渲染线程补上，
            // 换歌不再因为大封面同步解码而顿一下。
            val source = sources.get(path) ?: return null
            // 缩放与圆角拆成两级缓存：
            // - 拖「圆角」只走 roundCorners（只在四个角做 8×8 超采样，近乎免费）；
            // - 拖「大小」才重新缩放一次。
            // 早先是「每换一个尺寸/圆角都整图重算一遍」，拖动时每步 3~8ms。
            val scaledKey = "$path@$targetSize"
            var scaled = scaledCache[scaledKey]
            if (scaled == null) {
                scaled = runCatching { scaleSquare(path, source, targetSize) }.getOrNull() ?: return null
                scaledCache[scaledKey] = scaled
            }
            // 缩放/磨角理论上也可能异常（超大图 OOM 等）：兜住，
            // 最坏是这首歌暂时没有封面，不能让渲染线程跟着挂掉。
            val rounded = runCatching { roundCorners(scaled, cornerRadius) }.getOrNull()
            cache[key] = rounded
            return rounded
        }
    }

    fun clear() {
        synchronized(lock) {
            cache.clear()
            scaledCache.clear()
            squareCache.clear()
            levelCache.clear()
            sources.clear()
        }
    }

    /** 读文件 + 解码 + 居中裁成正方形，只做一次，结果进 [sources]。 */
    private fun decodeSource(file: File): BufferedImage? {
        if (!file.isFile) return null

        // 磁盘缓存命中：跳过标签解析与整图解压（冷启动第一首主要就是这个开销）
        CoverCache.read(file, MAX_SOURCE_SIDE)?.let { cached ->
            synchronized(lock) { squareCache[file.path] = cached }
            return cached
        }

        val bytes = readEmbeddedPicture(file) ?: return null
        val raw = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null

        // ⚠️ 先取**完整的居中正方形**（边长 = min(宽,高)），再等比缩到 MAX_SOURCE_SIDE。
        //
        // 这里曾经写反了：`side = min(min(w,h), MAX_SOURCE_SIDE)`，然后从原图裁
        // `side×side`——对 1000×1000 的封面等于只取中间 512×512 那块，再放大到
        // 任务栏尺寸，观感就是「封面被裁成中间一小块」。MAX_SOURCE_SIDE 的本意
        // 只是限制内存里的原图边长，不是裁剪范围。
        val full = minOf(raw.width, raw.height).coerceAtLeast(1)
        val sx = (raw.width - full) / 2
        val sy = (raw.height - full) / 2
        var square = toArgb(raw.getSubimage(sx, sy, full, full))
        if (full > MAX_SOURCE_SIDE) {
            square = resize(square, MAX_SOURCE_SIDE)
        }
        // 顺手填进正方形缓存：这首歌唱起来时第一次取图就不用再裁一次
        synchronized(lock) { squareCache[file.path] = square }
        // 再落一份到磁盘：下次启动直接读，不用重新解析标签
        CoverCache.write(file, MAX_SOURCE_SIDE, square)
        return square
    }

    /**
     * 把圆角烘焙进 alpha 通道。
     *
     * **不用 `Graphics2D.clip`，也不用 `AlphaComposite.DstIn`**：
     * 前者对非矩形形状不做抗锯齿，角上是硬边；
     * 后者的实现只在自己的图元包围盒内做混合，形状之外不会被清成透明
     * （实测 alpha 全是 255，圆角等于没做）。
     *
     * 这里改成**逐像素解析计算圆角矩形的覆盖率**，每像素 8×8 超采样，
     * 得到 65 级 alpha，边缘足够平滑，而且结果完全由我们控制。
     */
    private fun roundCorners(src: BufferedImage, cornerRadius: Int): BufferedImage {
        val w = src.width
        val h = src.height
        val r = cornerRadius.coerceAtMost(minOf(w, h) / 2)
        if (r <= 0) {
            return src
        }

        val pixels = IntArray(w * h)
        src.getRGB(0, 0, w, h, pixels, 0, w)

        // 8×8 超采样 → alpha 有 65 级，过渡比 4×4（17 级）细腻得多。
        // 代价是每张封面几毫秒，而且只在换歌/改设置时算一次（结果进缓存）。
        val samples = 8
        val total = samples * samples
        val rSquared = (r * r).toDouble()

        // 只有四个角需要超采样：平直区域的覆盖率恒为 1，逐像素跑 64 次采样
        // 纯属浪费（60×60 的封面是 23 万次判定，而真正需要的只有 4×r² 个像素）。
        // 拖动「封面圆角」时每帧都会走这里，这一刀直接让它从毫秒级降到微秒级。
        for (y in 0 until h) {
            if (y >= r && y < h - r) continue          // 中段整行都是平直区
            for (x in 0 until w) {
                if (x >= r && x < w - r) continue      // 上下边带的中段也是平直区
                var covered = 0
                for (sy in 0 until samples) {
                    for (sx in 0 until samples) {
                        val px = x + (sx + 0.5) / samples
                        val py = y + (sy + 0.5) / samples
                        if (insideRounded(px, py, w, h, r, rSquared)) {
                            covered++
                        }
                    }
                }
                if (covered == total) {
                    continue
                }
                val index = y * w + x
                val pixel = pixels[index]
                val alpha = (pixel ushr 24) and 0xFF
                val newAlpha = alpha * covered / total
                pixels[index] = (newAlpha shl 24) or (pixel and 0x00FFFFFF)
            }
        }

        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        out.setRGB(0, 0, w, h, pixels, 0, w)
        return out
    }

    /**
     * 点是否落在圆角矩形内。
     *
     * 做法：把点夹到「四个圆心的可行域」内矩形里，再判断到最近圆心的距离。
     * 点在平直区域时夹取后距离为 0，必然通过；只在四角才真正起约束作用。
     */
    private fun insideRounded(px: Double, py: Double, w: Int, h: Int, r: Int, rSquared: Double): Boolean {
        val cx = px.coerceIn(r.toDouble(), (w - r).toDouble())
        val cy = py.coerceIn(r.toDouble(), (h - r).toDouble())
        val dx = px - cx
        val dy = py - cy
        return dx * dx + dy * dy <= rSquared
    }

    /**
     * 居中裁剪成正方形，再**多级降采样**到目标尺寸。
     *
     * 为什么要多级：封面原始尺寸通常在 500–1500px，而任务栏上只有 50px 上下，
     * 是 10–30 倍的缩小。Java2D 的双线性插值**一步缩到 1/20 时会严重欠采样**
     * ——结果不是平滑，而是又糊又脏：一部分细节被整个丢掉，
     * 另一部分高频退化成了噪点。
     *
     * 反复减半能把每一级的采样范围收窄到 2×2，逐级累积后效果接近区域平均，
     * 肉眼上明显更锐利。
     */
    private fun scaleSquare(path: String, src: BufferedImage, size: Int): BufferedImage {
        val side = minOf(src.width, src.height)
        if (side <= 0) {
            return BufferedImage(size.coerceAtLeast(1), size.coerceAtLeast(1), BufferedImage.TYPE_INT_ARGB)
        }
        val square = squareCache.getOrPut(path) {
            val sx = (src.width - side) / 2
            val sy = (src.height - side) / 2
            toArgb(src.getSubimage(sx, sy, side, side))
        }

        // 逐级减半，直到最后只剩一小步（不超过 2 倍）。
        //
        // 循环条件必须是 `> size * 2` 而不是 `/2 >= size`：
        // 后者在 800→400→200→100→50 时会停在 50，比目标 51 还小，
        // 于是又要放大回去，白白糊一层。
        var current = square
        while (current.width > size * 2) {
            val target = maxOf(size, current.width / 2)
            current = level(path, current, target)
        }
        if (current.width != size) {
            current = level(path, current, size)
        }

        // 缩得太狠时补一次轻微锐化。
        // 这一步不是可有可无的：正确的降采样（区域平均）天生会压低局部对比，
        // 结果看上去反而比「欠采样的原做法」更糊——所以要把它找回来。
        return if (side.toDouble() / size >= SHARPEN_THRESHOLD) {
            sharpen(current, SHARPEN_AMOUNT)
        } else {
            current
        }
    }

    /** 一层缩放，按目标宽度记忆化。同一 `path@width` 的输入永远是同一张图。 */
    private fun level(path: String, from: BufferedImage, target: Int): BufferedImage =
        levelCache.getOrPut("$path@$target") { resize(from, target) }

    /**
     * 非锐化掩模（unsharp mask）：`结果 = 原图 + 强度 × (原图 − 3×3 均值)`。
     *
     * 只在目标图（几十像素见方）上做，代价可以忽略。
     * 强度刻意压得比较低，避免出现明显的边缘白边。
     */
    private fun sharpen(image: BufferedImage, amount: Double): BufferedImage {
        val w = image.width
        val h = image.height
        val src = IntArray(w * h)
        image.getRGB(0, 0, w, h, src, 0, w)

        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                var count = 0
                for (dy in -1..1) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    for (dx in -1..1) {
                        val nx = (x + dx).coerceIn(0, w - 1)
                        val p = src[ny * w + nx]
                        sumR += (p shr 16) and 0xFF
                        sumG += (p shr 8) and 0xFF
                        sumB += p and 0xFF
                        count++
                    }
                }
                val center = src[y * w + x]
                val alpha = (center ushr 24) and 0xFF
                out[y * w + x] = (alpha shl 24) or
                    (boost((center shr 16) and 0xFF, sumR / count, amount) shl 16) or
                    (boost((center shr 8) and 0xFF, sumG / count, amount) shl 8) or
                    boost(center and 0xFF, sumB / count, amount)
            }
        }

        val result = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        result.setRGB(0, 0, w, h, out, 0, w)
        return result
    }

    private fun boost(value: Int, blurred: Int, amount: Double): Int =
        (value + amount * (value - blurred)).toInt().coerceIn(0, 255)

    private fun resize(src: BufferedImage, target: Int): BufferedImage {
        val out = BufferedImage(target, target, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            // 用双三次而不是双线性：这里每一级都是恰好减半，
            // 双三次的 4×4 邻域能保留更多局部对比，缩出来的小图更"立得住"。
            // 双线性在大幅缩小后偏软，看着就是糊。
            g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC
            )
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(
                RenderingHints.KEY_ALPHA_INTERPOLATION,
                RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY
            )
            g.drawImage(src, 0, 0, target, target, null)
        } finally {
            g.dispose()
        }
        return out
    }

    /** 统一成 TYPE_INT_ARGB：`getSubimage` 会共享父图 raster，先拷贝一份更可控。 */
    private fun toArgb(src: BufferedImage): BufferedImage {
        if (src.type == BufferedImage.TYPE_INT_ARGB) {
            return src
        }
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.drawImage(src, 0, 0, null)
        } finally {
            g.dispose()
        }
        return out
    }

    // ── 容器解析 ────────────────────────────────────────────────────────

    /** 读内嵌图片的原始字节。各容器按自身结构定位，最终都归一成图片字节。 */
    fun readEmbeddedPicture(file: File): ByteArray? = when (file.extension.lowercase()) {
        "flac" -> fromFlac(file)
        "mp3" -> fromId3(file)
        "m4a", "mp4", "aac" -> fromMp4Cover(file)
        "dsf" -> fromDsfCover(file)
        "wav" -> fromWavCover(file)
        // Ogg / Opus：注释里的 METADATA_BLOCK_PICTURE（FLAC PICTURE 块的 base64）或 COVERART
        "ogg", "oga", "opus" -> OggTags.cover(file)
        // Monkey's Audio / WavPack：APEv2 的 Cover Art 项
        "ape", "wv" -> ApeTags.cover(file)
        // AIFF / AIFF-C：顶层 ID3 块
        "aiff", "aif", "aifc" -> Id3Region.inAiff(file)?.let { id3CoverFromTag(it) }
        else -> null
    }

    /** FLAC：遍历元数据块，找类型 6（PICTURE）。 */
    private fun fromFlac(file: File): ByteArray? {
        RandomAccessFile(file, "r").use { raf ->
            val magic = readFully(raf, 4) ?: return null
            if (String(magic, Charsets.ISO_8859_1) != "fLaC") return null
            while (true) {
                val header = readFully(raf, 4) ?: return null
                val last = (header[0].toInt() and 0x80) != 0
                val type = header[0].toInt() and 0x7F
                val length = ((header[1].toInt() and 0xFF) shl 16) or
                    ((header[2].toInt() and 0xFF) shl 8) or
                    (header[3].toInt() and 0xFF)
                if (type == PICTURE_BLOCK) {
                    val block = readFully(raf, length) ?: return null
                    return parseFlacPicture(block)
                }
                if (last) return null
                raf.seek(raf.filePointer + length)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        return null
    }

    /** 区块：类型(4) + MIME(4+len) + 描述(4+len) + 宽高深色(16) + 数据长度(4) + 数据 */
    internal fun parseFlacPicture(block: ByteArray): ByteArray? {
        var p = 0
        fun need(n: Int): Boolean = p + n <= block.size
        fun u32(): Long {
            val v = ((block[p].toLong() and 0xFF) shl 24) or
                ((block[p + 1].toLong() and 0xFF) shl 16) or
                ((block[p + 2].toLong() and 0xFF) shl 8) or
                (block[p + 3].toLong() and 0xFF)
            p += 4
            return v
        }
        if (!need(8)) return null
        u32()                                     // picture type
        val mimeLen = u32().toInt()
        if (mimeLen < 0 || !need(mimeLen)) return null
        p += mimeLen
        val descLen = u32().toInt()
        if (descLen < 0 || !need(descLen)) return null
        p += descLen
        if (!need(16)) return null
        repeat(4) { u32() }                       // width / height / depth / colors
        if (!need(4)) return null
        val dataLen = u32().toInt()
        if (dataLen <= 0 || !need(dataLen)) return null
        return block.copyOfRange(p, p + dataLen)
    }

    /** MP3：读 ID3v2 帧，找 APIC。 */
    private fun fromId3(file: File): ByteArray? {
        RandomAccessFile(file, "r").use { raf ->
            val head = readFully(raf, 10) ?: return null
            if (head[0] != 'I'.code.toByte() ||
                head[1] != 'D'.code.toByte() ||
                head[2] != '3'.code.toByte()
            ) {
                return null
            }
            val size = syncSafe(head, 6)
            if (size <= 0) return null
            // 超过上限的标签直接放弃（不是截断）：截断后帧遍历会在中途 break，
            // 半截 APIC 里的图片数据也是残缺的，没必要为这种病态文件冒 OOM 的险。
            if (size > MAX_COVER_BYTES) return null
            val body = readFully(raf, size) ?: return null
            return id3Cover(body, head[3].toInt() and 0xFF)
        }
    }

    /** DSF：完整 ID3v2 标签在文件尾部元数据区（定位见 [Id3Region]）。 */
    private fun fromDsfCover(file: File): ByteArray? =
        Id3Region.inDsf(file)?.let { id3CoverFromTag(it) }

    /** WAV：标签（如果有）在 RIFF 的 `id3 ` 块里。 */
    private fun fromWavCover(file: File): ByteArray? =
        Id3Region.inWav(file)?.let { id3CoverFromTag(it) }

    /** 从完整 ID3v2 标签字节（含 10 字节头）提取封面——DSF / WAV 复用。 */
    private fun id3CoverFromTag(tag: ByteArray): ByteArray? {
        if (tag.size < 10) return null
        val version = tag[3].toInt() and 0xFF
        val size = syncSafe(tag, 6)
        if (size <= 0 || 10 + size > tag.size) return null
        return id3Cover(tag.copyOfRange(10, 10 + size), version)
    }

    /** ID3v2 帧遍历：找 APIC。 */
    private fun id3Cover(body: ByteArray, version: Int): ByteArray? {
        var p = 0
        while (p + 10 <= body.size) {
            val id = String(body, p, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            // v2.4 帧长是 syncsafe，v2.3 是普通大端
            val frameSize = if (version >= 4) syncSafe(body, p + 4) else readU32(body, p + 4)
            val dataStart = p + 10
            if (frameSize <= 0 || dataStart + frameSize > body.size) break
            if (id == "APIC") {
                return parseApic(body, dataStart, frameSize)
            }
            p = dataStart + frameSize
        }
        return null
    }

    /**
     * APIC：编码(1) + MIME(latin1, NUL 结尾) + 图片类型(1) + 描述(按编码决定结尾) + 图片数据。
     *
     * 描述字段的结尾在 UTF-16 与单字节编码下规则不同，容易踩坑，
     * 所以这里**直接从当前位置找图片魔数**（JPEG `FF D8 FF` / PNG `89 50 4E 47`），
     * 绕开描述解析的不确定性。
     */
    private fun parseApic(body: ByteArray, start: Int, size: Int): ByteArray? {
        val end = (start + size).coerceAtMost(body.size)
        if (start >= end) return null
        val jpeg = indexOf(body, JPEG_MAGIC, start, end)
        val png = indexOf(body, PNG_MAGIC, start, end)
        val from = listOfNotNull(jpeg, png).minOrNull() ?: return null
        return body.copyOfRange(from, end)
    }

    private fun indexOf(data: ByteArray, pattern: ByteArray, from: Int, end: Int): Int? {
        var i = from
        while (i + pattern.size <= end) {
            var ok = true
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) {
                    ok = false
                    break
                }
            }
            if (ok) return i
            i++
        }
        return null
    }

    /**
     * 精确读 n 字节；读不满返回 null。
     * 注意 `RandomAccessFile` **没有** `readNBytes`（那是 InputStream 的），
     * 只能用 `readFully` 并自己兜住 EOF。
     */
    private fun readFully(raf: RandomAccessFile, count: Int): ByteArray? {
        if (count <= 0) return null
        // 分配本身放进 try：count 来自文件里的声明长度，越界/超大的分配异常
        // 也要按"读不到"处理，而不是抛给调用方。
        return try {
            val buffer = ByteArray(count)
            raf.readFully(buffer)
            buffer
        } catch (_: Throwable) {
            null
        }
    }

    private fun syncSafe(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)

    private fun readU32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    /** MP4 / M4A：封面在 `moov.udta.meta.ilst.covr` 的 `data` 原子里（JPEG/PNG 原始字节）。 */
    private fun fromMp4Cover(file: File): ByteArray? {
        val limit = minOf(file.length(), 8L * 1024 * 1024).toInt()
        val head = readSlice(file, 0, limit) ?: return null
        Mp4Tags.payload(head, "covr")?.let { return it }
        if (file.length() <= limit) return null
        // moov 在尾部：补扫尾部 4MB
        val tailSize = minOf(file.length(), 4L * 1024 * 1024).toInt()
        val tail = readSlice(file, file.length() - tailSize, tailSize) ?: return null
        return Mp4Tags.payload(tail, "covr")
    }

    /** 读文件切片（offset 起 size 字节）。 */
    private fun readSlice(file: File, offset: Long, size: Int): ByteArray? {
        val buf = ByteArray(size)
        file.inputStream().use { ins ->
            var skipped = 0L
            while (skipped < offset) {
                val s = ins.skip(offset - skipped)
                if (s <= 0) return null
                skipped += s
            }
            var read = 0
            while (read < size) {
                val n = ins.read(buf, read, size - read)
                if (n <= 0) break
                read += n
            }
            return if (read > 0) buf else null
        }
    }
    private const val PICTURE_BLOCK = 6

    /** 缩小倍数超过这个值才锐化：小图缩放本来就不怎么损失对比，加了反而起白边。 */
    private const val SHARPEN_THRESHOLD = 3.0

    /** 锐化强度，压得比较低以免出现明显 halo。 */
    private const val SHARPEN_AMOUNT = 0.3

    private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()
    )
}
