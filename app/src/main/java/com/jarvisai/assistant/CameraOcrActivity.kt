package com.jarvisai.assistant

import android.app.Activity
import android.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

/** Full-resolution, on-device OCR for Latin and Devanagari scripts. */
class CameraOcrActivity : ComponentActivity() {
    private lateinit var resultView: TextView
    private var photoUri: Uri? = null
    private var recognizedText: String = ""
    private lateinit var askJarvisButton: Button
    private val latinRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = photoUri
        if (!saved || uri == null) {
            resultView.text = "Photo capture cancelled. Tap Take photo to try again."
            return@registerForActivityResult
        }
        recognizedText = ""
        askJarvisButton.isEnabled = false
        resultView.text = "Reading Hindi and English text on this device…"
        try {
            val image = InputImage.fromFilePath(this, uri)
            val latinTask = latinRecognizer.process(image)
            val devanagariTask = devanagariRecognizer.process(image)
            Tasks.whenAllComplete(latinTask, devanagariTask).addOnSuccessListener { completed ->
                val latinText = if (latinTask.isSuccessful) latinTask.result else null
                val devanagariText = if (devanagariTask.isSuccessful) devanagariTask.result else null
                data class OcrLine(
                    val blockTop: Int, val blockLeft: Int,
                    val lineTop: Int, val lineLeft: Int, val text: String
                )
                val orderedLines = mutableListOf<OcrLine>()
                val devanagariPattern = Regex("[\\u0900-\\u097F]")

                // Keep each detected text block together. Sorting every line across the
                // whole page interleaves two-column exercises and corrupts question order.
                latinText?.textBlocks
                    ?.sortedWith(compareBy<com.google.mlkit.vision.text.Text.TextBlock> { it.boundingBox?.top ?: 0 }
                        .thenBy { it.boundingBox?.left ?: 0 })
                    ?.forEach { block ->
                        val blockTop = block.boundingBox?.top ?: 0
                        val blockLeft = block.boundingBox?.left ?: 0
                        block.lines.sortedWith(compareBy<com.google.mlkit.vision.text.Text.Line> { it.boundingBox?.top ?: 0 }
                            .thenBy { it.boundingBox?.left ?: 0 }).forEach { line ->
                            val value = line.text.trim()
                            if (value.isNotBlank() && !devanagariPattern.containsMatchIn(value)) {
                                orderedLines.add(OcrLine(blockTop, blockLeft,
                                    line.boundingBox?.top ?: blockTop, line.boundingBox?.left ?: blockLeft, value))
                            }
                        }
                    }

                // Accept Devanagari recognizer output only when the line really contains
                // Hindi characters; it often hallucinates Latin fragments on English pages.
                devanagariText?.textBlocks
                    ?.sortedWith(compareBy<com.google.mlkit.vision.text.Text.TextBlock> { it.boundingBox?.top ?: 0 }
                        .thenBy { it.boundingBox?.left ?: 0 })
                    ?.forEach { block ->
                        val blockTop = block.boundingBox?.top ?: 0
                        val blockLeft = block.boundingBox?.left ?: 0
                        block.lines.sortedWith(compareBy<com.google.mlkit.vision.text.Text.Line> { it.boundingBox?.top ?: 0 }
                            .thenBy { it.boundingBox?.left ?: 0 }).forEach { line ->
                            val value = line.text.trim()
                            if (value.isNotBlank() && devanagariPattern.containsMatchIn(value)) {
                                orderedLines.add(OcrLine(blockTop, blockLeft,
                                    line.boundingBox?.top ?: blockTop, line.boundingBox?.left ?: blockLeft, value))
                            }
                        }
                    }

                val seenLines = mutableSetOf<String>()
                recognizedText = orderedLines
                    .sortedWith(compareBy<OcrLine> { it.blockTop }.thenBy { it.blockLeft }
                        .thenBy { it.lineTop }.thenBy { it.lineLeft })
                    .mapNotNull { line ->
                        val normalized = line.text.replace(Regex("\\s+"), " ").trim()
                        val key = normalized.lowercase()
                        if (key.isBlank() || !seenLines.add(key)) null else normalized
                    }.joinToString("\n")
                resultView.text = if (recognizedText.isBlank()) {
                    "No readable text found. Try a clearer, well-lit photo."
                } else recognizedText
                askJarvisButton.isEnabled = recognizedText.isNotBlank()
                if (recognizedText.isNotBlank()) saveLensHistory(recognizedText)
            }.addOnFailureListener {
                resultView.text = "Could not read this image. Please try again."
            }
        } catch (_: Exception) {
            resultView.text = "Could not open the photo. Please try again."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(2, 8, 16))
        }
        val title = TextView(this).apply {
            text = "JARVIS • HINDI + ENGLISH LENS"
            textSize = 22f
            setTextColor(Color.CYAN)
        }
        val button = Button(this).apply {
            text = "TAKE PHOTO & READ TEXT"
            setOnClickListener { capturePhoto() }
        }
        val history = Button(this).apply {
            text = "LENS HISTORY"
            setOnClickListener { showLensHistory() }
        }
        val copy = Button(this).apply {
            text = "COPY RECOGNIZED TEXT"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS OCR", resultView.text))
                resultView.text = resultView.text.toString() + "\n\nCopied."
            }
        }
        askJarvisButton = Button(this).apply {
            text = "ASK JARVIS ABOUT THIS PAGE"
            isEnabled = false
            setOnClickListener {
                if (recognizedText.isNotBlank()) {
                    setResult(Activity.RESULT_OK, android.content.Intent().putExtra(EXTRA_RECOGNIZED_TEXT, recognizedText))
                    finish()
                }
            }
        }
        resultView = TextView(this).apply {
            text = "Capture a document, sign or printed page. Hindi and English OCR runs on-device."
            textSize = 17f
            setTextColor(Color.WHITE)
            setTextIsSelectable(true)
            setPadding(0, 24, 0, 12)
        }
        val scroll = ScrollView(this).apply { addView(resultView) }
        root.addView(title)
        root.addView(button)
        root.addView(history)
        root.addView(copy)
        root.addView(askJarvisButton)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun saveLensHistory(text: String) {
        val prefs = getSharedPreferences("jarvis_lens_history", MODE_PRIVATE)
        val old = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrDefault(JSONArray())
        val updated = JSONArray()
        updated.put(JSONObject().put("text", text).put("time", System.currentTimeMillis()))
        for (i in 0 until minOf(old.length(), 39)) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("text") != text) updated.put(item)
        }
        prefs.edit().putString("items", updated.toString()).apply()
    }

    private fun showLensHistory() {
        val prefs = getSharedPreferences("jarvis_lens_history", MODE_PRIVATE)
        val items = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrDefault(JSONArray())
        if (items.length() == 0) {
            AlertDialog.Builder(this).setTitle("Lens History")
                .setMessage("Abhi koi purana Lens scan saved nahi hai.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = Array(items.length()) { index ->
            val item = items.optJSONObject(index) ?: JSONObject()
            val time = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                .format(Date(item.optLong("time")))
            val preview = item.optString("text").replace(Regex("\\s+"), " ").take(85)
            "$time\n$preview"
        }
        AlertDialog.Builder(this).setTitle("Lens History • Purane scans")
            .setItems(labels) { _, which ->
                val item = items.optJSONObject(which)
                recognizedText = item?.optString("text").orEmpty()
                resultView.text = recognizedText
                askJarvisButton.isEnabled = recognizedText.isNotBlank()
            }
            .setNegativeButton("Close", null).show()
    }

    private fun capturePhoto() {
        try {
            val file = File.createTempFile("jarvis_ocr_", ".jpg", cacheDir)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            photoUri = uri
            takePhoto.launch(uri)
        } catch (_: Exception) {
            resultView.text = "Camera could not be opened. Check camera app availability."
        }
    }

    companion object {
        const val EXTRA_RECOGNIZED_TEXT = "com.jarvisai.assistant.RECOGNIZED_TEXT"
    }

    override fun onDestroy() {
        latinRecognizer.close()
        devanagariRecognizer.close()
        super.onDestroy()
    }
}
