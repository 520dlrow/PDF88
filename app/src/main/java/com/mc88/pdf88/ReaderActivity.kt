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
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ReaderActivity : AppCompatActivity() {

    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var currentPage = 0
    private var pageCount = 0
    private lateinit var ivPdfPage: ImageView
    private lateinit var pdfUriString: String

    private val matrix = Matrix()
    private var lastX = 0f
    private var lastY = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID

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
        val btnBack = findViewById<Button>(R.id.btnBack)
        val btnBookmark = findViewById<Button>(R.id.btnBookmark)
        val btnPrev = findViewById<Button>(R.id.btnPrev)
        val btnNext = findViewById<Button>(R.id.btnNext)
        val btnZoomIn = findViewById<Button>(R.id.btnZoomIn)
        val btnZoomOut = findViewById<Button>(R.id.btnZoomOut)

        pdfUriString = intent.getStringExtra("pdfUri") ?: ""

        try {
            val uri = Uri.parse(pdfUriString)
            fileDescriptor = contentResolver.openFileDescriptor(uri, "r")
            if (fileDescriptor != null) {
                pdfRenderer = PdfRenderer(fileDescriptor!!)
                pageCount = pdfRenderer?.pageCount ?: 0
                val savedPage = prefs.getInt("bm_$pdfUriString", 0)
                currentPage = if (savedPage < pageCount) savedPage else 0
                showPage(currentPage)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Error opening PDF", Toast.LENGTH_SHORT).show()
            finish()
        }

        btnBack.setOnClickListener { finish() }

        btnBookmark.setOnClickListener {
            prefs.edit().putInt("bm_$pdfUriString", currentPage).apply()
            Toast.makeText(this, "Page ${currentPage + 1} sauvegardée!", Toast.LENGTH_SHORT).show()
        }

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

        btnZoomIn.setOnClickListener {
            applyZoom(1.3f)
        }

        btnZoomOut.setOnClickListener {
            applyZoom(0.7f)
        }

        setupTouchListener()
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
