package com.uprotcscanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.uprotcscanner.data.AttendanceRepository
import com.uprotcscanner.data.AttendanceResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ScannerActivity : AppCompatActivity() {

    private lateinit var cameraPreview: PreviewView
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var barcodeScanner: com.google.mlkit.vision.barcode.BarcodeScanner
    private lateinit var flashOverlay: View
    private lateinit var resultOverlay: LinearLayout
    private lateinit var resultStatusText: TextView
    private lateinit var resultNameText: TextView
    private lateinit var resultCompanyText: TextView

    private val toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var lastScanTime = 0L
    private var scanInProgress = false
    private val scanCooldown = 1000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        cameraPreview = findViewById(R.id.cameraPreview)
        flashOverlay = findViewById(R.id.flashOverlay)
        resultOverlay = findViewById(R.id.resultOverlay)
        resultStatusText = findViewById(R.id.resultStatusText)
        resultNameText = findViewById(R.id.resultNameText)
        resultCompanyText = findViewById(R.id.resultCompanyText)

        cameraExecutor = Executors.newSingleThreadExecutor()

        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        barcodeScanner = BarcodeScanning.getClient(options)

        findViewById<Button>(R.id.exitButton).setOnClickListener { finish() }

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissions()
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(cameraPreview.surfaceProvider) }
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                processImageProxy(imageProxy)
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis)
            } catch (e: Exception) {
                Log.e("ScannerActivity", "Use case binding failed", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            barcodeScanner.process(image)
                .addOnSuccessListener { barcodes ->
                    for (barcode in barcodes) {
                        val rawValue = barcode.rawValue ?: continue
                        if (!scanInProgress && System.currentTimeMillis() - lastScanTime > scanCooldown) {
                            scanInProgress = true
                            lastScanTime = System.currentTimeMillis()
                            handleScannedBarcode(rawValue)
                        }
                    }
                }
                .addOnFailureListener { e -> Log.e("ScannerActivity", "Scanning failed", e) }
                .addOnCompleteListener { imageProxy.close() }
        } else imageProxy.close()
    }

    private fun handleScannedBarcode(rawValue: String) {
        toneGen.startTone(ToneGenerator.TONE_CDMA_PIP, 150)
        showFlash()

        val parts = rawValue.split(",")
        if (parts.size < 3) {
            showResult("INVALID QR", "QR format should be ID,name,unit", "", false)
            return
        }

        val id = parts[0].trim()
        val name = parts[1].trim()
        val unit = parts[2].trim()

        AttendanceRepository.logAttendance(id, name, unit) { result ->
            when (result) {
                is AttendanceResult.Success -> {
                    showResult(
                        "CHECKED IN",
                        result.name,
                        "${result.unit} \u2022 ${result.company}",
                        true
                    )
                }
                is AttendanceResult.AlreadyPresent -> {
                    showResult(
                        "ALREADY PRESENT",
                        result.name,
                        result.company,
                        false
                    )
                }
                AttendanceResult.InvalidUnit -> {
                    showResult("INVALID UNIT", name, unit, false)
                }
                is AttendanceResult.Error -> {
                    showResult("ERROR", result.message, "", false)
                }
            }
        }
    }

    private fun showResult(status: String, name: String, company: String, success: Boolean) {
        resultStatusText.text = status
        resultStatusText.setTextColor(
            if (success) Color.rgb(0x00, 0x85, 0x0A) else Color.rgb(0xD3, 0x2F, 0x2F)
        )
        resultNameText.text = name
        resultCompanyText.text = company
        resultOverlay.visibility = View.VISIBLE

        mainHandler.postDelayed({
            resultOverlay.visibility = View.GONE
            scanInProgress = false
        }, 1500)
    }

    private fun showFlash() {
        flashOverlay.setBackgroundColor(Color.argb(150, 255, 255, 255))
        flashOverlay.visibility = View.VISIBLE
        mainHandler.postDelayed({
            flashOverlay.visibility = View.GONE
        }, 150)
    }

    private fun allPermissionsGranted() = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissions() {
        ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) startCamera()
            else {
                Toast.makeText(this, "Camera permission not granted.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        cameraExecutor.shutdown()
        barcodeScanner.close()
        toneGen.release()
    }

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 10
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA)
    }
}
