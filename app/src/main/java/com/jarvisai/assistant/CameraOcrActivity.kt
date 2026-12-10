package com.jarvisai.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Hindi/English Lens: OCR, visual question answering and encrypted local history. */
class CameraOcrActivity : ComponentActivity() {
    private lateinit var resultView: TextView
    private var photoUri: Uri? = null
    private var latestText = ""
    private var latestAnswer = ""
    private val secureStore by lazy { SecureStore(this) }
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
        readAndAnswer(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(android.graphics.Color.rgb(2, 8, 16))
        }
        val title = TextView(this).apply {
            text = "JARVIS • HINDI + ENGLISH LENS"
            textSize = 21f
            setTextColor(android.graphics.Color.CYAN)
        }
        val take = Button(this).apply {
            text = "TAKE PHOTO & GET ANSWER"
            setOnClickListener { capturePhoto() }
        }
        val history = Button(this).apply {
            text = "LENS HISTORY"
            setOnClickListener { showHistory() }
        }
        val copy = Button(this).apply {
            text = "COPY ANSWER"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS Lens answer", latestAnswer.ifBlank { resultView.text }))
                resultView.text = resultView.text.toString() + "\n\nAnswer copied."
            }
        }
        resultView = TextView(this).apply {
            text = "Take a clear photo of a book page. JARVIS will read it and solve the visible questions."
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
            setTextIsSelectable(true)
            setPadding(0, 20, 0, 12)
        }
        val scroll = ScrollView(this).apply { addView(resultView) }
        root.addView(title)
        root.addView(take)
        root.addView(history)
        root.addView(copy)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun readAndAnswer(uri: Uri) {
        resultView.text = "Reading the page and solving its questions…\nPlease wait."
        try {
            val image = InputImage.fromFilePath(this, uri)
            val latinTask = latinRecognizer.process(image)
            val devanagariTask = devanagariRecognizer.process(image)
            Tasks.whenAllComplete(latinTask, devanagariTask).addOnSuccessListener { completed ->
                val latin = if (latinTask.isSuccessful) (latinTask.result as? Text)?.text.orEmpty() else ""
                val devanagari = if (devanagariTask.isSuccessful) (devanagariTask.result as? Text)?.text.orEmpty() else ""
                latestText = listOf(latin, devanagari).filter { it.isNotBlank() }
                    .distinct().joinToString("\n--- OCR alternate reading ---\n").take(12000)
                answerPhoto(uri)
            }.addOnFailureListener {
                latestText = ""
                answerPhoto(uri)
            }
        } catch (e: Exception) {
            resultView.text = "Could not open the photo. " + (e.message ?: "Please try again.")
        }
    }

    private fun answerPhoto(uri: Uri) {
        runOnUiThread { resultView.text = "JARVIS is checking the photo and preparing the answers…" }
        Thread {
            try {
                val prompt = """You are JARVIS, a careful school tutor. Read the photographed book/exercise page and answer the actual questions visible on it.
Rules:
- Identify each question accurately from the photo. Do not invent or rewrite a different question.
- Give the correct answer directly, in the same order as the page.
- Use simple, age-appropriate language. Answer in the language used by each question.
- Include question numbers. For MCQs, state the correct option and answer.
- If a part is genuinely unreadable, identify that question and ask for a clearer photo instead of guessing.
OCR candidates (may contain mistakes; use the photo as the source of truth):
""" + if (latestText.isBlank()) "[No reliable OCR text; inspect the photo carefully.]" else latestText
                val provider = secureStore.get("feature_provider", secureStore.get("provider", "Gemini"))
                // Lens uses its independent Feature Provider key, falling back to the matching
                // existing provider key for users upgrading from an older build.
                val key = secureStore.get("feature_api_key", "").ifBlank {
                    if (provider == "Gemini") secureStore.get("gemini_api_key", "").ifBlank { secureStore.get("apiKey", "") }
                    else secureStore.get("apiKey", "")
                }
                val model = if (provider == secureStore.get("provider", "Gemini")) {
                    secureStore.get("model", if (provider == "Groq") "openai/gpt-oss-120b" else "gemini-3.8-flash")
                } else if (provider == "Groq") "openai/gpt-oss-120b" else "gemini-3.8-flash"
                val endpoint = secureStore.get("endpoint", "")
                val imageData = compressAsDataUrl(uri)
                val answer = when (provider) {
                    "Gemini" -> AiEngine.analyzeGeminiImage(key, model, imageData, prompt)
                    "Groq" -> AiEngine.analyzeGroqImage(key, imageData, prompt)
                    else -> {
                        if (latestText.isBlank()) throw IllegalStateException("Select Gemini or Groq in Settings for photo-based Lens.")
                        AiEngine.chat(provider, key, model, endpoint, emptyList(),
                            prompt + "\n\nUse this OCR text carefully; correct obvious OCR mistakes and do not invent missing questions.")
                    }
                }
                latestAnswer = answer
                saveHistory(latestText, answer)
                runOnUiThread {
                    resultView.text = "JARVIS ANSWER\n\n" + answer + "\n\n--------------------\nREAD TEXT (OCR)\n" + latestText
                }
            } catch (e: Exception) {
                runOnUiThread {
                    resultView.text = "Could not answer this photo. " + (e.message ?: "Please try a clearer photo.") +
                        "\n\nRecognized text:\n" + latestText
                }
            }
        }.start()
    }

    private fun compressAsDataUrl(uri: Uri): String {
        val source = contentResolver.openInputStream(uri).use { input ->
            BitmapFactory.decodeStream(input) ?: throw IllegalStateException("Could not decode photo.")
        }
        val maxSide = 1500
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(
            source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true
        ) else source
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 78, bytes)
        if (bitmap !== source) bitmap.recycle()
        source.recycle()
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    private fun saveHistory(question: String, answer: String) {
        val items = runCatching { JSONArray(secureStore.get("lens_history", "[]")) }.getOrDefault(JSONArray())
        items.put(JSONObject().put("question", question.take(5000))
            .put("answer", answer.take(8000)).put("time", System.currentTimeMillis()))
        while (items.length() > 40) items.remove(0)
        secureStore.put("lens_history", items.toString())
    }

    private fun showHistory() {
        val items = runCatching { JSONArray(secureStore.get("lens_history", "[]")) }.getOrDefault(JSONArray())
        if (items.length() == 0) {
            resultView.text = "No Lens history yet. Take a photo and ask JARVIS to solve it."
            return
        }
        val out = StringBuilder("LENS HISTORY • MOST RECENT FIRST\n\n")
        for (i in items.length() - 1 downTo 0) {
            val item = items.optJSONObject(i) ?: continue
            val date = java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
                .format(java.util.Date(item.optLong("time")))
            out.append("[").append(date).append("]\n")
                .append("ANSWER:\n").append(item.optString("answer")).append("\n\n")
                .append("--------------------\n\n")
        }
        resultView.text = out.toString()
    }

    private fun capturePhoto() {
        try {
            val file = File.createTempFile("jarvis_lens_", ".jpg", cacheDir)
            val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
            photoUri = uri
            takePhoto.launch(uri)
        } catch (_: Exception) {
            resultView.text = "Camera could not be opened. Check camera app availability."
        }
    }

    override fun onDestroy() {
        latinRecognizer.close()
        devanagariRecognizer.close()
        super.onDestroy()
    }
}
