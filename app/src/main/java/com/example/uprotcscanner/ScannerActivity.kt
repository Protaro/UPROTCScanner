package com.example.uprotcscanner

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
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ScannerActivity : AppCompatActivity() {

    private lateinit var cameraPreview: PreviewView
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var barcodeScanner: com.google.mlkit.vision.barcode.BarcodeScanner
    private lateinit var insetsController: WindowInsetsControllerCompat
    private lateinit var flashOverlay: View

    private var userEmail: String = ""
    private lateinit var sharedPreferences: android.content.SharedPreferences
    private val db = FirebaseFirestore.getInstance()
    private val toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)

    private val scannedCodes = mutableSetOf<String>()
    private var lastScanTime = 0L
    private val scanCooldown = 1000L // 1 second cooldown

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        sharedPreferences = getSharedPreferences("UserPrefs", MODE_PRIVATE)
        userEmail = sharedPreferences.getString("user_email", "") ?: ""

        WindowCompat.setDecorFitsSystemWindows(window, false)
        insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        cameraPreview = findViewById(R.id.cameraPreview)
        flashOverlay = findViewById(R.id.flashOverlay)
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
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

    @OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            barcodeScanner.process(image)
                .addOnSuccessListener { barcodes ->
                    for (barcode in barcodes) {
                        val rawValue = barcode.rawValue ?: continue
                        if (!scannedCodes.contains(rawValue) && System.currentTimeMillis() - lastScanTime > scanCooldown) {
                            lastScanTime = System.currentTimeMillis()
                            scannedCodes.add(rawValue)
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
            Log.e("ScannerActivity", "Invalid QR format: $rawValue")
            return
        }

        val lrn = parts[0].trim()
        val name = parts[1].trim()
        val unit = parts[2].trim()

        if (isAdmin()) {
            Log.d("ScannerActivity", "Admin detected. Saving student $name ($lrn) to collection based on unit $unit")
            saveStudentAdmin(lrn, name, unit)
        } else {
            Log.d("ScannerActivity", "Normal user. Logging attendance for $name ($lrn)")
            checkAndSaveAttendance(lrn, name, unit)
        }
    }

    private fun checkAndSaveAttendance(lrn: String, name: String, unit: String) {
        val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val userCollection = determineUserCollection(userEmail)
        val userAttendanceDoc = db.collection("$userCollection Attendance").document(currentDate)

        userAttendanceDoc.get().addOnSuccessListener { document ->
            if (document.exists() && document.data?.containsKey(lrn) == true) {
                Log.d("ScannerActivity", "LRN $lrn already logged today")
                Toast.makeText(this, "$name already marked present", Toast.LENGTH_SHORT).show()
            } else {
                saveAttendance(lrn, name, unit)
            }
        }.addOnFailureListener { e ->
            Log.e("ScannerActivity", "Failed to check LRN: $lrn", e)
        }
    }

    private fun saveAttendance(lrn: String, name: String, unit: String) {
        val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val timeOnly = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val userCollection = determineUserCollection(userEmail)

        val attendanceData = mapOf("name" to name, "unit" to unit, "timestamp" to timeOnly)

        val batch = db.batch()
        val userDoc = db.collection("$userCollection Attendance").document(currentDate)
        val unitDoc = db.collection("$unit Attendance").document(currentDate)

        batch.set(userDoc, mapOf(timeOnly to attendanceData), SetOptions.merge())
        batch.set(unitDoc, mapOf(timeOnly to attendanceData), SetOptions.merge())

        batch.commit()
            .addOnSuccessListener { Log.d("ScannerActivity", "Attendance saved for $name ($lrn)") }
            .addOnFailureListener { e -> Log.e("ScannerActivity", "Failed to save attendance", e) }

        Toast.makeText(this, "$name marked present", Toast.LENGTH_SHORT).show()
    }

    private fun showFlash() {
        flashOverlay.setBackgroundColor(Color.argb(150, 255, 255, 255))
        flashOverlay.visibility = View.VISIBLE
        Handler(Looper.getMainLooper()).postDelayed({
            flashOverlay.visibility = View.GONE
        }, 150)
    }

    private fun determineUserCollection(email: String): String {
        return when {
            email.contains("alpha@rotc.com") -> "Alpha"
            email.contains("bravo@rotc.com") -> "Bravo"
            email.contains("honor@rotc.com") -> "Honor"
            else -> "Default"
        }
    }

    private fun isAdmin(): Boolean {
        return userEmail.contains("admin") || userEmail.contains("superuser")
    }

    private fun saveStudentAdmin(lrn: String, name: String, unit: String) {
        val targetCollection = when (unit.uppercase(Locale.getDefault())) {
            "RESCUE", "UPM" -> "Bravo"
            "INFANTRY", "FIELD ARTILLERY" -> "Alpha"
            "BAND", "RAYADILLO" -> "Honor"
            else -> "Others"
        }

        val studentData = mapOf("name" to name, "unit" to unit)
        db.collection(targetCollection).document(lrn).set(studentData)
            .addOnSuccessListener { Log.d("ScannerActivity", "Saved $name ($lrn) to $targetCollection") }
            .addOnFailureListener { e -> Log.e("ScannerActivity", "Failed to save $name ($lrn)", e) }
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
        cameraExecutor.shutdown()
        barcodeScanner.close()
        toneGen.release()
    }

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 10
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA)
    }
}
