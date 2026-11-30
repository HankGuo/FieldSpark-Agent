package com.example.minicpm_v_demo.field

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

/**
 * Renders reference comparison visuals for the side-by-side card.
 * Uses real photos when provided inside .fpack thumbs/, or draws a sharp high-DPI
 * Chinese field specimen card when the pack contains only synthetic badge PNGs.
 */
object ReferenceCardRenderer {

    fun loadOrRenderReferenceBitmap(entry: KnowledgeEntry): Bitmap {
        val path = entry.thumbAbsPath
        if (!path.isNullOrBlank() && File(path).isFile) {
            val decoded = BitmapFactory.decodeFile(path)
            // Built-in synthetic badges are 160x120 PNGs; larger files are real photos.
            if (decoded != null && (decoded.width > 200 || decoded.height > 200 || path.endsWith(".jpg", true) || path.endsWith(".jpeg", true))) {
                return decoded
            }
            decoded?.recycle()
        }
        return renderSpecimenCard(entry)
    }

    fun renderSpecimenCard(entry: KnowledgeEntry, width: Int = 520, height: Int = 380): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgColor = when (entry.sopLevel) {
            SopLevel.ANOMALY_ALERT -> Color.parseColor("#FFF5F5")
            SopLevel.MONITOR -> Color.parseColor("#FFFBEB")
            SopLevel.ROUTINE -> Color.parseColor("#F0FDF4")
        }
        val accentColor = when (entry.sopLevel) {
            SopLevel.ANOMALY_ALERT -> Color.parseColor("#C62828")
            SopLevel.MONITOR -> Color.parseColor("#B45309")
            SopLevel.ROUTINE -> Color.parseColor("#166534")
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        val rect = RectF(4f, 4f, width - 4f, height - 4f)
        canvas.drawRoundRect(rect, 20f, 20f, fillPaint)
        canvas.drawRoundRect(rect, 20f, 20f, borderPaint)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(4f, 4f, width - 4f, 68f), 20f, 20f, headerPaint)
        canvas.drawRect(RectF(4f, 40f, width - 4f, 68f), headerPaint)

        val badgeText = when (entry.sopLevel) {
            SopLevel.ANOMALY_ALERT -> "⚠ 异常/入侵档案 · ${entry.category}"
            SopLevel.MONITOR -> "◉ 重点关注档案 · ${entry.category}"
            SopLevel.ROUTINE -> "✓ 标准图谱档案 · ${entry.category}"
        }
        val headerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            isFakeBoldText = true
        }
        canvas.drawText(badgeText, 24f, 45f, headerTextPaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 34f
            isFakeBoldText = true
        }
        canvas.drawText(entry.name, 24f, 114f, titlePaint)

        val sciPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B5563")
            textSize = 20f
        }
        if (entry.scientificName.isNotBlank()) {
            canvas.drawText(entry.scientificName, 24f, 144f, sciPaint)
        }

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 21f
        }
        val bodyText = "特征：${entry.visualCues}\n区分：${entry.distinguishRules}"
        val layout = StaticLayout.Builder.obtain(bodyText, 0, bodyText.length, bodyPaint, width - 48)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.08f)
            .setMaxLines(7)
            .build()
        canvas.save()
        canvas.translate(24f, 166f)
        layout.draw(canvas)
        canvas.restore()

        return bmp
    }
}
