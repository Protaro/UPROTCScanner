package com.uprotcscanner.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.ListenerRegistration
import com.uprotcscanner.AttendanceNavigator
import com.uprotcscanner.AttendanceViewModel
import com.uprotcscanner.R
import com.uprotcscanner.data.AttendanceRecord
import com.uprotcscanner.data.AttendanceRepository
import com.uprotcscanner.data.Member
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DashboardFragment : Fragment() {

    private val viewModel: AttendanceViewModel by activityViewModels()

    private lateinit var companySpinner: Spinner
    private lateinit var unitsContainer: LinearLayout

    private var membersListener: ListenerRegistration? = null
    private var attendanceListener: ListenerRegistration? = null

    private val statViews = mutableMapOf<String, Triple<TextView, TextView, TextView>>()
    private var totalPresentText: TextView? = null
    private var totalAbsentText: TextView? = null
    private var totalCountText: TextView? = null

    private var lastMembers: List<Member> = emptyList()
    private var lastAttendance: List<AttendanceRecord> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val root = inflater.inflate(R.layout.fragment_dashboard, container, false)
        companySpinner = root.findViewById(R.id.companySpinner)
        unitsContainer = root.findViewById(R.id.unitsContainer)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        companySpinner.adapter = object : ArrayAdapter<String>(
            requireContext(),
            R.layout.spinner_item,
            AttendanceRepository.companies
        ) {
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent)
                view.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.my_primary))
                (view as TextView).setTextColor(android.graphics.Color.WHITE)
                return view
            }
        }

        companySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                viewModel.selectCompany(AttendanceRepository.companies[position])
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        lifecycleScope.launch {
            viewModel.selectedCompany.collectLatest { company ->
                rebuildUnitCards(company)
            }
        }
    }

    private fun rebuildUnitCards(company: String) {
        unitsContainer.removeAllViews()
        statViews.clear()
        totalPresentText = null
        totalAbsentText = null
        totalCountText = null
        lastMembers = emptyList()
        lastAttendance = emptyList()

        val units = AttendanceRepository.unitsForCompany(company)
        units.forEach { unit ->
            val card = layoutInflater.inflate(R.layout.item_unit_stat, unitsContainer, false)
            card.findViewById<TextView>(R.id.unitNameText).text = unit
            val present = card.findViewById<TextView>(R.id.presentText)
            val absent = card.findViewById<TextView>(R.id.absentText)
            val total = card.findViewById<TextView>(R.id.totalText)
            present.text = "0"
            absent.text = "0"
            total.text = "0"
            statViews[unit] = Triple(present, absent, total)
            card.setOnClickListener {
                viewModel.selectUnit(unit)
                (activity as? AttendanceNavigator)?.openAttendanceTab(unit)
            }
            unitsContainer.addView(card)
            unitsContainer.addView(buildDivider())
        }

        val totalCard = layoutInflater.inflate(R.layout.item_unit_stat, unitsContainer, false)
        totalCard.findViewById<TextView>(R.id.unitNameText).text = "TOTAL"
        totalPresentText = totalCard.findViewById(R.id.presentText)
        totalAbsentText = totalCard.findViewById(R.id.absentText)
        totalCountText = totalCard.findViewById(R.id.totalText)
        totalPresentText?.text = "0"
        totalAbsentText?.text = "0"
        totalCountText?.text = "0"
        unitsContainer.addView(totalCard)

        attachListeners(company)
    }

    private fun buildDivider(): View {
        val density = resources.displayMetrics.density
        return View(requireContext()).apply {
            setBackgroundColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (2 * density).toInt()
            ).apply {
                topMargin = (16 * density).toInt()
                bottomMargin = (16 * density).toInt()
            }
        }
    }

    private fun attachListeners(company: String) {
        membersListener?.remove()
        attendanceListener?.remove()

        val date = AttendanceRepository.todayDate()

        membersListener = AttendanceRepository.listenMembers(company) { members ->
            updateCounts(members, lastAttendance)
        }

        attendanceListener = AttendanceRepository.listenAttendance(date, company) { records ->
            updateCounts(lastMembers, records)
        }
    }

    private fun updateCounts(members: List<Member>, records: List<AttendanceRecord>) {
        lastMembers = members
        lastAttendance = records

        val totalByUnit = members.groupingBy { it.unit }.eachCount()
        val presentByUnit = records.groupingBy { it.unit }.eachCount()

        var companyPresent = 0
        var companyTotal = 0

        statViews.forEach { (unit, views) ->
            val total = totalByUnit[unit] ?: 0
            val present = presentByUnit[unit] ?: 0
            val absent = (total - present).coerceAtLeast(0)

            views.first.text = present.toString()
            views.second.text = absent.toString()
            views.third.text = total.toString()

            companyPresent += present
            companyTotal += total
        }

        totalPresentText?.text = companyPresent.toString()
        totalAbsentText?.text = (companyTotal - companyPresent).coerceAtLeast(0).toString()
        totalCountText?.text = companyTotal.toString()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        membersListener?.remove()
        attendanceListener?.remove()
    }
}
