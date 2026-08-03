package com.uprotcscanner.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.uprotcscanner.R
import com.uprotcscanner.data.AttendanceRecord

class AttendanceAdapter(
    private var items: List<AttendanceRecord> = emptyList()
) : RecyclerView.Adapter<AttendanceAdapter.AttendanceViewHolder>() {

    fun submitList(newItems: List<AttendanceRecord>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AttendanceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_attendance, parent, false)
        return AttendanceViewHolder(view)
    }

    override fun onBindViewHolder(holder: AttendanceViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    class AttendanceViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val nameText: TextView = view.findViewById(R.id.nameText)
        private val unitText: TextView = view.findViewById(R.id.unitText)
        private val timeText: TextView = view.findViewById(R.id.timeText)

        fun bind(record: AttendanceRecord) {
            nameText.text = record.name
            unitText.text = record.unit
            timeText.text = record.time
        }
    }
}
