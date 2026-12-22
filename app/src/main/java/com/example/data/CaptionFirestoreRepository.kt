package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.ui.theme.AppThemeId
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

class CaptionFirestoreRepository(
    context: Context,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )
) {
    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to sync captions.")

    private fun userDoc(uid: String) = firestore.collection("users").document(uid)

    private fun generationsCol(uid: String) = userDoc(uid).collection("generations")
    private fun favoritesCol(uid: String) = userDoc(uid).collection("favorites")
    private fun presetsCol(uid: String) = userDoc(uid).collection("presets")
    private fun settingsDoc(uid: String) = userDoc(uid).collection("settings").document("main")

    fun observeSettings(uid: String): Flow<UserSettings?> {
        val path = "users/$uid/settings/main"
        return settingsDoc(uid)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null else snapshot.toSettingsSafe()
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) throw error
                handleFirestoreError(firestoreError ?: error, OperationType.GET, path)
                throw firestoreError ?: error
            }
    }

    suspend fun saveSettings(settings: UserSettings): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/settings/main"
        return try {
            val payload = hashMapOf<String, Any>(
                "themeId" to settings.themeEnum.name,
                "defaultTone" to settings.defaultTone.trim().take(60).ifBlank { "Playful" },
                "defaultEmojiLevel" to settings.emojiLevelEnum.name,
                "defaultLength" to settings.lengthEnum.name,
                "defaultAudience" to settings.defaultAudience.trim().take(200),
                "defaultHashtagCount" to settings.defaultHashtagCount.coerceIn(0, 12),
                "defaultBibleTranslation" to settings.defaultBibleTranslation.trim().take(20).ifBlank { "NIV" },
                "fastModeEnabled" to settings.fastModeEnabled,
                "autoDetectContext" to settings.autoDetectContext,
                "autoSuggestScripture" to settings.autoSuggestScripture,
                "eveningPromptEnabled" to settings.eveningPromptEnabled,
                "eveningPromptMinutes" to settings.eveningPromptMinutes.coerceIn(0, 1439),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            settingsDoc(uid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeGenerations(uid: String): Flow<List<CaptionGeneration>> {
        val path = "users/$uid/generations"
        return generationsCol(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toGenerationSafe() } }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) throw error
                handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                throw firestoreError ?: error
            }
    }

    fun observeFavorites(uid: String): Flow<List<FavoriteCaption>> {
        val path = "users/$uid/favorites"
        return favoritesCol(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(150)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toFavoriteSafe() } }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) throw error
                handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                throw firestoreError ?: error
            }
    }

    fun observePresets(uid: String): Flow<List<BriefPreset>> {
        val path = "users/$uid/presets"
        return presetsCol(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toPresetSafe() } }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) throw error
                handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                throw firestoreError ?: error
            }
    }

    suspend fun saveGeneration(
        sourceType: SourceType,
        sourceLabel: String,
        brief: CreativeBrief,
        result: GenerationDraftResult
    ): Result<CaptionGeneration> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docId = safeDocId("gen")
        val path = "users/$uid/generations/$docId"
        return try {
            val cleanCaptions = result.captions.take(12).mapIndexed { index, item ->
                item.copy(
                    id = item.id.takeIf { it.isNotBlank() } ?: "cap_${index + 1}",
                    angle = item.angle.trim().take(80).ifBlank { "Option ${index + 1}" },
                    text = item.text.trim().take(3000),
                    hashtags = item.hashtags.map { it.trim() }.filter { it.isNotBlank() }.take(20),
                    favorited = false,
                    scriptureRef = item.scriptureRef.trim().take(120),
                    scriptureText = item.scriptureText.trim().take(1000)
                )
            }.filter { it.text.isNotBlank() }

            require(cleanCaptions.isNotEmpty()) { "No captions to save." }

            val translation = if (brief.scripture.enabled) brief.scripture.translation.trim().take(24) else ""
            val detectedCat = result.detectedCategory.trim().take(120)

            val payload = hashMapOf<String, Any>(
                "sourceType" to sourceType.name,
                "sourceLabel" to sourceLabel.trim().take(160).ifBlank { sourceType.label },
                "userContext" to brief.userContext.trim().take(5000),
                "audience" to brief.audience.trim().take(200),
                "occasion" to brief.occasion.trim().take(200),
                "goal" to brief.goal.trim().take(200),
                "tone" to brief.tone.trim().take(60).ifBlank { "Playful" },
                "emojiLevel" to brief.emojiLevel.name,
                "length" to brief.length.name,
                "visualInsight" to result.visualInsight.trim().take(1200),
                "captions" to cleanCaptions.map { it.toMap() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (detectedCat.isNotBlank()) payload["detectedCategory"] = detectedCat
            if (translation.isNotBlank()) payload["bibleTranslation"] = translation

            generationsCol(uid).document(docId).set(payload).await()

            Result.success(
                CaptionGeneration(
                    id = docId,
                    sourceType = sourceType.name,
                    sourceLabel = payload["sourceLabel"] as String,
                    userContext = payload["userContext"] as String,
                    audience = payload["audience"] as String,
                    occasion = payload["occasion"] as String,
                    goal = payload["goal"] as String,
                    tone = payload["tone"] as String,
                    emojiLevel = brief.emojiLevel.name,
                    length = brief.length.name,
                    visualInsight = payload["visualInsight"] as String,
                    detectedCategory = detectedCat,
                    bibleTranslation = translation,
                    captions = cleanCaptions
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(
        generation: CaptionGeneration,
        captionItem: CaptionItem
    ): Result<Boolean> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val newFav = !captionItem.favorited
        val favDocId = favoriteIdFor(generation.id, captionItem.id)
        val genPath = "users/$uid/generations/${generation.id}"
        return try {
            val updatedCaptions = generation.captions.map { item ->
                if (item.id == captionItem.id) item.copy(favorited = newFav) else item
            }
            val batch = firestore.batch()
            batch.update(
                generationsCol(uid).document(generation.id),
                mapOf(
                    "captions" to updatedCaptions.map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (newFav) {
                val favPayload = hashMapOf<String, Any>(
                    "angle" to captionItem.angle.trim().take(80).ifBlank { "Creative" },
                    "text" to captionItem.text.trim().take(3000),
                    "hashtags" to captionItem.hashtags.take(20).map { it.trim() }.filter { it.isNotBlank() },
                    "tone" to generation.tone.trim().take(60).ifBlank { "Playful" },
                    "audience" to generation.audience.trim().take(200),
                    "occasion" to generation.occasion.trim().take(200),
                    "sourceType" to generation.sourceTypeEnum.name,
                    "generationId" to generation.id.take(128),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (captionItem.scriptureRef.isNotBlank()) {
                    favPayload["scriptureRef"] = captionItem.scriptureRef.trim().take(120)
                }
                if (captionItem.scriptureText.isNotBlank()) {
                    favPayload["scriptureText"] = captionItem.scriptureText.trim().take(1000)
                }
                batch.set(favoritesCol(uid).document(favDocId), favPayload)
            } else {
                batch.delete(favoritesCol(uid).document(favDocId))
            }
            batch.commit().await()
            Result.success(newFav)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, genPath)
            Result.failure(e)
        }
    }

    suspend fun removeFavorite(favorite: FavoriteCaption): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/favorites/${favorite.id}"
        return try {
            favoritesCol(uid).document(favorite.id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGeneration(generationId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/generations/$generationId"
        return try {
            generationsCol(uid).document(generationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun savePreset(preset: BriefPreset): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val isNew = preset.id.isBlank() || preset.builtIn
        val docId = if (isNew) safeDocId("pre") else preset.id
        val path = "users/$uid/presets/$docId"
        return try {
            val cleanName = preset.name.trim().take(80)
            require(cleanName.isNotBlank()) { "Preset name cannot be empty." }
            if (isNew) {
                val payload = hashMapOf<String, Any>(
                    "name" to cleanName,
                    "description" to preset.description.trim().take(240),
                    "tone" to preset.tone.trim().take(60).ifBlank { "Playful" },
                    "emojiLevel" to preset.emojiLevelEnum.name,
                    "length" to preset.lengthEnum.name,
                    "audience" to preset.audience.trim().take(200),
                    "occasion" to preset.occasion.trim().take(200),
                    "goal" to preset.goal.trim().take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                presetsCol(uid).document(docId).set(payload).await()
            } else {
                val payload = hashMapOf<String, Any>(
                    "name" to cleanName,
                    "description" to preset.description.trim().take(240),
                    "tone" to preset.tone.trim().take(60).ifBlank { "Playful" },
                    "emojiLevel" to preset.emojiLevelEnum.name,
                    "length" to preset.lengthEnum.name,
                    "audience" to preset.audience.trim().take(200),
                    "occasion" to preset.occasion.trim().take(200),
                    "goal" to preset.goal.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                presetsCol(uid).document(docId).update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isNew) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePreset(presetId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/presets/$presetId"
        return try {
            presetsCol(uid).document(presetId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toSettingsSafe(): UserSettings? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            UserSettings(
                themeId = data["themeId"] as? String ?: AppThemeId.EDITORIAL_LIGHT.name,
                defaultTone = data["defaultTone"] as? String ?: "Playful",
                defaultEmojiLevel = data["defaultEmojiLevel"] as? String ?: EmojiLevel.BALANCED.name,
                defaultLength = data["defaultLength"] as? String ?: CaptionLength.AUTO.name,
                defaultAudience = data["defaultAudience"] as? String ?: "",
                defaultHashtagCount = ((data["defaultHashtagCount"] as? Number)?.toInt() ?: 6).coerceIn(0, 12),
                defaultBibleTranslation = data["defaultBibleTranslation"] as? String ?: "NIV",
                fastModeEnabled = data["fastModeEnabled"] as? Boolean ?: true,
                autoDetectContext = data["autoDetectContext"] as? Boolean ?: true,
                autoSuggestScripture = data["autoSuggestScripture"] as? Boolean ?: true,
                eveningPromptEnabled = data["eveningPromptEnabled"] as? Boolean ?: true,
                eveningPromptMinutes = ((data["eveningPromptMinutes"] as? Number)?.toInt() ?: (20 * 60)).coerceIn(0, 1439),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.toGenerationSafe(): CaptionGeneration? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            val rawCaptions = (data["captions"] as? List<*>)?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val rawTags = (map["hashtags"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                CaptionItem(
                    id = map["id"] as? String ?: "",
                    angle = map["angle"] as? String ?: "Creative",
                    text = map["text"] as? String ?: "",
                    hashtags = rawTags,
                    favorited = map["favorited"] as? Boolean ?: false,
                    scriptureRef = map["scriptureRef"] as? String ?: "",
                    scriptureText = map["scriptureText"] as? String ?: ""
                )
            } ?: emptyList()
            CaptionGeneration(
                id = id,
                sourceType = data["sourceType"] as? String ?: SourceType.TEXT.name,
                sourceLabel = data["sourceLabel"] as? String ?: "",
                userContext = data["userContext"] as? String ?: "",
                audience = data["audience"] as? String ?: "",
                occasion = data["occasion"] as? String ?: "",
                goal = data["goal"] as? String ?: "",
                tone = data["tone"] as? String ?: "Playful",
                emojiLevel = data["emojiLevel"] as? String ?: EmojiLevel.BALANCED.name,
                length = data["length"] as? String ?: CaptionLength.AUTO.name,
                visualInsight = data["visualInsight"] as? String ?: "",
                detectedCategory = data["detectedCategory"] as? String ?: "",
                bibleTranslation = data["bibleTranslation"] as? String ?: "",
                captions = rawCaptions,
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.toFavoriteSafe(): FavoriteCaption? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            val rawTags = (data["hashtags"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            FavoriteCaption(
                id = id,
                angle = data["angle"] as? String ?: "Creative",
                text = data["text"] as? String ?: "",
                hashtags = rawTags,
                tone = data["tone"] as? String ?: "Playful",
                audience = data["audience"] as? String ?: "",
                occasion = data["occasion"] as? String ?: "",
                sourceType = data["sourceType"] as? String ?: SourceType.TEXT.name,
                generationId = data["generationId"] as? String ?: "",
                scriptureRef = data["scriptureRef"] as? String ?: "",
                scriptureText = data["scriptureText"] as? String ?: "",
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentSnapshot.toPresetSafe(): BriefPreset? {
        return try {
            val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            BriefPreset(
                id = id,
                name = data["name"] as? String ?: "",
                description = data["description"] as? String ?: "",
                tone = data["tone"] as? String ?: "Playful",
                emojiLevel = data["emojiLevel"] as? String ?: EmojiLevel.BALANCED.name,
                length = data["length"] as? String ?: CaptionLength.AUTO.name,
                audience = data["audience"] as? String ?: "",
                occasion = data["occasion"] as? String ?: "",
                goal = data["goal"] as? String ?: "",
                createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                builtIn = false
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun safeDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun favoriteIdFor(genId: String, capId: String): String {
        val raw = "${genId}_${capId}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return raw.take(120)
    }
}
