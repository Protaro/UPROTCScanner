package com.example.uprotcscanner

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Suppress("DEPRECATION")
class MainActivity : AppCompatActivity() {

    // Store LRNs (or fallback keys) to prevent duplicates
    private val addedRows = mutableSetOf<String>()

    // Mapping LRN -> name (existing)
    private val studentMap = mutableMapOf<String, String>()

    // NEW: mapping LRN -> unit (resolves your "unitMap" unresolved reference)
    private val lrnToUnit = mutableMapOf<String, String>()

    private var lastResetDate: String = ""

    private lateinit var btnLogDemerits: Button
    private lateinit var tableLayout: TableLayout
    private lateinit var editTextName: AutoCompleteTextView
    private lateinit var editTextLRN: AutoCompleteTextView
    private lateinit var btnScan: FloatingActionButton
    private lateinit var btnAddRow: Button
    private lateinit var btnClear: Button
    private lateinit var sharedPreferences: android.content.SharedPreferences
    private lateinit var firestore: FirebaseFirestore

    private lateinit var nameAdapter: ArrayAdapter<String>
    private lateinit var lrnAdapter: ArrayAdapter<String>
    private var userEmail: String = ""
    private var userCollection: String = ""
    private val firestoreListenerMap = mutableMapOf<String, com.google.firebase.firestore.ListenerRegistration>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        window.statusBarColor = ContextCompat.getColor(this, R.color.my_primary)

        firestore = FirebaseFirestore.getInstance()
        sharedPreferences = getSharedPreferences("UserPrefs", MODE_PRIVATE)

        userEmail = sharedPreferences.getString("user_email", "") ?: ""

        // Redirect admin
        if (userEmail.contains("admin@rotc.com")) {
            Log.d("MainActivity", "User is admin, redirecting to AdminActivity.")
            startActivity(Intent(this, AdminActivity::class.java))
            finish()
            return
        }

        userCollection = when {
            userEmail.contains("alpha@rotc.com") -> "Alpha"
            userEmail.contains("bravo@rotc.com") -> "Bravo"
            userEmail.contains("honor@rotc.com") -> "Honor"
            else -> "Default"
        }

        Log.d("MainActivity", "User Collection: $userCollection")

        // Initialize UI
        tableLayout = findViewById(R.id.idTableLayoutAttendance)
        editTextName = findViewById(R.id.idEdtName)
        editTextLRN = findViewById(R.id.idEdtLRN)
        btnScan = findViewById(R.id.fabScan)
        btnAddRow = findViewById(R.id.idBtnAddRow)
        btnClear = findViewById(R.id.idBtnClear)

        nameAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line)
        lrnAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line)
        editTextName.setAdapter(nameAdapter)
        editTextLRN.setAdapter(lrnAdapter)
        editTextLRN.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        btnLogDemerits = findViewById(R.id.idBtnLogDemerits)


        fetchAutofillSuggestions()
        setupLogoutButton()
        setupEventListeners()
        setupAttendanceListener()   // Firestore real-time listener
        fetchAttendanceFromFirestore(showToast = false) // Initial load silently
        scheduleMidnightReset()

        lastResetDate = sharedPreferences.getString("last_reset_date", "") ?: ""
        val today = getCurrentDate()

        if (today != lastResetDate) {
            resetAttendanceTable()
            sharedPreferences.edit {
                putString("last_reset_date", today)
            }
        }
    }

    private val resetHandler = android.os.Handler()
    private val resetRunnable = Runnable {
        resetAttendanceTable()
        val today = getCurrentDate()
        sharedPreferences.edit {
            putString("last_reset_date", today)
        }
        scheduleMidnightReset() // reschedule for the next midnight
    }

    private fun scheduleMidnightReset() {
        val now = java.util.Calendar.getInstance()
        val midnight = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val delay = midnight.timeInMillis - now.timeInMillis
        resetHandler.postDelayed(resetRunnable, delay)
    }

    private fun resetAttendanceTable() {
        // Clear all rows except header
        val headerCount = 1
        while (tableLayout.childCount > headerCount) {
            tableLayout.removeViewAt(headerCount)
        }
        addedRows.clear()
        Toast.makeText(this, "Attendance reset for new day", Toast.LENGTH_SHORT).show()
    }

    private fun fetchAutofillSuggestions() {
        if (userCollection.isNotEmpty()) {
            firestore.collection(userCollection).get()
                .addOnSuccessListener { documents ->
                    studentMap.clear()
                    lrnToUnit.clear()
                    for (document in documents) {
                        val lrn = document.id
                        val name = document.getString("name") ?: ""
                        val unit = document.getString("unit") ?: ""
                        if (name.isNotEmpty()) studentMap[lrn] = name
                        if (unit.isNotEmpty()) lrnToUnit[lrn] = unit
                    }
                    nameAdapter.clear()
                    nameAdapter.addAll(studentMap.values)
                    lrnAdapter.clear()
                    lrnAdapter.addAll(studentMap.keys)
                }
                .addOnFailureListener { e ->
                    Log.e("Firestore", "Error fetching students: ${e.message}")
                }
        }
    }

    private fun setupLogoutButton() {
        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            sharedPreferences.edit {
                putBoolean("isLoggedIn", false)
                putLong("logTime", 0)
            }
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun setupEventListeners() {
        btnScan.setOnClickListener {
            val intent = Intent(this, ScannerActivity::class.java)
            scannerLauncher.launch(intent)
        }

        btnLogDemerits.setOnClickListener {
            val intent = Intent(this, DemeritActivity::class.java)
            startActivity(intent)
        }


        btnAddRow.setOnClickListener {
            val name = editTextName.text.toString().trim()
            val lrn = editTextLRN.text.toString().trim()

            if (name.isEmpty() || lrn.isEmpty()) {
                Toast.makeText(this, "Enter both LRN and Name", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (studentMap[lrn] != name) {
                Toast.makeText(this, "Name and LRN don’t match records", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // check uniqueness via LRN
            if (addedRows.contains(lrn)) {
                Toast.makeText(this, "Cadet already added today", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val timestamp = getCurrentTimestamp()
            val unit = lrnToUnit[lrn] ?: "Unknown"

            // Add locally (offline-first) and mark LRN as added
            addRowToTable(lrn, unit, name, timestamp)
            addedRows.add(lrn)

            // Persist to Firestore (listener will ignore duplicate because of addedRows)
            addAttendanceToFirestore(lrn, name, unit, timestamp)

            editTextName.text.clear()
            editTextLRN.text.clear()
        }

        btnClear.setOnClickListener {
            editTextLRN.text.clear()
            editTextName.text.clear()
        }

        editTextLRN.setOnItemClickListener { _, _, position, _ ->
            val selectedLRN = lrnAdapter.getItem(position)
            editTextName.setText(studentMap[selectedLRN])
        }

        editTextName.setOnItemClickListener { _, _, position, _ ->
            val selectedName = nameAdapter.getItem(position)
            val selectedLRN = studentMap.entries.find { it.value == selectedName }?.key
            editTextLRN.setText(selectedLRN)
        }
    }

    private val scannerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.getStringExtra("SCAN_RESULT")?.let { handleScannedData(it) }
            }
        }

    private fun handleScannedData(scannedData: String) {
        val parts = scannedData.split(",")
        if (parts.size != 3) {
            Toast.makeText(this, "QR code format invalid", Toast.LENGTH_SHORT).show()
            return
        }

        val lrn = parts[0].trim()
        val name = parts[1].trim()
        val unit = parts[2].trim()

        if (studentMap[lrn] == name) {
            // Prevent duplicate scans for same LRN today
            if (addedRows.contains(lrn)) {
                Toast.makeText(this, "Cadet already scanned today", Toast.LENGTH_SHORT).show()
                return
            }

            val timestamp = getCurrentTimestamp()

            // Add locally and mark LRN as added (offline-first)
            addRowToTable(lrn, unit, name, timestamp)
            addedRows.add(lrn)

            // Persist to Firestore
            addAttendanceToFirestore(lrn, name, unit, timestamp)
        } else {
            Toast.makeText(this, "Invalid QR data", Toast.LENGTH_SHORT).show()
        }
    }

    // Now includes LRN so Firestore documents store it
    private fun addAttendanceToFirestore(lrn: String, name: String, unit: String, timestamp: String) {
        val currentDate = getCurrentDate()
        val data = mapOf(
            "lrn" to lrn,
            "name" to name,
            "unit" to unit,
            "timestamp" to timestamp
        )

        val batchCollections = listOf("$userCollection Attendance", "$unit Attendance")
        for (col in batchCollections) {
            firestore.collection(col).document(currentDate)
                .set(mapOf(timestamp to data), SetOptions.merge())
        }
    }

    private fun setupAttendanceListener() {
        val attendanceCollection = "$userCollection Attendance"
        val listener = firestore.collection(attendanceCollection)
            .document(getCurrentDate())
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null && snapshot.exists()) {
                    val data = snapshot.data ?: return@addSnapshotListener
                    for ((_, entryAny) in data) {
                        val entry = entryAny as? Map<*, *> ?: continue
                        val unit = entry["unit"]?.toString() ?: "Unknown"
                        val name = entry["name"]?.toString() ?: "Unknown"
                        val timestamp = entry["timestamp"]?.toString() ?: getCurrentTimestamp()

                        // Prefer stored LRN; fallback to lookup by name or a composite key
                        val lrnValue = entry["lrn"]?.toString()
                            ?: studentMap.entries.find { it.value == name }?.key
                            ?: "$unit|$name"

                        // addRowToTable will ignore duplicates using addedRows
                        addRowToTable(lrnValue, unit, name, timestamp)
                    }
                }
            }
        firestoreListenerMap[attendanceCollection] = listener
    }

    private fun fetchAttendanceFromFirestore(showToast: Boolean) {
        val currentDate = getCurrentDate()
        val attendanceCollection = "$userCollection Attendance"

        // Clear old rows except header
        val headerCount = 1
        while (tableLayout.childCount > headerCount) {
            tableLayout.removeViewAt(headerCount)
        }

        // When doing a full refresh, clear addedRows so we rebuild properly.
        // Note: this will allow re-adding rows from Firestore; if you want to preserve offline-only rows, handle differently.
        addedRows.clear()

        firestore.collection(attendanceCollection).document(currentDate)
            .get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    val data = document.data ?: emptyMap<String, Any>()
                    for ((_, entryAny) in data) {
                        val entry = entryAny as? Map<*, *> ?: continue
                        val unit = entry["unit"]?.toString() ?: "Unknown"
                        val name = entry["name"]?.toString() ?: "Unknown"
                        val timestamp = entry["timestamp"]?.toString() ?: getCurrentTimestamp()
                        val lrnValue = entry["lrn"]?.toString()
                            ?: studentMap.entries.find { it.value == name }?.key
                            ?: "$unit|$name"

                        addRowToTable(lrnValue, unit, name, timestamp)
                    }
                    if (showToast) Toast.makeText(this, "Attendance refreshed", Toast.LENGTH_SHORT).show()
                } else if (showToast) {
                    Toast.makeText(this, "No attendance for today yet", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                if (showToast) Toast.makeText(this, "Error loading attendance: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    // Now requires LRN (or fallback key) to deduplicate
    private fun addRowToTable(lrn: String, unit: String, name: String, timestamp: String) {
        // dedupe by LRN (or fallback key)
        if (addedRows.contains(lrn)) return

        val row = TableRow(this).apply {
            addView(createTextView(unit))
            addView(createTextView(name))
            addView(createTextView(timestamp))
        }

        val timestampFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val newTime = timestampFormat.parse(timestamp) ?: Date()

        // Find proper index (after header row at index 0)
        var insertIndex = 1
        while (insertIndex < tableLayout.childCount) {
            val existingRow = tableLayout.getChildAt(insertIndex) as? TableRow ?: break
            val existingTimestamp = (existingRow.getChildAt(2) as TextView).text.toString()
            val existingTime = timestampFormat.parse(existingTimestamp) ?: Date()

            if (newTime.before(existingTime)) break
            insertIndex++
        }

        tableLayout.addView(row, insertIndex)
        addedRows.add(lrn)
    }

    private fun createTextView(text: String) = TextView(this).apply {
        this.text = text
        setPadding(10, 10, 10, 10)
        gravity = Gravity.CENTER
    }

    private fun getCurrentDate(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    private fun getCurrentTimestamp(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    }

    override fun onDestroy() {
        super.onDestroy()
        firestoreListenerMap.values.forEach { it.remove() }
        resetHandler.removeCallbacks(resetRunnable)
    }
}