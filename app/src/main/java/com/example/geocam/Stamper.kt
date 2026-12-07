package com.example.geocam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Location
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Берёт снимок с камеры, поворачивает как надо и рисует на нём штамп с координатами. */
object Stamper {

    private const val MAX_SIDE = 3000

    fun stamp(source: File, location: Location?, timeMs: Long): File {
        // 1. Декодируем с уменьшением, чтобы не упереться в память
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(source.path, options)
            ?: throw IllegalStateException("Не удалось прочитать снимок")

        // 2. Поворот по EXIF камеры
        val orientation = ExifInterface(source.path)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        var bitmap = decoded
        if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        }
        if (!bitmap.isMutable) bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)

        // 3. Штамп
        drawStamp(Canvas(bitmap), bitmap.width, bitmap.height, location, timeMs)

        // 4. Сохраняем во временный файл (в галерею попадёт после редактора)
        val out = File(source.parentFile, "stamped_$timeMs.jpg")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        source.delete()
        return out
    }

    private fun drawStamp(canvas: Canvas, w: Int, h: Int, location: Location?, timeMs: Long) {
        val unit = min(w, h) / 40f

        val line1 = if (location != null) {
            String.format(Locale.US, "%.6f, %.6f", location.latitude, location.longitude)
        } else {
            "Координаты не определены"
        }
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(timeMs))
        val line2 = if (location != null && location.hasAccuracy()) {
            "$date  ±${location.accuracy.roundToInt()} м"
        } else {
            date
        }

        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = unit * 1.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 230, 230)
            textSize = unit * 1.2f
        }

        val pad = unit * 0.8f
        val textWidth = max(big.measureText(line1), small.measureText(line2))
        val boxW = textWidth + pad * 2
        val boxH = pad * 2 + big.textSize + small.textSize + unit * 0.3f
        val margin = unit * 0.8f

        val left = margin
        val top = h - margin - boxH
        val box = RectF(left, top, left + boxW, top + boxH)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRoundRect(box, unit * 0.5f, unit * 0.5f, bg)

        canvas.drawText(line1, left + pad, top + pad + big.textSize * 0.85f, big)
        canvas.drawText(line2, left + pad, top + pad + big.textSize + unit * 0.3f + small.textSize * 0.85f, small)
    }
}
