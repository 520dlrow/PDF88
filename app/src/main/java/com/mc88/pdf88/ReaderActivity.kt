package com.mc88.pdf88

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.extractor.WordExtractor
import org.apache.poi.xwpf.extractor.XWPFWordExtractor
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xslf.extractor.XSLFPowerPointExtractor
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xssf.extractor.XSSFExcelExtractor
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.apache.poi.hssf.extractor.ExcelExtractor
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hslf.extractor.PowerPointExtractor
import org.apache.poi.hslf.usermodel.HSLFSlideShow
import java.io.BufferedReader
import java.io.InputStreamReader

class ReaderActivity : AppCompatActivity() {

    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var currentPage = 0
    private var pageCount = 0
    
    private lateinit var ivPdfPage: ImageView
    private lateinit var tvTextContent: TextView
    private lateinit var scrollViewText: ScrollView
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
            "doc", "docx", "xls", "xlsx", "ppt", "pptx" -> {
                setupTextMode()
                loadOfficeFile(extension)
                btnZoomIn.setOnClickListener { changeTextSize(2f) }
                btnZoomOut.setOnClickListener { changeTextSize(-2f) }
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
        navControls.visibility = View.GONE
        btnBookmark.visibility = View.GONE
        zoomControls.visibility = View.VISIBLE
    }

    private fun setupPdfMode() {
        tvTextContent.visibility = View.GONE
        scrollViewText.visibility = View.GONE
        ivPdfPage.visibility = View.VISIBLE
        navControls.visibility = View.VISIBLE
        btnBookmark.visibility = View.VISIBLE
        zoomControls.visibility = View.VISIBLE
        setupTouchListener()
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

    private fun loadOfficeFile(extension: String) {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val uri = Uri.parse(fileUriString)
                val inputStream = contentResolver.openInputStream(uri)
                var extractedText = ""

                when (extension) {
                    "docx" -> {
                        val doc = XWPFDocument(inputStream)
                        val extractor = XWPFWordExtractor(doc)
                        extractedText = extractor.text
                        extractor.close()
                    }
                    "doc" -> {
                        val doc = HWPFDocument(inputStream)
                        val extractor = WordExtractor(doc)
                        extractedText = extractor.text
                        extractor.close()
                    }
                    "xlsx" -> {
                        val workbook = XSSFWorkbook(inputStream)
                        val extractor = XSSFExcelExtractor(workbook)
                        extractedText = extractor.text
                        extractor.close()
                    }
                    "xls" -> {
                        val workbook = HSSFWorkbook(inputStream)
                        val extractor = ExcelExtractor(workbook)
                        extractedText = extractor.text
                        extractor.close()
                    }
                    "pptx" -> {
                        val slideShow = XMLSlideShow(inputStream)
                        val extractor = XSLFPowerPointExtractor(slideShow)
                        extractedText = extractor.text
                        extractor.close()
                    }
                    "ppt" -> {
                        val slideShow = HSLFSlideShow(inputStream)
                        val extractor = PowerPointExtractor(slideShow)
                        extractedText = extractor.text
                        extractor.close()
                    }
                }
                inputStream?.close()

                withContext(Dispatchers.Main) {
                    tvTextContent.text = extractedText.ifEmpty { "No text found in this document." }
                    progressBar.visibility = View.GONE
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    tvTextContent.text = "Failed to read Office file. It might be corrupted or too complex."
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
