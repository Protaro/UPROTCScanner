package com.uprotcscanner.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.AppCompatAutoCompleteTextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.uprotcscanner.R
import com.uprotcscanner.ScannerActivity
import com.uprotcscanner.data.AttendanceRepository
import com.uprotcscanner.data.AttendanceResult

class InputBottomSheetFragment : BottomSheetDialogFragment() {

    private lateinit var nameInput: AppCompatAutoCompleteTextView

    private val scannerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            dismiss()
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_input_bottom_sheet, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        nameInput = view.findViewById(R.id.nameInput)

        val names = mutableListOf<String>()
        nameInput.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, names)
        )
        AttendanceRepository.fetchMemberNames { result ->
            names.clear()
            names.addAll(result)
            (nameInput.adapter as? ArrayAdapter<*>)?.notifyDataSetChanged()
        }

        view.findViewById<Button>(R.id.scanQrButton).setOnClickListener {
            scannerLauncher.launch(Intent(requireContext(), ScannerActivity::class.java))
        }

        view.findViewById<Button>(R.id.submitButton).setOnClickListener {
            submitByName()
        }
    }

    private fun submitByName() {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter a name", Toast.LENGTH_SHORT).show()
            return
        }

        AttendanceRepository.findMemberByName(name) { member ->
            if (member == null) {
                Toast.makeText(
                    requireContext(),
                    "Name not found in roster. Scan the member's QR to add them.",
                    Toast.LENGTH_SHORT
                ).show()
                return@findMemberByName
            }
            AttendanceRepository.logAttendance(member.id, member.name, member.unit) { result ->
                handleResult(result)
            }
        }
    }

    private fun handleResult(result: AttendanceResult) {
        when (result) {
            is AttendanceResult.Success -> {
                Toast.makeText(requireContext(), "${result.name} marked present", Toast.LENGTH_SHORT).show()
                dismiss()
            }
            is AttendanceResult.AlreadyPresent -> {
                Toast.makeText(requireContext(), "${result.name} already present", Toast.LENGTH_SHORT).show()
                dismiss()
            }
            AttendanceResult.InvalidUnit -> {
                Toast.makeText(requireContext(), "Invalid unit", Toast.LENGTH_SHORT).show()
            }
            is AttendanceResult.Error -> {
                Toast.makeText(requireContext(), result.message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
