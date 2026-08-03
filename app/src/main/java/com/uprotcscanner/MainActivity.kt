package com.uprotcscanner

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.uprotcscanner.ui.AttendanceFragment
import com.uprotcscanner.ui.DashboardFragment
import com.uprotcscanner.ui.InputBottomSheetFragment

interface AttendanceNavigator {
    fun openAttendanceTab(unit: String?)
}

class MainActivity : AppCompatActivity(), AttendanceNavigator {

    private lateinit var viewPager: ViewPager2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        window.statusBarColor = ContextCompat.getColor(this, R.color.my_primary)

        viewPager = findViewById(R.id.viewPager)
        viewPager.adapter = PagerAdapter(this)

        val tabLayout = findViewById<TabLayout>(R.id.tabLayout)
        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
            tab.text = if (position == 0) "Dashboard" else "Attendance"
        }.attach()

        findViewById<FloatingActionButton>(R.id.fabScan).setOnClickListener {
            InputBottomSheetFragment().show(supportFragmentManager, "input_bottom_sheet")
        }
    }

    override fun openAttendanceTab(unit: String?) {
        viewPager.setCurrentItem(1, true)
    }

    private inner class PagerAdapter(activity: AppCompatActivity) : FragmentStateAdapter(activity) {
        override fun getItemCount(): Int = 2

        override fun createFragment(position: Int): Fragment {
            return if (position == 0) DashboardFragment() else AttendanceFragment()
        }
    }
}
