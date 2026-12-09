package com.jarvisai.assistant

import android.app.Activity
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
                val recognized = completed.mapNotNull { task ->
                    if (task.isSuccessful) (task.result as? Text)?.text?.trim()?.takeIf { it.isNotBlank() } else null
                }.distinct()
                recognizedText = recognized.joinToString("\n\n")
                resultView.text = if (recognizedText.isBlank()) {
                    "No readable text found. Try a clearer, well-lit photo."
                } else recognizedText
                askJarvisButton.isEnabled = recognizedText.isNotBlank()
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
        root.addView(copy)
        root.addView(askJarvisButton)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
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
