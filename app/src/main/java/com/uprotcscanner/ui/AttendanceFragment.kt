package com.uprotcscanner.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.firebase.firestore.ListenerRegistration
import com.uprotcscanner.AttendanceViewModel
import com.uprotcscanner.R
import com.uprotcscanner.data.AttendanceRecord
import com.uprotcscanner.data.AttendanceRepository
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AttendanceFragment : Fragment() {

    private val viewModel: AttendanceViewModel by activityViewModels()

    private lateinit var chipsContainer: LinearLayout
    private lateinit var recycler: RecyclerView
    private lateinit var emptyText: TextView

    private var attendanceListener: ListenerRegistration? = null

    private val adapter = AttendanceAdapter()
    private var allRecords: List<AttendanceRecord> = emptyList()
    private var currentUnitFilter: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val root = inflater.inflate(R.layout.fragment_attendance, container, false)
        chipsContainer = root.findViewById(R.id.unitChipsContainer)
        recycler = root.findViewById(R.id.attendanceRecycler)
        emptyText = root.findViewById(R.id.emptyText)
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        lifecycleScope.launch {
            viewModel.selectedCompany.collectLatest { company ->
                rebuildChips(company)
            }
        }

        lifecycleScope.launch {
            viewModel.selectedUnit.collectLatest { unit ->
                currentUnitFilter = unit
                updateChipStates()
                applyFilter()
            }
        }
    }

    private fun rebuildChips(company: String) {
        chipsContainer.removeAllViews()
        attendanceListener?.remove()

        val allChip = Chip(requireContext()).apply {
            text = "All"
            isCheckable = true
            isChecked = currentUnitFilter == null
            setOnCheckedChangeListener { _, checked ->
                if (checked) viewModel.selectUnit(null)
            }
        }
        chipsContainer.addView(allChip)

        AttendanceRepository.unitsForCompany(company).forEach { unit ->
            val chip = Chip(requireContext()).apply {
                text = unit
                isCheckable = true
                isChecked = currentUnitFilter == unit
                setOnCheckedChangeListener { _, checked ->
                    if (checked) viewModel.selectUnit(unit)
                }
            }
            chipsContainer.addView(chip)
        }

        attendanceListener = AttendanceRepository.listenAttendance(
            AttendanceRepository.todayDate(),
            company
        ) { records ->
            allRecords = records
            applyFilter()
        }
    }

    private fun updateChipStates() {
        for (i in 0 until chipsContainer.childCount) {
            val chip = chipsContainer.getChildAt(i) as? Chip ?: continue
            val isChecked = if (i == 0) currentUnitFilter == null else currentUnitFilter == chip.text.toString()
            if (chip.isChecked != isChecked) chip.isChecked = isChecked
        }
    }

    private fun applyFilter() {
        val unit = currentUnitFilter
        val filtered = if (unit == null) allRecords else allRecords.filter { it.unit == unit }
        adapter.submitList(filtered)
        emptyText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        attendanceListener?.remove()
    }
}
