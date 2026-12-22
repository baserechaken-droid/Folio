package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class PlannerFirestoreRepository(
    context: Context,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )
) {
    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to sync your timetable and daily plans.")

    private fun userDoc(uid: String) = firestore.collection("users").document(uid)
    private fun timetableCol(uid: String) = userDoc(uid).collection("timetable")
    private fun dailyPlanDoc(uid: String, dateKey: String) = userDoc(uid).collection("dailyPlans").document(dateKey)

    fun observeTimetable(uid: String): Flow<List<TimetableEntry>> {
        val path = "users/$uid/timetable"
        return timetableCol(uid)
            .orderBy("startMinutes", Query.Direction.ASCENDING)
            .limit(120)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toTimetableSafe() } }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                throw fsError ?: error
            }
    }

    fun observeDailyPlan(uid: String, dateKey: String): Flow<DailyPlan?> {
        val path = "users/$uid/dailyPlans/$dateKey"
        return dailyPlanDoc(uid, dateKey)
            .snapshots()
            .map { snapshot -> if (!snapshot.exists()) null else snapshot.toDailyPlanSafe() }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                handleFirestoreError(fsError ?: error, OperationType.GET, path)
                throw fsError ?: error
            }
    }

    suspend fun saveTimetableEntry(entry: TimetableEntry): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = entry.title.trim().take(100)
        if (cleanTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("Session title cannot be empty."))
        }
        val cleanStart = entry.startMinutes.coerceIn(0, 1435)
        val cleanEnd = entry.endMinutes.coerceIn(cleanStart + 5, 1440)
        val isNew = entry.id.isBlank()
        val docId = if (isNew) safeDocId("tt") else entry.id
        val path = "users/$uid/timetable/$docId"

        return try {
            if (isNew) {
                val payload = hashMapOf<String, Any>(
                    "title" to cleanTitle,
                    "dayOfWeek" to entry.dayOfWeek.coerceIn(1, 7),
                    "startMinutes" to cleanStart,
                    "endMinutes" to cleanEnd,
                    "location" to entry.location.trim().take(100),
                    "category" to entry.categoryEnum.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                timetableCol(uid).document(docId).set(payload).await()
            } else {
                val payload = hashMapOf<String, Any>(
                    "title" to cleanTitle,
                    "dayOfWeek" to entry.dayOfWeek.coerceIn(1, 7),
                    "startMinutes" to cleanStart,
                    "endMinutes" to cleanEnd,
                    "location" to entry.location.trim().take(100),
                    "category" to entry.categoryEnum.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                timetableCol(uid).document(docId).update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isNew) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveTimetableBatch(entries: List<TimetableEntry>): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val valid = entries.mapNotNull { entry ->
            val title = entry.title.trim().take(100)
            if (title.isBlank()) return@mapNotNull null
            val start = entry.startMinutes.coerceIn(0, 1435)
            val end = entry.endMinutes.coerceIn(start + 5, 1440)
            entry.copy(
                title = title,
                dayOfWeek = entry.dayOfWeek.coerceIn(1, 7),
                startMinutes = start,
                endMinutes = end,
                location = entry.location.trim().take(100)
            )
        }.take(60)

        if (valid.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid timetable sessions to save."))
        }

        val path = "users/$uid/timetable"
        return try {
            val batch = firestore.batch()
            valid.forEach { entry ->
                val docId = safeDocId("tt")
                val payload = hashMapOf<String, Any>(
                    "title" to entry.title,
                    "dayOfWeek" to entry.dayOfWeek,
                    "startMinutes" to entry.startMinutes,
                    "endMinutes" to entry.endMinutes,
                    "location" to entry.location,
                    "category" to entry.categoryEnum.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(timetableCol(uid).document(docId), payload)
            }
            batch.commit().await()
            Result.success(valid.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTimetableEntry(entryId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/timetable/$entryId"
        return try {
            timetableCol(uid).document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveDailyPlan(
        dateKey: String,
        confirmed: Boolean,
        focusNote: String,
        aiSummary: String,
        items: List<DailyPlanItem>,
        existsAlready: Boolean
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanKey = dateKey.trim().take(32)
        if (!cleanKey.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
            return Result.failure(IllegalArgumentException("Invalid plan date key."))
        }

        val cleanItems = items
            .sortedBy { it.startMinutes }
            .take(24)
            .mapIndexed { idx, item ->
                val start = item.startMinutes.coerceIn(0, 1435)
                val end = item.endMinutes.coerceIn(start + 5, 1440)
                item.copy(
                    id = item.id.trim().take(64).ifBlank { "item_${idx + 1}" },
                    title = item.title.trim().take(120).ifBlank { "Planned block" },
                    startMinutes = start,
                    endMinutes = end,
                    notes = item.notes.trim().take(300)
                )
            }

        val path = "users/$uid/dailyPlans/$cleanKey"
        return try {
            val docRef = dailyPlanDoc(uid, cleanKey)
            val actuallyExists = if (existsAlready) true else docRef.get().await().exists()
            if (actuallyExists) {
                val payload = hashMapOf<String, Any>(
                    "confirmed" to confirmed,
                    "focusNote" to focusNote.trim().take(240),
                    "aiSummary" to aiSummary.trim().take(600),
                    "items" to cleanItems.map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            } else {
                val payload = hashMapOf<String, Any>(
                    "confirmed" to confirmed,
                    "focusNote" to focusNote.trim().take(240),
                    "aiSummary" to aiSummary.trim().take(600),
                    "items" to cleanItems.map { it.toMap() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toTimetableSafe(): TimetableEntry? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            TimetableEntry(
                id = id,
                title = data["title"] as? String ?: "",
                dayOfWeek = ((data["dayOfWeek"] as? Number)?.toInt() ?: 1).coerceIn(1, 7),
                startMinutes = ((data["startMinutes"] as? Number)?.toInt() ?: 540).coerceIn(0, 1435),
                endMinutes = ((data["endMinutes"] as? Number)?.toInt() ?: 600).coerceIn(5, 1440),
                location = data["location"] as? String ?: "",
                category = data["category"] as? String ?: PlanBlockCategory.TIMETABLE.name,
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.toDailyPlanSafe(): DailyPlan? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            val rawItems = (data["items"] as? List<*>)?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val start = ((map["startMinutes"] as? Number)?.toInt() ?: 540).coerceIn(0, 1435)
                val end = ((map["endMinutes"] as? Number)?.toInt() ?: (start + 60)).coerceIn(start + 5, 1440)
                DailyPlanItem(
                    id = map["id"] as? String ?: "",
                    title = map["title"] as? String ?: "",
                    startMinutes = start,
                    endMinutes = end,
                    category = map["category"] as? String ?: PlanBlockCategory.FOCUS.name,
                    priority = map["priority"] as? String ?: PlanPriority.NORMAL.name,
                    completed = map["completed"] as? Boolean ?: false,
                    notes = map["notes"] as? String ?: ""
                )
            } ?: emptyList()

            DailyPlan(
                dateKey = id,
                confirmed = data["confirmed"] as? Boolean ?: false,
                focusNote = data["focusNote"] as? String ?: "",
                aiSummary = data["aiSummary"] as? String ?: "",
                items = rawItems,
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun safeDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
}
