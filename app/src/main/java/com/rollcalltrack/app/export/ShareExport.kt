package com.rollcalltrack.app.export

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.rollcalltrack.app.data.ExportTable
import com.rollcalltrack.app.data.toCsv
import java.io.ByteArrayOutputStream
import java.io.File

object ExportFiles {
    fun shareCsv(context: Context, table: ExportTable) {
        val bytes = toCsv(table.headers, table.rows).toByteArray(Charsets.UTF_8)
        share(context, write(context, table.filenameStem + ".csv", bytes), "text/csv")
    }

    fun sharePdf(context: Context, table: ExportTable) {
        share(context, write(context, table.filenameStem + ".pdf", PdfReports.render(table)), "application/pdf")
    }

    private fun write(context: Context, name: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "exports")
        dir.mkdirs()
        val files = dir.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
        if (files.size > 12) {
            files.take(files.size - 12).forEach { it.delete() }
        }
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "-")
        val file = File(dir, safe)
        file.writeBytes(bytes)
        return file
    }

    private fun share(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file,
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension.replace('-', ' '))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        }
        val chooser = Intent.createChooser(send, "Share export")
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

/** Letter-size report drawn with the platform PdfDocument. No third-party PDF library. */
object PdfReports {
    private const val PAGE_WIDTH = 612
    private const val PAGE_HEIGHT = 792
    private const val MARGIN = 40f

    fun render(table: ExportTable): ByteArray {
        val document = PdfDocument()
        val titlePaint = textPaint(18f, Color.rgb(21, 34, 56), Typeface.SERIF, bold = true)
        val labelPaint = textPaint(9f, Color.rgb(111, 107, 100), Typeface.SANS_SERIF, bold = true)
        val bodyPaint = textPaint(10.5f, Color.rgb(21, 34, 56), Typeface.SANS_SERIF, bold = false)
        val mutedPaint = textPaint(10f, Color.rgb(111, 107, 100), Typeface.SANS_SERIF, bold = false)
        val rule = Paint().apply {
            color = Color.rgb(230, 226, 216)
            strokeWidth = 1f
        }
        val contentWidth = PAGE_WIDTH - MARGIN * 2
        var pageNumber = 1
        var page = document.startPage(pageInfo(pageNumber))
        var canvas = page.canvas
        var y = MARGIN

        fun finish() {
            canvas.drawText("rollcalltrack.com  ·  page $pageNumber", MARGIN, PAGE_HEIGHT - 24f, mutedPaint)
            document.finishPage(page)
        }

        fun nextPage() {
            finish()
            pageNumber += 1
            page = document.startPage(pageInfo(pageNumber))
            canvas = page.canvas
            y = MARGIN
            canvas.drawText(table.title, MARGIN, y + 14f, titlePaint)
            y += 28f
        }

        fun ensure(height: Float) {
            if (y + height > PAGE_HEIGHT - MARGIN - 28f) nextPage()
        }

        canvas.drawText("ROLL CALL TRACK", MARGIN, y + 10f, labelPaint)
        y += 22f
        canvas.drawText(table.title, MARGIN, y + 16f, titlePaint)
        y += 24f
        canvas.drawText(table.subtitle, MARGIN, y + 11f, mutedPaint)
        y += 18f
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rule)
        y += 16f

        if (table.rows.isEmpty()) {
            canvas.drawText("No rows match the current view.", MARGIN, y + 12f, bodyPaint)
            y += 24f
        }

        table.rows.forEachIndexed { index, row ->
            val lines = mutableListOf<String>()
            row.forEachIndexed { cell, value ->
                val header = table.headers.getOrElse(cell) { "Field" }
                lines += wrap("$header: $value", bodyPaint, contentWidth - 22f)
            }
            val block = lines.size * 13f + 14f
            ensure(block)
            canvas.drawText("${index + 1}", MARGIN, y + 10f, labelPaint)
            var lineY = y
            lines.forEach { line ->
                canvas.drawText(line, MARGIN + 22f, lineY + 10f, bodyPaint)
                lineY += 13f
            }
            y = lineY + 6f
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rule)
            y += 10f
        }

        finish()
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    private fun pageInfo(number: Int): PdfDocument.PageInfo =
        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create()

    private fun textPaint(size: Float, color: Int, family: Typeface, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val clean = text.replace('\n', ' ').replace('\r', ' ').trim()
        if (clean.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in clean.split(Regex("\\s+"))) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
                continue
            }
            if (current.isNotEmpty()) {
                lines += current
                current = ""
            }
            var rest = word
            while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                var cut = rest.length
                while (cut > 1 && paint.measureText(rest.substring(0, cut)) > maxWidth) cut--
                if (cut <= 1) cut = 1
                lines += rest.substring(0, cut)
                rest = rest.substring(cut)
            }
            current = rest
        }
        if (current.isNotEmpty()) lines += current
        return lines.ifEmpty { listOf("") }
    }
}
