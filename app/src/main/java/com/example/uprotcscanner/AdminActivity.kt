package com.example.uprotcscanner

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Date
import java.util.Locale

class AdminActivity : AppCompatActivity() {

    private lateinit var mainLayout: LinearLayout
    private lateinit var btnScan: FloatingActionButton
    private lateinit var sharedPreferences: android.content.SharedPreferences

    private val db = FirebaseFirestore.getInstance()

    private val companyUnits = mapOf(
        "Honor" to listOf("RAYADILLO", "BAND"),
        "Alpha" to listOf("INFANTRY", "FIELD ARTILLERY"),
        "Bravo" to listOf("RESCUE", "UPM")
    )

    private val unitColors = mapOf(
        "INFANTRY" to Color.BLACK,
        "FIELD ARTILLERY" to Color.RED,
        "RESCUE" to "#FFA000".toColorInt(), // darker amber
        "UPM" to Color.GREEN,
        "RAYADILLO" to Color.BLUE,
        "BAND" to Color.GRAY
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)  
        setContentView(R.layout.activity_admin)

        sharedPreferences = getSharedPreferences("UserPrefs", MODE_PRIVATE)

        mainLayout = findViewById(R.id.mainLayoutAdmin)
        btnScan = findViewById(R.id.fabScan)

        btnScan.setOnClickListener {
            val intent = Intent(this, ScannerActivity::class.java)
            scannerLauncher.launch(intent)
        }

        setupLogoutButton()
        setupPATTables()
    }

    private val scannerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        }

    private fun setupPATTables() {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val orderedCompanies = listOf("Honor", "Alpha", "Bravo")

        orderedCompanies.forEach { company ->
            val units = companyUnits[company] ?: return@forEach

            val table = TableLayout(this).apply {
                isStretchAllColumns = true
                setPadding(0, 10, 0, 30)
                showDividers = TableLayout.SHOW_DIVIDER_MIDDLE
                dividerDrawable = resources.getDrawable(android.R.drawable.divider_horizontal_bright, null)
            }

            // Header
            val headerRow = TableRow(this)
            val headerText = TextView(this).apply {
                text = company
                setTypeface(typeface, Typeface.BOLD)
                setBackgroundColor("#5B1111".toColorInt())
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(8, 8, 8, 8)
            }
            headerText.layoutParams = TableRow.LayoutParams().apply { span = 4 }
            headerRow.addView(headerText)
            table.addView(headerRow)

            // Map to track row references for updating
            val unitRows = mutableMapOf<String, TableRow>()

            // Add placeholder rows for each unit
            units.forEach { unit ->
                val row = createRow(unit, 0, 0, 0, false, unitColors[unit] ?: Color.BLACK)
                unitRows[unit] = row
                table.addView(row)

                attachListeners(company, unit, today) { present, absent, total ->
                    // Update row for this unit
                    updateRow(unitRows[unit], unit, present, absent, total)

                    // Recalculate totals
                    val totals = unitRows.values.map { extractRowData(it) }
                    val totalPresent = totals.sumOf { it.first }
                    val totalAbsent = totals.sumOf { it.second }
                    val totalCount = totals.sumOf { it.third }

                    // Update totals row
                    val totalRow = if (table.childCount > units.size + 1) {
                        table.getChildAt(table.childCount - 1) as TableRow
                    } else {
                        val newRow = createRow("Total", 0, 0, 0, true, Color.BLACK)
                        table.addView(newRow)
                        newRow
                    }
                    updateRow(totalRow, "Total", totalPresent, totalAbsent, totalCount)
                }
            }

            mainLayout.addView(table)
        }
    }



    private fun attachListeners(
        company: String,
        unit: String,
        today: String,
        onUpdate: (present: Int, absent: Int, total: Int) -> Unit
    ) {
        // Listen for total cadets in this unit
        db.collection(company)
            .whereEqualTo("unit", unit)
            .addSnapshotListener { companySnapshot, e ->
                if (e != null || companySnapshot == null) return@addSnapshotListener
                val total = companySnapshot.size()

                // Listen for attendance on this unit
                db.collection("$unit Attendance")
                    .document(today)
                    .addSnapshotListener { attendanceDoc, _ ->
                        val present = attendanceDoc?.data?.size ?: 0
                        val absent = total - present
                        onUpdate(present, absent, total)
                    }
            }
    }

    private fun createRow(
        name: String,
        present: Int,
        absent: Int,
        total: Int,
        isBold: Boolean,
        color: Int
    ): TableRow {
        val row = TableRow(this).apply {
            // Light grey background for all rows
            setBackgroundColor("#F5F5F5".toColorInt())
        }
        row.addView(makeText(name, isBold, color))
        row.addView(makeText(present.toString(), isBold, color))
        row.addView(makeText(absent.toString(), isBold, color))
        row.addView(makeText(total.toString(), isBold, color))
        return row
    }

    private fun updateRow(
        row: TableRow?,
        name: String,
        present: Int,
        absent: Int,
        total: Int
    ) {
        if (row == null) return
        (row.getChildAt(0) as TextView).text = name
        (row.getChildAt(1) as TextView).text = present.toString()
        (row.getChildAt(2) as TextView).text = absent.toString()
        (row.getChildAt(3) as TextView).text = total.toString()
    }

    private fun makeText(text: String, isBold: Boolean, color: Int) = TextView(this).apply {
        this.text = text
        setPadding(4, 4, 4, 4)
        gravity = Gravity.CENTER
        setTextColor(color)
        if (isBold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = TableRow.LayoutParams(0, TableRow.LayoutParams.WRAP_CONTENT, 1f)
    }

    // Extract values from a row (present, absent, total)
    private fun extractRowData(row: TableRow): Triple<Int, Int, Int> {
        val present = (row.getChildAt(1) as TextView).text.toString().toIntOrNull() ?: 0
        val absent = (row.getChildAt(2) as TextView).text.toString().toIntOrNull() ?: 0
        val total = (row.getChildAt(3) as TextView).text.toString().toIntOrNull() ?: 0
        return Triple(present, absent, total)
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
}
