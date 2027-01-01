package com.comicjunction.app.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.core.content.ContextCompat
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

data class ExportResultSummary(
    val chaptersLabel: String,
    val chapterCount: Int,
    val pageCount: Int,
    val bytesWritten: Long,
    val password: String
)

/**
 * Exports public offline chapters to a password-protected PDF via SAF.
 * Password format: `CJ-<FIRST_LETTER><ch>` (or `CJ-<ch>` / `CJ-<FIRST_LETTER><from><to>`).
 * Uses AES-128 encryption with restricted copy/print/edit permissions (`-3904`)
 * and refuses Private Hub chapters.
 */
object ChapterExporter {

    const val PDF_MIME_TYPE = "application/pdf"
    private const val MAX_EXPORT_WIDTH_PX = 1200
    private const val MAX_EXPORT_HEIGHT_PX = 6000
    private const val MAX_MERGED_CHUNK_HEIGHT_PX = 4800
    private const val NOTICE_PAGE_WIDTH = 1080
    private const val NOTICE_PAGE_HEIGHT = 1528
    private const val JPEG_QUALITY = 84
    private const val NOTICE_JPEG_QUALITY = 90
    private const val PDF_PAGE_WIDTH_PT = 595
    private const val MAX_PDF_PAGE_HEIGHT_PT = 8000
    private const val BRAND_PREFIX = "Exported Via "
    private const val BRAND_NAME = "ComicJunction"

    // ComicJunction dark theme colors
    private val COLOR_BG = Color.parseColor("#0C0C12")
    private val COLOR_LAUNCHER_BG = Color.parseColor("#12121D")
    private val COLOR_CARD = Color.parseColor("#141420")
    private val COLOR_CARD_INNER = Color.parseColor("#1A1A28")
    private val COLOR_PRIMARY = Color.parseColor("#7C6CFF")
    private val COLOR_PRIMARY_LIGHT = Color.parseColor("#A78BFA")
    private val COLOR_BORDER = Color.parseColor("#2B2B3F")
    private val COLOR_TEXT_PRIMARY = Color.parseColor("#F4F4FA")
    private val COLOR_TEXT_SECONDARY = Color.parseColor("#C2C2D4")
    private val COLOR_TEXT_MUTED = Color.parseColor("#8D8DA3")

    /**
     * Generates the exact PDF password:
     * - Single chapter: `CJ-{UPPERCASE_FIRST_LETTER}{ch}` (or `CJ-{ch}` if title doesn't start with a letter)
     * - Range: `CJ-{UPPERCASE_FIRST_LETTER}{fromCh}{toCh}` (or `CJ-{fromCh}{toCh}` if title doesn't start with a letter)
     */
    fun buildExportPassword(title: String, chapters: List<Int>): String {
        val sorted = chapters.distinct().sorted()
        val chPart = when {
            sorted.isEmpty() -> "0"
            sorted.size == 1 -> sorted.first().toString()
            else -> "${sorted.first()}${sorted.last()}"
        }
        val firstChar = title.trim().firstOrNull()
        val prefixLetter = if (firstChar != null && (firstChar in 'A'..'Z' || firstChar in 'a'..'z')) {
            firstChar.uppercaseChar().toString()
        } else {
            ""
        }
        return "CJ-$prefixLetter$chPart"
    }

    fun formatChaptersLabel(chapters: List<Int>): String {
        val sorted = chapters.distinct().sorted()
        return when {
            sorted.isEmpty() -> "None"
            sorted.size == 1 -> "Ch. ${sorted.first()}"
            else -> "Ch. ${sorted.first()}–${sorted.last()}"
        }
    }

    fun defaultExportFileName(
        title: String,
        chapters: List<Int>
    ): String {
        val safeTitle = title
            .replace(Regex("""[^A-Za-z0-9\-_ ]+"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(40)
            .ifBlank { "CJ" }
        val sorted = chapters.distinct().sorted()
        val chPart = when {
            sorted.isEmpty() -> "export"
            sorted.size == 1 -> "Ch_${sorted.first()}"
            else -> "Ch_${sorted.first()}-${sorted.last()}"
        }
        return "${safeTitle}_${chPart}.pdf"
    }

    suspend fun exportPublicChaptersPdf(
        context: Context,
        store: OfflineChapterStore,
        manhwaId: Long,
        title: String,
        chapters: List<Int>,
        targetUri: Uri,
        exportQuality: com.comicjunction.app.data.ExportQuality = com.comicjunction.app.data.ExportQuality.BALANCED,
        onProgress: (message: String) -> Unit = {}
    ): Result<ExportResultSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val sortedChapters = chapters.distinct().sorted()
            if (sortedChapters.isEmpty()) throw IOException("No chapters selected to export")

            val chapterPages = sortedChapters.mapNotNull { ch ->
                val files = store.getPublicPageFiles(manhwaId, ch)
                if (files.isEmpty()) null else ch to files
            }
            if (chapterPages.isEmpty()) throw IOException("Selected chapters have no saved pages")

            val includedChapters = chapterPages.map { it.first }
            val chaptersLabel = if (includedChapters.size == 1) {
                "Ch. ${includedChapters.first()}"
            } else {
                "Ch. ${includedChapters.first()}–${includedChapters.last()} (${includedChapters.size} chapters)"
            }
            val shortChaptersLabel = formatChaptersLabel(includedChapters)
            val password = buildExportPassword(title, includedChapters)
            val dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val totalPagesAll = chapterPages.sumOf { it.second.size }
            var processedPages = 0

            val outputStream = appContext.contentResolver.openOutputStream(targetUri)
                ?: throw IOException("Could not open destination file")

            val bytesWritten = outputStream.use { rawOut ->
                val buffered = BufferedOutputStream(rawOut, 64 * 1024)
                val writer = EncryptedPdfWriter(
                    output = buffered,
                    userPassword = password,
                    title = title.ifBlank { "ComicJunction Export" },
                    author = BRAND_NAME,
                    producer = "$BRAND_NAME v${BuildConfig.VERSION_NAME}"
                )
                val jpegBuffer = ByteArrayOutputStream(256 * 1024)

                fun appendBitmap(bmp: Bitmap, quality: Int) {
                    jpegBuffer.reset()
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, jpegBuffer)
                    val ratio = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                    val pageHeightPt = (PDF_PAGE_WIDTH_PT * ratio)
                        .roundToInt()
                        .coerceIn(200, MAX_PDF_PAGE_HEIGHT_PT)
                    writer.addJpegPage(
                        jpegBytes = jpegBuffer.toByteArray(),
                        pixelWidth = bmp.width,
                        pixelHeight = bmp.height,
                        pageWidthPt = PDF_PAGE_WIDTH_PT,
                        pageHeightPt = pageHeightPt
                    )
                }

                // 1. Front / Top full-page notice
                onProgress("Creating cover notice...")
                val topNotice = renderNoticePage(
                    context = appContext,
                    title = title,
                    chaptersLabel = chaptersLabel,
                    dateLabel = dateLabel,
                    isTop = true
                )
                try {
                    appendBitmap(topNotice, NOTICE_JPEG_QUALITY)
                } finally {
                    topNotice.recycle()
                }

                // 2. Stitch panels (0 px gap) into ~4800px vertical chunks per chapter,
                //    applying one watermark pill at the bottom of each merged page before encrypting.
                for ((ch, files) in chapterPages) {
                    val chunk = mutableListOf<Bitmap>()
                    var chunkWidth = 0
                    var chunkHeight = 0

                    fun flushChunk() {
                        if (chunk.isEmpty()) return
                        val merged = mergeChunkAndWatermark(
                            context = appContext,
                            bitmaps = chunk,
                            targetWidth = chunkWidth.coerceAtLeast(1)
                        )
                        chunk.clear()
                        chunkWidth = 0
                        chunkHeight = 0
                        try {
                            appendBitmap(merged, exportQuality.jpegQuality)
                        } finally {
                            merged.recycle()
                        }
                    }

                    try {
                        for (pageFile in files) {
                            coroutineContext.ensureActive()
                            processedPages++
                            onProgress("Merging Ch. $ch ($processedPages/$totalPagesAll)...")

                            val bmp = decodeRawScaledBitmap(
                                file = pageFile,
                                maxWidthPx = exportQuality.maxWidthPx
                            ) ?: continue

                            val nextTargetWidth = if (chunk.isEmpty()) bmp.width else maxOf(chunkWidth, bmp.width)
                            val projectedChunkH = if (chunk.isEmpty()) {
                                bmp.height
                            } else {
                                val existingScaled = if (nextTargetWidth != chunkWidth) {
                                    (chunkHeight.toFloat() * nextTargetWidth / chunkWidth.coerceAtLeast(1)).roundToInt()
                                } else {
                                    chunkHeight
                                }
                                val incomingScaled = if (nextTargetWidth != bmp.width) {
                                    (bmp.height.toFloat() * nextTargetWidth / bmp.width.coerceAtLeast(1)).roundToInt()
                                } else {
                                    bmp.height
                                }
                                existingScaled + incomingScaled
                            }

                            if (chunk.isNotEmpty() && projectedChunkH > MAX_MERGED_CHUNK_HEIGHT_PX) {
                                onProgress("Encrypting Ch. $ch ($processedPages/$totalPagesAll)...")
                                flushChunk()
                                chunkWidth = bmp.width
                                chunkHeight = bmp.height
                            } else {
                                chunkWidth = nextTargetWidth
                                chunkHeight = projectedChunkH
                            }
                            chunk.add(bmp)
                        }
                        if (chunk.isNotEmpty()) {
                            onProgress("Encrypting Ch. $ch ($processedPages/$totalPagesAll)...")
                            flushChunk()
                        }
                    } finally {
                        chunk.forEach { if (!it.isRecycled) it.recycle() }
                        chunk.clear()
                    }
                }

                // 3. Back / Bottom full-page closing notice
                onProgress("Creating closing notice...")
                val endNotice = renderNoticePage(
                    context = appContext,
                    title = title,
                    chaptersLabel = chaptersLabel,
                    dateLabel = dateLabel,
                    isTop = false
                )
                try {
                    appendBitmap(endNotice, NOTICE_JPEG_QUALITY)
                } finally {
                    endNotice.recycle()
                }

                writer.finish()
                writer.getBytesWritten()
            }

            ExportResultSummary(
                chaptersLabel = shortChaptersLabel,
                chapterCount = chapterPages.size,
                pageCount = processedPages,
                bytesWritten = bytesWritten,
                password = password
            )
        }
    }

    private fun renderNoticePage(
        context: Context,
        title: String,
        chaptersLabel: String,
        dateLabel: String,
        isTop: Boolean
    ): Bitmap {
        val w = NOTICE_PAGE_WIDTH
        val h = NOTICE_PAGE_HEIGHT
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val outerPad = 56f
        val cardRect = RectF(outerPad, outerPad, w - outerPad, h - outerPad)
        val cardRadius = 36f
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBorderPaint)

        // Top lavender accent bar clipped to rounded card
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_PRIMARY }
        canvas.drawRect(cardRect.left, cardRect.top, cardRect.right, cardRect.top + 10f, accentPaint)
        canvas.restore()

        val contentLeft = cardRect.left + 64f
        val contentRight = cardRect.right - 64f
        val contentWidth = (contentRight - contentLeft).toInt()
        var cursorY = cardRect.top + 78f

        // Header full app logo + ComicJunction wordmark
        val logoSize = 76f
        drawFullAppLogo(canvas, context, contentLeft, cursorY, logoSize)

        val wordmarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY_LIGHT
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val textX = contentLeft + logoSize + 24f
        canvas.drawText(BRAND_NAME, textX, cursorY + 40f, wordmarkPaint)
        canvas.drawText(
            if (isTop) "Export Notice & Disclaimer" else "End of Exported Document",
            textX,
            cursorY + 72f,
            subtitlePaint
        )
        cursorY += logoSize + 44f

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            strokeWidth = 2f
        }
        canvas.drawLine(contentLeft, cursorY, contentRight, cursorY, dividerPaint)
        cursorY += 42f

        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        fun drawWrapped(
            text: CharSequence,
            paint: TextPaint,
            width: Int = contentWidth,
            x: Float = contentLeft,
            spacingMult: Float = 1.32f
        ) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, spacingMult)
                .build()
            canvas.save()
            canvas.translate(x, cursorY)
            layout.draw(canvas)
            canvas.restore()
            cursorY += layout.height
        }

        fun drawBullet(text: CharSequence) {
            val bulletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_PRIMARY_LIGHT }
            canvas.drawCircle(contentLeft + 10f, cursorY + 17f, 5.5f, bulletPaint)
            drawWrapped(text, bodyPaint, width = contentWidth - 32, x = contentLeft + 32f, spacingMult = 1.3f)
            cursorY += 16f
        }

        fun styledBold(full: String, vararg boldSegments: String): SpannableStringBuilder {
            val ssb = SpannableStringBuilder(full)
            for (seg in boldSegments) {
                val start = full.indexOf(seg)
                if (start >= 0) {
                    val end = start + seg.length
                    ssb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(ForegroundColorSpan(COLOR_TEXT_PRIMARY), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            return ssb
        }

        if (isTop) {
            val boxTop = cursorY
            val detailsText = SpannableStringBuilder().apply {
                append(styledBold("Title:  ${title.ifBlank { "Untitled Series" }}", "Title:"))
                append("\n")
                append(styledBold("Chapters:  $chaptersLabel", "Chapters:"))
                append("\n")
                append(styledBold("Exported Via:  $BRAND_NAME", "Exported Via:"))
                append("\n")
                append(styledBold("Export Date:  $dateLabel", "Export Date:"))
            }
            val detailsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_SECONDARY
                textSize = 23f
            }
            val detailsLayout = StaticLayout.Builder.obtain(
                detailsText,
                0,
                detailsText.length,
                detailsPaint,
                contentWidth - 56
            )
                .setLineSpacing(0f, 1.45f)
                .build()
            val boxRect = RectF(contentLeft, boxTop, contentRight, boxTop + detailsLayout.height + 48f)
            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_INNER }
            canvas.drawRoundRect(boxRect, 20f, 20f, innerPaint)
            canvas.drawRoundRect(boxRect, 20f, 20f, cardBorderPaint)

            canvas.save()
            canvas.translate(contentLeft + 28f, boxTop + 24f)
            detailsLayout.draw(canvas)
            canvas.restore()
            cursorY = boxRect.bottom + 48f

            drawWrapped("Important Notice", headingPaint)
            cursorY += 18f

            drawWrapped(
                styledBold(
                    "ComicJunction does not own, create, host, upload, or distribute any of the comics, artwork, translations, text, or other media contained in this document.",
                    "does not own, create, host, upload, or distribute"
                ),
                bodyPaint
            )
            cursorY += 24f

            drawWrapped(
                styledBold(
                    "This file was generated locally on a user's device using the ComicJunction app solely from content the user accessed independently on third-party sources. ComicJunction acts strictly as a personal reading and local formatting utility.",
                    "ComicJunction"
                ),
                bodyPaint
            )
            cursorY += 32f

            drawBullet(
                "All copyrights, trademarks, and intellectual property rights belong entirely to their respective creators, authors, artists, translators, and publishers."
            )
            drawBullet(
                styledBold(
                    "ComicJunction is not affiliated with, endorsed by, or sponsored by the creators or publishers of this material.",
                    "not affiliated with, endorsed by, or sponsored by"
                )
            )
            drawBullet(
                styledBold(
                    "This document is intended for personal offline viewing only. Please do not sell, re-upload, or redistribute copyrighted material without permission from the rights holders.",
                    "personal offline viewing only"
                )
            )
            drawBullet(
                "Please consider supporting the official release and creators whenever available."
            )
        } else {
            cursorY += 24f
            drawWrapped(
                styledBold("Thank you for reading with ComicJunction.", "ComicJunction"),
                headingPaint
            )
            cursorY += 28f

            drawWrapped(
                styledBold(
                    "As a reminder, ComicJunction does not own, host, or distribute any of the material included in this file. Every page in this document was saved locally by the user from an external source for personal offline reading.",
                    "ComicJunction does not own, host, or distribute"
                ),
                bodyPaint
            )
            cursorY += 36f

            drawBullet(
                styledBold(
                    "All rights reserved by the original creators, authors, artists, and publishers.",
                    "All rights reserved"
                )
            )
            drawBullet(
                styledBold(
                    "If you enjoyed this series, please support its official release on authorized platforms.",
                    "official release"
                )
            )
            drawBullet(
                "If you received this file from someone else, note that ComicJunction does not endorse or facilitate the redistribution of copyrighted works."
            )
            cursorY += 24f

            val boxTop = cursorY
            val infoText = styledBold(
                "Series:  ${title.ifBlank { "Untitled Series" }}\nChapters:  $chaptersLabel\nApp:  ComicJunction v${BuildConfig.VERSION_NAME}\nExported:  $dateLabel",
                "Series:",
                "Chapters:",
                "App:",
                "Exported:"
            )
            val infoLayout = StaticLayout.Builder.obtain(
                infoText,
                0,
                infoText.length,
                mutedPaint,
                contentWidth - 56
            )
                .setLineSpacing(0f, 1.48f)
                .build()
            val boxRect = RectF(contentLeft, boxTop, contentRight, boxTop + infoLayout.height + 44f)
            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_INNER }
            canvas.drawRoundRect(boxRect, 20f, 20f, innerPaint)
            canvas.drawRoundRect(boxRect, 20f, 20f, cardBorderPaint)

            canvas.save()
            canvas.translate(contentLeft + 28f, boxTop + 22f)
            infoLayout.draw(canvas)
            canvas.restore()
            cursorY = boxRect.bottom + 36f
        }

        val footerTop = cardRect.bottom - 122f
        canvas.drawLine(contentLeft, footerTop, contentRight, footerTop, dividerPaint)
        drawExportWatermarkPill(
            canvas = canvas,
            context = context,
            centerX = w / 2f,
            bottomY = cardRect.bottom - 40f,
            textSize = 26f
        )

        return bitmap
    }

    private fun decodeRawScaledBitmap(
        file: File,
        maxWidthPx: Int = MAX_EXPORT_WIDTH_PX
    ): Bitmap? {
        val rawBytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (rawBytes.isEmpty()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxWidthPx * 2 ||
            (bounds.outHeight / sampleSize) > MAX_EXPORT_HEIGHT_PX * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

        val widthScale = if (bitmap.width > maxWidthPx) {
            maxWidthPx.toFloat() / bitmap.width.toFloat()
        } else {
            1f
        }
        val heightScale = if (bitmap.height > MAX_EXPORT_HEIGHT_PX) {
            MAX_EXPORT_HEIGHT_PX.toFloat() / bitmap.height.toFloat()
        } else {
            1f
        }
        val scale = minOf(widthScale, heightScale)
        if (scale < 0.99f) {
            val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap) {
                bitmap.recycle()
                bitmap = scaled
            }
        }
        return bitmap
    }

    private fun mergeChunkAndWatermark(
        context: Context,
        bitmaps: List<Bitmap>,
        targetWidth: Int
    ): Bitmap {
        val w = targetWidth.coerceAtLeast(1)
        val scaledHeights = bitmaps.map { bmp ->
            if (bmp.width == w) bmp.height
            else (bmp.height.toFloat() * w / bmp.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1)
        }
        val contentHeight = scaledHeights.sum().coerceAtLeast(1)

        // One watermark pill inside a dedicated bottom strip per merged page chunk
        val textSize = (w * 0.029f).coerceIn(18f, 38f)
        val logoSize = textSize * 1.24f
        val padV = textSize * 0.42f
        val pillHeight = maxOf(logoSize, textSize) + padV * 2f
        val stripPad = (textSize * 0.55f).coerceIn(10f, 24f)
        val footerHeight = (pillHeight + stripPad * 2f).roundToInt().coerceAtLeast(32)

        val merged = Bitmap.createBitmap(w, contentHeight + footerHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(merged)
        canvas.drawColor(COLOR_BG)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        var y = 0f
        for (i in bitmaps.indices) {
            val bmp = bitmaps[i]
            val h = scaledHeights[i].toFloat()
            val dest = RectF(0f, y, w.toFloat(), y + h)
            canvas.drawBitmap(bmp, null, dest, paint)
            y += h
            if (!bmp.isRecycled) bmp.recycle()
        }

        drawExportWatermarkPill(
            canvas = canvas,
            context = context,
            centerX = w / 2f,
            bottomY = (contentHeight + footerHeight) - stripPad,
            textSize = textSize
        )

        return merged
    }

    private fun drawExportWatermarkPill(
        canvas: Canvas,
        context: Context,
        centerX: Float,
        bottomY: Float,
        textSize: Float
    ) {
        val logoSize = textSize * 1.24f
        val padH = textSize * 0.74f
        val padV = textSize * 0.42f
        val gapAfterPrefix = textSize * 0.16f
        val gapAfterLogo = textSize * 0.2f

        val prefixPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 232, 232, 244)
            this.textSize = textSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val prefixWidth = prefixPaint.measureText(BRAND_PREFIX)
        val brandWidth = brandPaint.measureText(BRAND_NAME)
        val contentWidth = prefixWidth + gapAfterPrefix + logoSize + gapAfterLogo + brandWidth
        val pillWidth = contentWidth + padH * 2f
        val pillHeight = maxOf(logoSize, textSize) + padV * 2f

        val left = centerX - pillWidth / 2f
        val bottom = bottomY.coerceAtLeast(pillHeight + 4f)
        val top = bottom - pillHeight
        val right = left + pillWidth
        val rect = RectF(left, top, right, bottom)
        val radius = pillHeight / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 12, 12, 20)
            style = Paint.Style.FILL
        }
        val strokeW = (textSize * 0.065f).coerceIn(1f, 2.5f)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(128, 167, 139, 250)
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }

        val padLayer = strokeW + 2f
        val saveCount = canvas.saveLayerAlpha(
            left - padLayer,
            top - padLayer,
            right + padLayer,
            bottom + padLayer,
            128 // ~50% unified opacity across pill, border, text, and logo
        )
        try {
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
            canvas.drawRoundRect(rect, radius, radius, borderPaint)

            val fm = brandPaint.fontMetrics
            val centerY = rect.centerY()
            val baseline = centerY - (fm.ascent + fm.descent) / 2f

            var cursorX = left + padH
            canvas.drawText(BRAND_PREFIX, cursorX, baseline, prefixPaint)
            cursorX += prefixWidth + gapAfterPrefix

            drawFullAppLogo(canvas, context, cursorX, centerY - logoSize / 2f, logoSize)
            cursorX += logoSize + gapAfterLogo

            canvas.drawText(BRAND_NAME, cursorX, baseline, brandPaint)
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

    /**
     * Renders the **full ComicJunction app launcher icon** (matching `mipmap-anydpi-v26/ic_launcher.xml`):
     * rounded-square `#12121D` background + subtle border + `ic_launcher_foreground` emblem.
     */
    private fun drawFullAppLogo(
        canvas: Canvas,
        context: Context,
        left: Float,
        top: Float,
        size: Float
    ) {
        val iconRect = RectF(left, top, left + size, top + size)
        val radius = size * 0.24f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_LAUNCHER_BG
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 124, 108, 255)
            style = Paint.Style.STROKE
            strokeWidth = (size * 0.035f).coerceIn(1f, 2.5f)
        }

        val clipPath = Path().apply {
            addRoundRect(iconRect, radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(iconRect, bgPaint)

        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)?.mutate()
        if (drawable != null) {
            val scale = size * 1.48f
            val cx = iconRect.centerX()
            val cy = iconRect.centerY()
            drawable.setBounds(
                (cx - scale / 2f).roundToInt(),
                (cy - scale / 2f).roundToInt(),
                (cx + scale / 2f).roundToInt(),
                (cy + scale / 2f).roundToInt()
            )
            drawable.draw(canvas)
        }
        canvas.restore()

        canvas.drawRoundRect(iconRect, radius, radius, borderPaint)
    }
}
