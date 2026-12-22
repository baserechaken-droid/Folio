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

class FolioFirestoreRepository(
    context: Context,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )
) {
    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to sync your Folio workspace.")

    private fun userDoc(uid: String) = firestore.collection("users").document(uid)
    private fun deadlinesCol(uid: String) = userDoc(uid).collection("deadlines")
    private fun focusSessionsCol(uid: String) = userDoc(uid).collection("focusSessions")

    fun observeDeadlines(uid: String): Flow<List<FolioDeadline>> {
        val path = "users/$uid/deadlines"
        return deadlinesCol(uid)
            .orderBy("dueEpochMillis", Query.Direction.ASCENDING)
            .limit(120)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toDeadlineSafe() } }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                throw fsError ?: error
            }
    }

    fun observeFocusSessions(uid: String): Flow<List<FolioFocusSession>> {
        val path = "users/$uid/focusSessions"
        return focusSessionsCol(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toFocusSessionSafe() } }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                throw fsError ?: error
            }
    }

    suspend fun saveDeadline(deadline: FolioDeadline): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = deadline.title.trim().take(160)
        if (cleanTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter a title."))
        }
        val isNew = deadline.id.isBlank()
        val docId = if (isNew) safeDocId("dl") else deadline.id
        val path = "users/$uid/deadlines/$docId"
        return try {
            val payload = hashMapOf<String, Any>(
                "title" to cleanTitle,
                "courseCode" to deadline.courseCode.trim().take(40),
                "category" to deadline.categoryEnum.name,
                "dueEpochMillis" to deadline.dueEpochMillis.coerceAtLeast(0L),
                "priority" to deadline.priorityEnum.name,
                "completed" to deadline.completed,
                "notes" to deadline.notes.trim().take(1000),
                "reminderEnabled" to deadline.reminderEnabled,
                "userId" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                deadlinesCol(uid).document(docId).set(payload).await()
            } else {
                deadlinesCol(uid).document(docId).update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isNew) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleDeadlineCompleted(deadline: FolioDeadline): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/deadlines/${deadline.id}"
        return try {
            deadlinesCol(uid).document(deadline.id).update(
                mapOf(
                    "completed" to !deadline.completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDeadline(deadlineId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/deadlines/$deadlineId"
        return try {
            deadlinesCol(uid).document(deadlineId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logFocusSession(title: String, courseCode: String, durationMinutes: Int): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docId = safeDocId("fs")
        val path = "users/$uid/focusSessions/$docId"
        return try {
            val payload = hashMapOf<String, Any>(
                "title" to title.trim().take(160).ifBlank { "Focus Sprint" },
                "courseCode" to courseCode.trim().take(40),
                "durationMinutes" to durationMinutes.coerceIn(1, 360),
                "completedAtMillis" to System.currentTimeMillis(),
                "userId" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            focusSessionsCol(uid).document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toDeadlineSafe(): FolioDeadline? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            FolioDeadline(
                id = id,
                title = data["title"] as? String ?: "",
                courseCode = data["courseCode"] as? String ?: "",
                category = data["category"] as? String ?: DeadlineCategory.ASSIGNMENT.name,
                dueEpochMillis = (data["dueEpochMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                priority = data["priority"] as? String ?: DeadlinePriority.MEDIUM.name,
                completed = (data["completed"] as? Boolean) ?: (data["isCompleted"] as? Boolean) ?: false,
                notes = data["notes"] as? String ?: "",
                reminderEnabled = data["reminderEnabled"] as? Boolean ?: true,
                userId = data["userId"] as? String ?: "",
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.toFocusSessionSafe(): FolioFocusSession? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            FolioFocusSession(
                id = id,
                title = data["title"] as? String ?: "Focus Sprint",
                courseCode = data["courseCode"] as? String ?: "",
                durationMinutes = ((data["durationMinutes"] as? Number)?.toInt() ?: 25).coerceIn(1, 360),
                completedAtMillis = (data["completedAtMillis"] as? Number)?.toLong() ?: 0L,
                userId = data["userId"] as? String ?: "",
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun safeDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
}
