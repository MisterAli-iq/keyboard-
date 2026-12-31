package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.data.local.ClipboardEntity
import com.example.data.local.LearnedWordEntity
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore access." }
        }
        return uid
    }

    fun observeCloudSettings(userId: String): Flow<CloudKeyboardSettings?> = flow {
        val uid = requireUserId(userId)
        val docRef = db.collection("users").document(uid)
            .collection("settings").document(SETTINGS_DOC_ID)
        emitAll(
            docRef.snapshots()
                .filter { snapshot -> !snapshot.metadata.hasPendingWrites() }
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(CloudKeyboardSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudClipboard(userId: String): Flow<List<CloudClipboardItem>> = flow {
        val uid = requireUserId(userId)
        val colRef = db.collection("users").document(uid).collection("clipboard")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudClipboardItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<CloudClipboardItem> { it.pinned }.thenByDescending { it.timestampMs })
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudLearnedWords(userId: String): Flow<List<CloudLearnedWord>> = flow {
        val uid = requireUserId(userId)
        val colRef = db.collection("users").document(uid).collection("learned_words")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudLearnedWord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<CloudLearnedWord> { it.frequency }.thenByDescending { it.lastUsedMs })
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchCloudSettings(userId: String): Result<CloudKeyboardSettings?> {
        val path = "users/$userId/settings/$SETTINGS_DOC_ID"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid)
                .collection("settings").document(SETTINGS_DOC_ID)
                .get()
                .await()
            val obj = if (snap.exists()) {
                snap.toObject(CloudKeyboardSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(obj)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudClipboard(userId: String): Result<List<CloudClipboardItem>> {
        val path = "users/$userId/clipboard"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid)
                .collection("clipboard")
                .get()
                .await()
            val items = snap.toObjects(CloudClipboardItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedWith(compareByDescending<CloudClipboardItem> { it.pinned }.thenByDescending { it.timestampMs })
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun saveCloudSettings(userId: String, settings: KeyboardSettings): Result<Unit> {
        val path = "users/$userId/settings/$SETTINGS_DOC_ID"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("settings").document(SETTINGS_DOC_ID)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(CloudKeyboardSettings.buildUpdateFields(settings)).await()
            } else {
                docRef.set(CloudKeyboardSettings.buildCreatePayload(uid, settings)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertClipboardItem(
        userId: String,
        text: String,
        pinned: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || cleanText.length > 4000) {
            return Result.failure(IllegalArgumentException("Clipboard text must be 1..4000 characters"))
        }
        val docId = CloudClipboardItem.stableDocId(cleanText)
        val path = "users/$userId/clipboard/$docId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("clipboard").document(docId)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(CloudClipboardItem.buildUpdatePayload(cleanText, pinned, timestampMs)).await()
            } else {
                docRef.set(CloudClipboardItem.buildCreatePayload(uid, cleanText, pinned, timestampMs)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteClipboardItemByText(userId: String, text: String): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return Result.success(Unit)
        val docId = CloudClipboardItem.stableDocId(cleanText)
        val path = "users/$userId/clipboard/$docId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid)
                .collection("clipboard").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun pushAllClipboardItems(userId: String, items: List<ClipboardEntity>): Result<Int> {
        return try {
            requireUserId(userId)
            var count = 0
            for (item in items.take(80)) {
                val res = upsertClipboardItem(userId, item.text, item.isPinned, item.timestamp)
                if (res.isSuccess) count++
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId/clipboard")
            Result.failure(e)
        }
    }

    suspend fun clearUnpinnedCloudClipboard(userId: String): Result<Unit> {
        val path = "users/$userId/clipboard"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid).collection("clipboard").get().await()
            for (doc in snap.documents) {
                val isPinned = doc.getBoolean("pinned") ?: false
                if (!isPinned) {
                    doc.reference.delete().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllCloudClipboard(userId: String): Result<Unit> {
        val path = "users/$userId/clipboard"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid).collection("clipboard").get().await()
            for (doc in snap.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudLearnedWords(userId: String): Result<List<CloudLearnedWord>> {
        val path = "users/$userId/learned_words"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid)
                .collection("learned_words")
                .get()
                .await()
            val items = snap.toObjects(CloudLearnedWord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedWith(compareByDescending<CloudLearnedWord> { it.frequency }.thenByDescending { it.lastUsedMs })
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun upsertLearnedWord(userId: String, entity: LearnedWordEntity): Result<Unit> {
        val cleanWord = entity.word.trim()
        val cleanNorm = entity.normalizedWord.trim()
        if (cleanWord.isEmpty() || cleanWord.length > 60 || cleanNorm.isEmpty() || cleanNorm.length > 60) {
            return Result.failure(IllegalArgumentException("Learned word must be 1..60 characters"))
        }
        val docId = CloudLearnedWord.stableDocId(cleanNorm, entity.language)
        val path = "users/$userId/learned_words/$docId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("learned_words").document(docId)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val remoteFreq = (existingSnap.get("frequency") as? Number)?.toInt() ?: 1
                val remoteLastUsed = (existingSnap.get("lastUsedMs") as? Number)?.toLong() ?: 1L
                val merged = entity.copy(
                    frequency = maxOf(remoteFreq, entity.frequency).coerceIn(1, 50_000),
                    lastUsed = maxOf(remoteLastUsed, entity.lastUsed).coerceAtLeast(1L)
                )
                docRef.update(CloudLearnedWord.buildUpdatePayload(merged)).await()
            } else {
                docRef.set(CloudLearnedWord.buildCreatePayload(uid, entity)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun pushAllLearnedWords(userId: String, words: List<LearnedWordEntity>): Result<Int> {
        val path = "users/$userId/learned_words"
        return try {
            val uid = requireUserId(userId)
            val validWords = words
                .filter { it.word.trim().length in 1..60 && it.normalizedWord.trim().length in 1..60 }
                .sortedWith(compareByDescending<LearnedWordEntity> { it.frequency }.thenByDescending { it.lastUsed })
                .take(MAX_CLOUD_LEARNED_WORDS)
            if (validWords.isEmpty()) return Result.success(0)

            val colRef = db.collection("users").document(uid).collection("learned_words")
            val existingSnap = colRef.get().await()
            val existingById = existingSnap.documents.associateBy { it.id }

            var syncedCount = 0
            val chunks = validWords.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                var opsInBatch = 0
                for (entity in chunk) {
                    val docId = CloudLearnedWord.stableDocId(entity.normalizedWord, entity.language)
                    val docRef = colRef.document(docId)
                    val remoteDoc = existingById[docId]
                    if (remoteDoc != null && remoteDoc.exists()) {
                        val remoteFreq = (remoteDoc.get("frequency") as? Number)?.toInt() ?: 0
                        val remoteLastUsed = (remoteDoc.get("lastUsedMs") as? Number)?.toLong() ?: 0L
                        val remoteWord = remoteDoc.getString("word") ?: ""
                        if (entity.frequency > remoteFreq || entity.lastUsed > remoteLastUsed || entity.word != remoteWord) {
                            val merged = entity.copy(
                                frequency = maxOf(remoteFreq, entity.frequency).coerceIn(1, 50_000),
                                lastUsed = maxOf(remoteLastUsed, entity.lastUsed).coerceAtLeast(1L)
                            )
                            batch.update(docRef, CloudLearnedWord.buildUpdatePayload(merged))
                            opsInBatch++
                        }
                    } else {
                        batch.set(docRef, CloudLearnedWord.buildCreatePayload(uid, entity))
                        opsInBatch++
                    }
                    syncedCount++
                }
                if (opsInBatch > 0) {
                    batch.commit().await()
                }
            }
            Result.success(syncedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLearnedWordByNormalized(userId: String, normalizedWord: String): Result<Unit> {
        val cleanNorm = normalizedWord.trim()
        if (cleanNorm.isEmpty()) return Result.success(Unit)
        val path = "users/$userId/learned_words"
        return try {
            val uid = requireUserId(userId)
            val colRef = db.collection("users").document(uid).collection("learned_words")
            for (lang in listOf(KeyboardLanguage.ARABIC.code, KeyboardLanguage.ENGLISH.code)) {
                val docId = CloudLearnedWord.stableDocId(cleanNorm, lang)
                colRef.document(docId).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllCloudLearnedWords(userId: String): Result<Unit> {
        val path = "users/$userId/learned_words"
        return try {
            val uid = requireUserId(userId)
            val snap = db.collection("users").document(uid).collection("learned_words").get().await()
            val chunks = snap.documents.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val SETTINGS_DOC_ID = "keyboard"
        const val MAX_CLOUD_LEARNED_WORDS = 500
    }
}
