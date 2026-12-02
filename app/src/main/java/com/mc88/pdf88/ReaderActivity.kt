package com.mc88.pdf88

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.poi.extractor.ExtractorFactory
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class ReaderActivity : AppCompatActivity() {

    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var currentPage = 0
    private var pageCount = 0

    private lateinit var ivPdfPage: ImageView
    private lateinit var tvTextContent: TextView
    private lateinit var scrollViewText: ScrollView
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var zoomControls: LinearLayout
    private lateinit var navControls: LinearLayout
    private lateinit var btnBookmark: Button

    private lateinit var fileUriString: String
    private lateinit var fileName: String

    private val matrix = Matrix()
    private var lastX = 0f
    private var lastY = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var currentTextSize = 18f

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("pdf88_prefs", MODE_PRIVATE)
        when (prefs.getInt("theme_index", 0)) {
            1 -> setTheme(R.style.Theme_PDF88_Dark)
            2 -> setTheme(R.style.Theme_PDF88_Sepia)
            3 -> setTheme(R.style.Theme_PDF88_HC)
            else -> setTheme(R.style.Theme_PDF88)
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader)

        ivPdfPage = findViewById(R.id.ivPdfPage)
        tvTextContent = findViewById(R.id.tvTextContent)
        scrollViewText = findViewById(R.id.scrollViewText)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        zoomControls = findViewById(R.id.zoomControls)
        navControls = findViewById(R.id.navControls)
        btnBookmark = findViewById(R.id.btnBookmark)

        val btnBack = findViewById<Button>(R.id.btnBack)
        val btnPrev = findViewById<Button>(R.id.btnPrev)
        val btnNext = findViewById<Button>(R.id.btnNext)
        val btnZoomIn = findViewById<Button>(R.id.btnZoomIn)
        val btnZoomOut = findViewById<Button>(R.id.btnZoomOut)

        fileUriString = intent.getStringExtra("fileUri") ?: ""
        fileName = intent.getStringExtra("fileName") ?: ""

        btnBack.setOnClickListener { finish() }

        val extension = fileName.substringAfterLast(".", "").lowercase()

        when (extension) {
            "pdf" -> {
                setupPdfMode()
                loadPdf()
                btnZoomIn.setOnClickListener { applyZoom(1.3f) }
                btnZoomOut.setOnClickListener { applyZoom(0.7f) }
                btnPrev.setOnClickListener {
                    if (currentPage > 0) {
                        currentPage--
                        showPage(currentPage)
                    }
                }
                btnNext.setOnClickListener {
                    if (currentPage < pageCount - 1) {
                        currentPage++
                        showPage(currentPage)
                    }
                }
                btnBookmark.setOnClickListener {
                    prefs.edit().putInt("bm_$fileUriString", currentPage).apply()
                    Toast.makeText(this, "Page ${currentPage + 1} saved!", Toast.LENGTH_SHORT).show()
                }
            }
            "txt" -> {
                setupTextMode()
                loadTxt()
                btnZoomIn.setOnClickListener { changeTextSize(2f) }
                btnZoomOut.setOnClickListener { changeTextSize(-2f) }
            }
            "docx", "xlsx", "pptx" -> {
                setupWebViewMode()
                loadOfficeInWebView(extension)
            }
            "doc", "xls", "ppt" -> {
                setupTextMode()
                loadLegacyOfficeFile()
                btnZoomIn.setOnClickListener { changeTextSize(2f) }
                btnZoomOut.setOnClickListener { changeTextSize(-2f) }
            }
            "jpg", "jpeg", "png", "webp", "bmp" -> {
                setupImageMode()
                loadImage()
                btnZoomIn.setOnClickListener { applyZoom(1.3f) }
                btnZoomOut.setOnClickListener { applyZoom(0.7f) }
            }
            else -> {
                setupTextMode()
                tvTextContent.text = "File format not supported."
            }
        }
    }

    private fun setupTextMode() {
        ivPdfPage.visibility = View.GONE
        scrollViewText.visibility = View.VISIBLE
        webView.visibility = View.GONE
        navControls.visibility = View.GONE
        btnBookmark.visibility = View.GONE
        zoomControls.visibility = View.VISIBLE
    }

    private fun setupPdfMode() {
        tvTextContent.visibility = View.GONE
        scrollViewText.visibility = View.GONE
        webView.visibility = View.GONE
        ivPdfPage.visibility = View.VISIBLE
        navControls.visibility = View.VISIBLE
        btnBookmark.visibility = View.VISIBLE
        zoomControls.visibility = View.VISIBLE
        setupTouchListener()
    }

    private fun setupImageMode() {
        tvTextContent.visibility = View.GONE
        scrollViewText.visibility = View.GONE
        webView.visibility = View.GONE
        ivPdfPage.visibility = View.VISIBLE
        navControls.visibility = View.GONE
        btnBookmark.visibility = View.GONE
        zoomControls.visibility = View.VISIBLE
        setupTouchListener()
    }

    private fun setupWebViewMode() {
        ivPdfPage.visibility = View.GONE
        tvTextContent.visibility = View.GONE
        scrollViewText.visibility = View.GONE
        webView.visibility = View.VISIBLE
        navControls.visibility = View.GONE
        btnBookmark.visibility = View.GONE
        zoomControls.visibility = View.GONE
    }

    private fun changeTextSize(delta: Float) {
        currentTextSize += delta
        if (currentTextSize < 10f) currentTextSize = 10f
        if (currentTextSize > 40f) currentTextSize = 40f
        tvTextContent.textSize = currentTextSize
    }

    private fun loadTxt() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val uri = Uri.parse(fileUriString)
                val inputStream = contentResolver.openInputStream(uri)
                val reader = BufferedReader(InputStreamReader(inputStream))
                val stringBuilder = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    stringBuilder.append(line).append("\n")
                }
                reader.close()
                withContext(Dispatchers.Main) {
                    tvTextContent.text = stringBuilder.toString()
                    progressBar.visibility = View.GONE
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@ReaderActivity, "Error reading text file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadImage() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val uri = Uri.parse(fileUriString)
                val inputStream = contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                withContext(Dispatchers.Main) {
                    if (bitmap != null) {
                        ivPdfPage.setImageBitmap(bitmap)
                        matrix.reset()
                        ivPdfPage.imageMatrix = matrix
                    } else {
                        Toast.makeText(this@ReaderActivity, "Failed to load image", Toast.LENGTH_SHORT).show()
                    }
                    progressBar.visibility = View.GONE
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@ReaderActivity, "Error reading image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private inner class AndroidBridge(private val docUrl: String, private val docExt: String) {
        @JavascriptInterface
        fun getFileUrl(): String = docUrl

        @JavascriptInterface
        fun getFileExtension(): String = docExt

        @JavascriptInterface
        fun onRenderSuccess() {
            runOnUiThread {
                progressBar.visibility = View.GONE
            }
        }

        @JavascriptInterface
        fun onRenderError(message: String) {
            runOnUiThread {
                progressBar.visibility = View.GONE
                Toast.makeText(
                    this@ReaderActivity,
                    if (message.isNotBlank()) "Error loading file: $message" else "Error loading file",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadOfficeInWebView(extension: String) {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val uri = Uri.parse(fileUriString)
                val inputStream = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open file stream")
                val tempFile = File(cacheDir, "temp_file.$extension")
                tempFile.outputStream().use { output ->
                    inputStream.copyTo(output)
                }
                inputStream.close()

                val docUrl = "https://appassets.androidplatform.net/cache/temp_file.$extension"

                withContext(Dispatchers.Main) {
                    webView.settings.javaScriptEnabled = true
                    webView.settings.domStorageEnabled = true
                    webView.settings.allowFileAccess = true
                    webView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    webView.webChromeClient = WebChromeClient()

                    webView.removeJavascriptInterface("AndroidBridge")
                    webView.addJavascriptInterface(AndroidBridge(docUrl, extension), "AndroidBridge")

                    val assetLoader = WebViewAssetLoader.Builder()
                        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this@ReaderActivity))
                        .addPathHandler("/cache/", WebViewAssetLoader.InternalStoragePathHandler(this@ReaderActivity, cacheDir))
                        .build()

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUri = request?.url ?: return null
                            return assetLoader.shouldInterceptRequest(reqUri)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: android.webkit.WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                progressBar.visibility = View.GONE
                                Toast.makeText(
                                    this@ReaderActivity,
                                    "Error loading file: ${error?.description ?: "Viewer load failed"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            progressBar.visibility = View.GONE
                            val js = "if (typeof renderDocument === 'function') { renderDocument('$docUrl', '$extension'); }"
                            webView.evaluateJavascript(js, null)
                        }
                    }

                    webView.loadUrl("https://appassets.androidplatform.net/assets/viewer.html")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(
                        this@ReaderActivity,
                        "Error loading file: ${e.localizedMessage ?: "Unknown error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun loadLegacyOfficeFile() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val uri = Uri.parse(fileUriString)
                val inputStream = contentResolver.openInputStream(uri)

                val extractor = ExtractorFactory.createExtractor(inputStream)
                val extractedText = extractor.text
                extractor.close()
                inputStream?.close()

                withContext(Dispatchers.Main) {
                    tvTextContent.text = extractedText.ifEmpty { "No text found." }
                    progressBar.visibility = View.GONE
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    tvTextContent.text = "File too complex or corrupted."
                }
            }
        }
    }

    private fun loadPdf() {
        val prefs = getSharedPreferences("pdf88_prefs", MODE_PRIVATE)
        try {
            val uri = Uri.parse(fileUriString)
            fileDescriptor = contentResolver.openFileDescriptor(uri, "r")
            if (fileDescriptor != null) {
                pdfRenderer = PdfRenderer(fileDescriptor!!)
                pageCount = pdfRenderer?.pageCount ?: 0
                val savedPage = prefs.getInt("bm_$fileUriString", 0)
                currentPage = if (savedPage < pageCount) savedPage else 0
                showPage(currentPage)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Error opening PDF", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchListener() {
        ivPdfPage.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                    activePointerId = event.getPointerId(0)
                }
                MotionEvent.ACTION_MOVE -> {
                    val pointerIndex = event.findPointerIndex(activePointerId)
                    if (pointerIndex != -1) {
                        val x = event.getX(pointerIndex)
                        val y = event.getY(pointerIndex)
                        val dx = x - lastX
                        val dy = y - lastY
                        matrix.postTranslate(dx, dy)
                        ivPdfPage.imageMatrix = matrix
                        lastX = x
                        lastY = y
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val pointerIndex = event.actionIndex
                    val pointerId = event.getPointerId(pointerIndex)
                    if (pointerId == activePointerId) {
                        val newPointerIndex = if (pointerIndex == 0) 1 else 0
                        lastX = event.getX(newPointerIndex)
                        lastY = event.getY(newPointerIndex)
                        activePointerId = event.getPointerId(newPointerIndex)
                    }
                }
            }
            true
        }
    }

    private fun applyZoom(factor: Float) {
        val centerX = ivPdfPage.width / 2f
        val centerY = ivPdfPage.height / 2f
        matrix.postScale(factor, factor, centerX, centerY)
        ivPdfPage.imageMatrix = matrix
    }

    private fun showPage(pageIndex: Int) {
        try {
            pdfRenderer?.openPage(pageIndex)?.use { page ->
                val scale = 3.0f
                val renderWidth = (page.width * scale).toInt()
                val renderHeight = (page.height * scale).toInt()

                val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                val canvas = android.graphics.Canvas(bitmap)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                ivPdfPage.setImageBitmap(bitmap)
                matrix.reset()
                ivPdfPage.imageMatrix = matrix
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pdfRenderer?.close()
        fileDescriptor?.close()
    }
}
