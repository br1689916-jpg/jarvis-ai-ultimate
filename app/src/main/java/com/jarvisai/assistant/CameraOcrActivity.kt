package com.jarvisai.assistant

import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** On-device OCR. The photo is processed locally and is not uploaded to Gemini. */
class CameraOcrActivity : ComponentActivity() {
    private lateinit var resultView: TextView
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap == null) {
            resultView.text = "No photo captured. Tap Take photo to try again."
        } else {
            resultView.text = "Reading text on this device…"
            val image = InputImage.fromBitmap(bitmap, 0)
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                .addOnSuccessListener { result ->
                    resultView.text = result.text.ifBlank { "No readable text found. Try a clearer, well-lit photo." }
                }
                .addOnFailureListener { resultView.text = "Could not read this image. Please try again." }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(android.graphics.Color.rgb(2, 8, 16))
        }
        val title = TextView(this).apply {
            text = "JARVIS • CAMERA OCR"
            textSize = 22f
            setTextColor(android.graphics.Color.CYAN)
        }
        val button = Button(this).apply {
            text = "TAKE PHOTO & READ TEXT"
            setOnClickListener { takePhoto.launch(null) }
        }
        resultView = TextView(this).apply {
            text = "Take a picture of a document, sign or printed text. OCR runs on-device."
            textSize = 17f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 24, 0, 12)
        }
        val scroll = ScrollView(this).apply { addView(resultView) }
        root.addView(title)
        root.addView(button)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }
}
