package com.example.uprotcscanner

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class DemeritActivity : AppCompatActivity() {

    private lateinit var txtDemeritCount: TextView
    private var demeritCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_demerit)

        txtDemeritCount = findViewById(R.id.txtDemeritCount)

        val checkBoxes = listOf(
            findViewById<CheckBox>(R.id.checkboxHair),
            findViewById<CheckBox>(R.id.checkboxShirt),
            findViewById<CheckBox>(R.id.checkboxPants)
            // Add other checkboxes here (Nails, Nameplate, etc.)
        )

        // Count demerits
        for (cb in checkBoxes) {
            cb.setOnCheckedChangeListener { _, _ ->
                updateDemeritCount(checkBoxes)
            }
        }

        // Back button
        findViewById<Button>(R.id.btnBackToMain).setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun updateDemeritCount(checkBoxes: List<CheckBox>) {
        demeritCount = checkBoxes.count { it.isChecked }
        txtDemeritCount.text = "Demerits: $demeritCount"
    }
}
