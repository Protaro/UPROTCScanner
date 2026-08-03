package com.uprotcscanner.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Member(
    val id: String,
    val name: String,
    val unit: String,
    val company: String
)

data class AttendanceRecord(
    val memberId: String,
    val name: String,
    val unit: String,
    val company: String,
    val time: String
)

sealed class AttendanceResult {
    data class Success(val name: String, val unit: String, val company: String) : AttendanceResult()
    data class AlreadyPresent(val name: String, val company: String) : AttendanceResult()
    object InvalidUnit : AttendanceResult()
    data class Error(val message: String) : AttendanceResult()
}

object AttendanceRepository {

    const val COLLECTION_MEMBERS = "members"
    const val COLLECTION_ATTENDANCE = "attendance"

    val companies = listOf("Alpha", "Bravo", "Honor")

    val companyUnits: Map<String, List<String>> = mapOf(
        "Honor" to listOf("Raya", "Band"),
        "Alpha" to listOf("Infantry", "Field Artillery"),
        "Bravo" to listOf("Rescue", "Manila")
    )

    private val unitToCompany: Map<String, String> =
        companyUnits.entries.flatMap { (company, units) -> units.map { it to company } }.toMap()

    private val db = FirebaseFirestore.getInstance()

    fun companyForUnit(unit: String): String? = unitToCompany[unit]

    fun unitsForCompany(company: String): List<String> = companyUnits[company] ?: emptyList()

    fun todayDate(): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun currentTime(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    private fun attendanceDocId(date: String, memberId: String): String = "${date}_$memberId"

    fun listenMembers(company: String, onResult: (List<Member>) -> Unit): ListenerRegistration {
        return db.collection(COLLECTION_MEMBERS)
            .whereEqualTo("company", company)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) return@addSnapshotListener
                val members = snapshot.documents.mapNotNull { doc ->
                    val name = doc.getString("name") ?: return@mapNotNull null
                    val unit = doc.getString("unit") ?: ""
                    val companyValue = doc.getString("company") ?: company
                    Member(doc.id, name, unit, companyValue)
                }
                onResult(members)
            }
    }

    fun listenAttendance(
        date: String,
        company: String,
        onResult: (List<AttendanceRecord>) -> Unit
    ): ListenerRegistration {
        return db.collection(COLLECTION_ATTENDANCE)
            .whereEqualTo("date", date)
            .whereEqualTo("company", company)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) return@addSnapshotListener
                val records = snapshot.documents.mapNotNull { doc ->
                    val memberId = doc.getString("memberId") ?: return@mapNotNull null
                    val name = doc.getString("name") ?: ""
                    val unit = doc.getString("unit") ?: ""
                    val companyValue = doc.getString("company") ?: company
                    val time = doc.getString("time") ?: ""
                    AttendanceRecord(memberId, name, unit, companyValue, time)
                }.sortedBy { it.time }
                onResult(records)
            }
    }

    fun fetchMemberNames(onResult: (List<String>) -> Unit) {
        db.collection(COLLECTION_MEMBERS).get()
            .addOnSuccessListener { snapshot ->
                onResult(snapshot.documents.mapNotNull { it.getString("name") }.distinct().sorted())
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    fun findMemberByName(name: String, onResult: (Member?) -> Unit) {
        db.collection(COLLECTION_MEMBERS)
            .whereEqualTo("name", name)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val member = snapshot.documents.firstOrNull()?.let { doc ->
                    Member(
                        doc.id,
                        doc.getString("name") ?: "",
                        doc.getString("unit") ?: "",
                        doc.getString("company") ?: ""
                    )
                }
                onResult(member)
            }
            .addOnFailureListener { onResult(null) }
    }

    fun logAttendance(
        memberId: String,
        name: String,
        unit: String,
        onResult: (AttendanceResult) -> Unit
    ) {
        val company = companyForUnit(unit)
        if (company == null) {
            onResult(AttendanceResult.InvalidUnit)
            return
        }

        val date = todayDate()
        val time = currentTime()

        db.collection(COLLECTION_MEMBERS).document(memberId)
            .set(
                mapOf("name" to name, "unit" to unit, "company" to company),
                SetOptions.merge()
            )
            .addOnFailureListener { e ->
                onResult(AttendanceResult.Error(e.message ?: "Failed to save member"))
            }

        val attendanceDoc = db.collection(COLLECTION_ATTENDANCE).document(attendanceDocId(date, memberId))
        attendanceDoc.get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    onResult(AttendanceResult.AlreadyPresent(name, company))
                } else {
                    attendanceDoc.set(
                        mapOf(
                            "date" to date,
                            "time" to time,
                            "memberId" to memberId,
                            "name" to name,
                            "unit" to unit,
                            "company" to company
                        )
                    )
                        .addOnSuccessListener { onResult(AttendanceResult.Success(name, unit, company)) }
                        .addOnFailureListener { e ->
                            onResult(AttendanceResult.Error(e.message ?: "Failed to save attendance"))
                        }
                }
            }
            .addOnFailureListener { e ->
                onResult(AttendanceResult.Error(e.message ?: "Failed to check attendance"))
            }
    }
}
