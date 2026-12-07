package com.example.geocam

import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATH = "path"
    }

    private lateinit var drawView: DrawView
    private lateinit var btnArrow: Button
    private lateinit var btnPen: Button
    private lateinit var btnColor: Button
    private var sourceFile: File? = null

    private val palette = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.WHITE, Color.BLACK)
    private var colorIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        val path = intent.getStringExtra(EXTRA_PATH)
        val bitmap = path?.let { BitmapFactory.decodeFile(it) }
        if (path == null || bitmap == null) {
            finish()
            return
        }
        sourceFile = File(path)

        drawView = findViewById(R.id.drawView)
        btnArrow = findViewById(R.id.btnArrow)
        btnPen = findViewById(R.id.btnPen)
        btnColor = findViewById(R.id.btnColor)
        val btnUndo = findViewById<Button>(R.id.btnUndo)
        val btnSave = findViewById<Button>(R.id.btnSave)

        drawView.setBitmap(bitmap)
        selectTool(Tool.ARROW)
        applyColor()

        btnArrow.setOnClickListener { selectTool(Tool.ARROW) }
        btnPen.setOnClickListener { selectTool(Tool.PEN) }
        btnColor.setOnClickListener {
            colorIndex = (colorIndex + 1) % palette.size
            applyColor()
        }
        btnUndo.setOnClickListener { drawView.undo() }

        btnSave.setOnClickListener {
            btnSave.isEnabled = false
            val result = drawView.render()
            Thread {
                val ok = saveToGallery(result)
                runOnUiThread {
                    if (ok) {
                        Toast.makeText(this, "Сохранено в Pictures/GeoCam", Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        Toast.makeText(this, "Не удалось сохранить", Toast.LENGTH_LONG).show()
                        btnSave.isEnabled = true
                    }
                }
            }.start()
        }
    }

    override fun onDestroy() {
        if (isFinishing) sourceFile?.delete()
        super.onDestroy()
    }

    private fun selectTool(tool: Tool) {
        drawView.tool = tool
        btnArrow.alpha = if (tool == Tool.ARROW) 1f else 0.45f
        btnPen.alpha = if (tool == Tool.PEN) 1f else 0.45f
    }

    private fun applyColor() {
        val color = palette[colorIndex]
        drawView.color = color
        btnColor.backgroundTintList = ColorStateList.valueOf(color)
        val light = color == Color.YELLOW || color == Color.WHITE || color == Color.GREEN
        btnColor.setTextColor(if (light) Color.BLACK else Color.WHITE)
    }

    private fun saveToGallery(bitmap: Bitmap): Boolean {
        val name = "GeoCam_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GeoCam")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }
}
