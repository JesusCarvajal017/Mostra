package com.mostra.exito.barcode

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.mostra.exito.domain.Ean8Generator
import java.io.File
import java.io.FileOutputStream

/**
 * Renders a crisp, scanner-friendly EAN-8 barcode bitmap on a pure white card,
 * optimized for customers to photograph and scan at Éxito registers.
 */
object Ean8BitmapRenderer {

    fun render(
        ean8: String,
        widthPx: Int = 960,
        heightPx: Int = 520
    ): Bitmap {
        val encoded = Ean8Generator.encode(ean8)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val quietZoneModules = 10
        val totalModules = encoded.modules.size + quietZoneModules * 2 // 87 modules
        val moduleWidth = widthPx.toFloat() / totalModules.toFloat()
        val startX = quietZoneModules * moduleWidth

        val topMargin = heightPx * 0.12f
        val shortBarBottom = heightPx * 0.72f
        val guardBarBottom = heightPx * 0.80f

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        for (i in encoded.modules.indices) {
            if (encoded.modules[i]) {
                val left = startX + i * moduleWidth
                val right = left + moduleWidth
                val bottom = if (encoded.isGuardModule[i]) guardBarBottom else shortBarBottom
                canvas.drawRect(left, topMargin, right, bottom, barPaint)
            }
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
            textSize = heightPx * 0.145f
            letterSpacing = 0.08f
        }

        val leftCenterX = startX + (3 + 14) * moduleWidth
        val rightCenterX = startX + (3 + 28 + 5 + 14) * moduleWidth
        val textBaselineY = heightPx * 0.90f

        canvas.drawText(ean8.substring(0, 4), leftCenterX, textBaselineY, textPaint)
        canvas.drawText(ean8.substring(4, 8), rightCenterX, textBaselineY, textPaint)

        return bitmap
    }

    fun exportToShareableUri(context: Context, ean8: String, label: String): Uri {
        val bitmap = render(ean8, widthPx = 1080, heightPx = 600)
        val dir = File(context.cacheDir, "barcodes").apply { mkdirs() }
        val safeName = "EAN8_${ean8}_${label.replace(Regex("[^A-Za-z0-9_-]"), "_")}.png"
        val file = File(dir, safeName)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun saveToGallery(context: Context, ean8: String, label: String): Boolean {
        val bitmap = render(ean8, widthPx = 1080, heightPx = 600)
        val fileName = "Mostra_EAN8_${ean8}_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.DESCRIPTION, "Código EAN-8 $ean8 - $label")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Mostra")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
