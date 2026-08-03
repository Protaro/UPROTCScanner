package com.uprotcscanner

import androidx.lifecycle.ViewModel
import com.uprotcscanner.data.AttendanceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AttendanceViewModel : ViewModel() {

    private val _selectedCompany = MutableStateFlow(AttendanceRepository.companies.first())
    val selectedCompany: StateFlow<String> = _selectedCompany

    private val _selectedUnit = MutableStateFlow<String?>(null)
    val selectedUnit: StateFlow<String?> = _selectedUnit

    fun selectCompany(company: String) {
        _selectedCompany.value = company
        _selectedUnit.value = null
    }

    fun selectUnit(unit: String?) {
        _selectedUnit.value = unit
    }
}
