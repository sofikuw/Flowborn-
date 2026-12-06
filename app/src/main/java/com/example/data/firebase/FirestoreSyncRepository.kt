package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryEntity
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.MangaMedia
import com.example.domain.model.ReaderMode
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString

data class CloudProviderSettings(
    val preferredProvider: ApiProvider = ApiProvider.ANILIST,
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val autoFallbackEnabled: Boolean = true,
    val preferredLanguage: String = "en",
    val readerMode: ReaderMode = ReaderMode.WEBTOON,
    val dataSaver: Boolean = true,
    val malUseOfficialAuth: Boolean = false,
    val kitsuUsername: String = "",
    val updatedAtMillis: Long = 0L,
)

class FirestoreSyncRepository(context: Context) {

    // Always bind to the provisioned named Firestore database — NEVER the (default) instance.
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )
    private val json = NetworkClient.json

    fun observeProviderSettings(uid: String): Flow<CloudProviderSettings?> = callbackFlow {
        val ref = firestore.collection("users").document(uid)
            .collection("provider_settings").document("config")
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "observeProviderSettings error: ${err.code}", err)
                return@addSnapshotListener
            }
            if (snap != null && snap.exists()) {
                val ts = snap.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                trySend(
                    CloudProviderSettings(
                        preferredProvider = ApiProvider.fromId(snap.getString("preferredProvider")),
                        activeProvider = ApiProvider.fromId(snap.getString("activeProvider")),
                        autoFallbackEnabled = snap.getBoolean("autoFallbackEnabled") ?: true,
                        preferredLanguage = snap.getString("preferredLanguage") ?: "en",
                        readerMode = ReaderMode.fromKey(snap.getString("readerMode")),
                        dataSaver = snap.getBoolean("dataSaver") ?: true,
                        malUseOfficialAuth = snap.getBoolean("malUseOfficialAuth") ?: false,
                        kitsuUsername = snap.getString("kitsuUsername").orEmpty(),
                        updatedAtMillis = ts?.toDate()?.time ?: 0L,
                    )
                )
            } else {
                trySend(null)
            }
        }
        awaitClose { reg.remove() }
    }

    fun observeRemoteLibrary(uid: String): Flow<List<LibraryEntity>> = callbackFlow {
        val ref = firestore.collection("users").document(uid).collection("library")
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "observeRemoteLibrary error: ${err.code}", err)
                return@addSnapshotListener
            }
            val items = snap?.documents.orEmpty().mapNotNull { doc ->
                val canonicalKey = doc.getString("canonicalKey") ?: return@mapNotNull null
                val title = doc.getString("title") ?: return@mapNotNull null
                val aniId = doc.getLong("aniListId")?.toInt()
                val malId = doc.getLong("malId")?.toInt()
                val kitsuId = doc.getString("kitsuId")
                val stableId = aniId
                    ?: malId?.let { 1_000_000_000 + it }
                    ?: kitsuId?.toIntOrNull()?.let { 1_500_000_000 + it }
                    ?: kotlin.math.abs(canonicalKey.hashCode()).coerceAtLeast(1)

                LibraryEntity(
                    mediaId = stableId,
                    title = title,
                    cover = doc.getString("cover").orEmpty(),
                    banner = doc.getString("banner").orEmpty(),
                    kind = doc.getString("kind") ?: "MANGA",
                    format = doc.getString("format") ?: "MANGA",
                    status = doc.getString("status") ?: "Unknown",
                    readingStatus = doc.getString("readingStatus") ?: "plan_to_read",
                    chaptersTotal = doc.getLong("chaptersTotal")?.toInt(),
                    averageScore = doc.getLong("averageScore")?.toInt(),
                    savedAt = doc.getLong("savedAt") ?: System.currentTimeMillis(),
                    canonicalKey = canonicalKey,
                    aniListId = aniId,
                    malId = malId,
                    kitsuId = kitsuId,
                )
            }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    fun observeRemoteHistory(uid: String): Flow<List<HistoryEntity>> = callbackFlow {
        val ref = firestore.collection("users").document(uid).collection("history")
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "observeRemoteHistory error: ${err.code}", err)
                return@addSnapshotListener
            }
            val items = snap?.documents.orEmpty().mapNotNull { doc ->
                val canonicalKey = doc.getString("canonicalKey") ?: return@mapNotNull null
                val title = doc.getString("title") ?: return@mapNotNull null
                val aniId = doc.getLong("aniListId")?.toInt()
                val malId = doc.getLong("malId")?.toInt()
                val kitsuId = doc.getString("kitsuId")
                val stableId = aniId
                    ?: malId?.let { 1_000_000_000 + it }
                    ?: kitsuId?.toIntOrNull()?.let { 1_500_000_000 + it }
                    ?: kotlin.math.abs(canonicalKey.hashCode()).coerceAtLeast(1)

                HistoryEntity(
                    mediaId = stableId,
                    title = title,
                    cover = doc.getString("cover").orEmpty(),
                    itemId = doc.getString("chapterId").orEmpty(),
                    chapterLabel = doc.getString("chapterLabel").orEmpty(),
                    sourceId = doc.getString("sourceId") ?: "mangadex",
                    pageIndex = (doc.getLong("pageIndex") ?: 0L).toInt(),
                    totalPages = (doc.getLong("totalPages") ?: 0L).toInt(),
                    updatedAt = doc.getLong("updatedAtMs") ?: System.currentTimeMillis(),
                    canonicalKey = canonicalKey,
                    chapterNumber = doc.getString("chapterNumber").orEmpty(),
                    aniListId = aniId,
                    malId = malId,
                    kitsuId = kitsuId,
                )
            }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    suspend fun saveUserProfile(uid: String, displayName: String?, email: String?): Result<Unit> {
        return try {
            val data = hashMapOf<String, Any>(
                "displayName" to displayName.orEmpty().take(120),
                "email" to email.orEmpty().take(160),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            firestore.collection("users").document(uid).set(data, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    suspend fun saveProviderSettings(uid: String, settings: CloudProviderSettings): Result<Unit> {
        return try {
            val docRef = firestore.collection("users").document(uid)
                .collection("provider_settings").document("config")
            val existing = docRef.get().await()
            val payload = hashMapOf<String, Any>(
                "preferredProvider" to settings.preferredProvider.id,
                "activeProvider" to settings.activeProvider.id,
                "autoFallbackEnabled" to settings.autoFallbackEnabled,
                "preferredLanguage" to settings.preferredLanguage,
                "readerMode" to settings.readerMode.key,
                "dataSaver" to settings.dataSaver,
                "malUseOfficialAuth" to settings.malUseOfficialAuth,
                "kitsuUsername" to settings.kitsuUsername.take(80),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!existing.exists() || existing.getTimestamp("createdAt") == null) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            } else {
                payload["createdAt"] = existing.getTimestamp("createdAt")!!
            }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    suspend fun upsertBookmark(uid: String, entity: LibraryEntity): Result<Unit> {
        return try {
            val key = sanitizeDocId(entity.canonicalKey.ifBlank { "media_${entity.mediaId}" })
            val docRef = firestore.collection("users").document(uid).collection("library").document(key)
            val existing = docRef.get().await()
            val payload = hashMapOf<String, Any?>(
                "canonicalKey" to key,
                "title" to entity.title.take(300).ifBlank { "Untitled" },
                "cover" to entity.cover.take(1000),
                "banner" to entity.banner.take(1000),
                "kind" to entity.kind,
                "format" to entity.format.take(40).ifBlank { "MANGA" },
                "status" to entity.status.take(40).ifBlank { "Unknown" },
                "readingStatus" to entity.readingStatus,
                "chaptersTotal" to entity.chaptersTotal,
                "averageScore" to entity.averageScore,
                "aniListId" to entity.aniListId,
                "malId" to entity.malId,
                "kitsuId" to entity.kitsuId,
                "savedAt" to entity.savedAt.coerceAtLeast(1L),
                "createdAt" to (existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    suspend fun deleteBookmark(uid: String, entity: LibraryEntity): Result<Unit> {
        return try {
            val key = sanitizeDocId(entity.canonicalKey.ifBlank { "media_${entity.mediaId}" })
            firestore.collection("users").document(uid).collection("library").document(key).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    suspend fun upsertHistory(uid: String, entity: HistoryEntity): Result<Unit> {
        return try {
            val key = sanitizeDocId(entity.canonicalKey.ifBlank { "media_${entity.mediaId}" })
            val docRef = firestore.collection("users").document(uid).collection("history").document(key)
            val existing = docRef.get().await()
            val payload = hashMapOf<String, Any?>(
                "canonicalKey" to key,
                "title" to entity.title.take(300).ifBlank { "Untitled" },
                "cover" to entity.cover.take(1000),
                "chapterId" to entity.itemId.take(500).ifBlank { "ch_0" },
                "chapterNumber" to entity.chapterNumber.take(32),
                "chapterLabel" to entity.chapterLabel.take(200).ifBlank { "Chapter" },
                "sourceId" to entity.sourceId.take(64).ifBlank { "mangadex" },
                "pageIndex" to entity.pageIndex.coerceIn(0, 10000),
                "totalPages" to entity.totalPages.coerceIn(0, 10000),
                "aniListId" to entity.aniListId,
                "malId" to entity.malId,
                "kitsuId" to entity.kitsuId,
                "updatedAtMs" to entity.updatedAt.coerceAtLeast(1L),
                "createdAt" to (existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    suspend fun cacheMetadata(uid: String, media: MangaMedia): Result<Unit> {
        return try {
            val docId = sanitizeDocId("${media.provider.id}_${media.originalId}")
            val docRef = firestore.collection("users").document(uid).collection("metadata_cache").document(docId)
            val payloadStr = json.encodeToString(media.copy(recommendations = emptyList(), relations = emptyList()))
                .take(48000)
            val existing = docRef.get().await()
            val payload = hashMapOf<String, Any>(
                "provider" to media.provider.id,
                "originalId" to media.originalId.take(64),
                "canonicalKey" to media.resolvedCanonicalKey.take(128),
                "payloadJson" to payloadStr,
                "cachedAtMs" to System.currentTimeMillis(),
                "createdAt" to (existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e)
            Result.failure(e)
        }
    }

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120).ifBlank { "item" }

    private fun handleFirestoreError(e: Exception) {
        if (e is FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    Log.e(TAG, "Permission denied in Firestore", e)
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    Log.w(TAG, "Firestore network unavailable", e)
                else ->
                    Log.e(TAG, "Firestore error: ${e.code}", e)
            }
        } else {
            Log.e(TAG, "Firestore operation failed", e)
        }
    }

    companion object {
        private const val TAG = "FirestoreSyncRepo"
    }
}
