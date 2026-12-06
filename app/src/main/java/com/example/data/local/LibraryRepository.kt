package com.example.data.local

import com.example.domain.model.MangaMedia
import com.example.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow

class LibraryRepository(
    private val libraryDao: LibraryDao,
    private val historyDao: HistoryDao,
    private val onLocalBookmarkChanged: (suspend (LibraryEntity, Boolean) -> Unit)? = null,
    private val onLocalHistoryChanged: (suspend (HistoryEntity) -> Unit)? = null,
    private val onTrackerSyncPush: (suspend (LibraryEntity, Int) -> Unit)? = null,
) {
    val allLibraryItems: Flow<List<LibraryEntity>> = libraryDao.observeAll()
    val allHistoryItems: Flow<List<HistoryEntity>> = historyDao.observeAll()

    suspend fun getAllLibrarySnapshot(): List<LibraryEntity> = libraryDao.getAllSnapshot()

    fun observeEntry(mediaId: Int): Flow<LibraryEntity?> = libraryDao.observeById(mediaId)

    fun observeEntryForMedia(media: MangaMedia): Flow<LibraryEntity?> = libraryDao.observeMatching(
        mediaId = media.id,
        canonicalKey = media.resolvedCanonicalKey,
        aniListId = media.externalIds.aniListId,
        malId = media.externalIds.malId,
        kitsuId = media.externalIds.kitsuId,
    )

    fun observeHistoryForMedia(mediaId: Int): Flow<HistoryEntity?> =
        historyDao.observeByMediaId(mediaId)

    fun observeHistoryForMedia(media: MangaMedia): Flow<HistoryEntity?> = historyDao.observeMatching(
        mediaId = media.id,
        canonicalKey = media.resolvedCanonicalKey,
        aniListId = media.externalIds.aniListId,
        malId = media.externalIds.malId,
        kitsuId = media.externalIds.kitsuId,
    )

    suspend fun toggleSave(media: MangaMedia, status: ReadingStatus = ReadingStatus.PLAN_TO_READ) {
        val canonicalKey = media.resolvedCanonicalKey
        val existing = libraryDao.findMatching(
            mediaId = media.id,
            canonicalKey = canonicalKey,
            aniListId = media.externalIds.aniListId,
            malId = media.externalIds.malId,
            kitsuId = media.externalIds.kitsuId,
        )
        if (existing != null) {
            libraryDao.deleteMatching(existing.mediaId, canonicalKey)
            runCatching { onLocalBookmarkChanged?.invoke(existing, true) }
        } else {
            val entity = upsertMedia(media, status)
            runCatching { onLocalBookmarkChanged?.invoke(entity, false) }
            runCatching { onTrackerSyncPush?.invoke(entity, entity.chaptersRead) }
        }
    }

    suspend fun setReadingStatus(media: MangaMedia, status: ReadingStatus) {
        val entity = upsertMedia(media, status)
        runCatching { onLocalBookmarkChanged?.invoke(entity, false) }
        runCatching { onTrackerSyncPush?.invoke(entity, entity.chaptersRead) }
    }

    suspend fun removeFromLibrary(mediaId: Int) {
        val existing = libraryDao.getById(mediaId)
        libraryDao.deleteById(mediaId)
        if (existing != null) {
            runCatching { onLocalBookmarkChanged?.invoke(existing, true) }
        }
    }

    suspend fun saveReadingProgress(
        mediaId: Int,
        title: String,
        cover: String,
        chapterId: String,
        chapterLabel: String,
        sourceId: String,
        pageIndex: Int,
        totalPages: Int,
        canonicalKey: String = normalizeCanonicalKey(title, mediaId),
        chapterNumber: String = "",
        aniListId: Int? = if (mediaId in 1 until 1_000_000_000) mediaId else null,
        malId: Int? = null,
        kitsuId: String? = null,
    ) {
        val existing = historyDao.findMatching(
            mediaId = mediaId,
            canonicalKey = canonicalKey,
            aniListId = aniListId,
            malId = malId,
            kitsuId = kitsuId,
        )
        val stableMediaId = existing?.mediaId ?: mediaId
        val resolvedChNum = chapterNumber.ifBlank { extractChNum(chapterLabel) }
        val entity = HistoryEntity(
            mediaId = stableMediaId,
            title = title,
            cover = cover,
            itemId = chapterId,
            chapterLabel = chapterLabel,
            sourceId = sourceId,
            pageIndex = pageIndex,
            totalPages = totalPages,
            updatedAt = System.currentTimeMillis(),
            canonicalKey = canonicalKey.ifBlank { existing?.canonicalKey.orEmpty() },
            chapterNumber = resolvedChNum,
            aniListId = aniListId ?: existing?.aniListId,
            malId = malId ?: existing?.malId,
            kitsuId = kitsuId ?: existing?.kitsuId,
        )
        historyDao.upsert(entity)
        runCatching { onLocalHistoryChanged?.invoke(entity) }

        val chInt = resolvedChNum.toFloatOrNull()?.toInt()?.coerceAtLeast(0) ?: 0
        val libEntry = libraryDao.findMatching(
            mediaId = stableMediaId,
            canonicalKey = entity.canonicalKey,
            aniListId = entity.aniListId,
            malId = entity.malId,
            kitsuId = entity.kitsuId,
        )
        if (libEntry != null && chInt > libEntry.chaptersRead) {
            val updatedLib = libEntry.copy(
                chaptersRead = chInt,
                readingStatus = if (libEntry.readingStatus == ReadingStatus.PLAN_TO_READ.key) {
                    ReadingStatus.READING.key
                } else {
                    libEntry.readingStatus
                },
                savedAt = System.currentTimeMillis(),
                aniListId = libEntry.aniListId ?: entity.aniListId,
                malId = libEntry.malId ?: entity.malId,
                kitsuId = libEntry.kitsuId ?: entity.kitsuId,
            )
            libraryDao.upsert(updatedLib)
            runCatching { onLocalBookmarkChanged?.invoke(updatedLib, false) }
            runCatching { onTrackerSyncPush?.invoke(updatedLib, chInt) }
        } else if (libEntry != null && chInt > 0) {
            runCatching { onTrackerSyncPush?.invoke(libEntry, chInt) }
        }
    }

    suspend fun updateExternalIds(
        mediaId: Int,
        aniListId: Int? = null,
        malId: Int? = null,
        kitsuId: String? = null,
    ) {
        val existing = libraryDao.getById(mediaId) ?: return
        val updated = existing.copy(
            aniListId = aniListId ?: existing.aniListId,
            malId = malId ?: existing.malId,
            kitsuId = kitsuId ?: existing.kitsuId,
        )
        if (updated != existing) {
            libraryDao.upsert(updated)
        }
    }

    suspend fun mergeTrackerEntry(remote: LibraryEntity): Boolean {
        val existing = libraryDao.findMatching(
            mediaId = remote.mediaId,
            canonicalKey = remote.canonicalKey,
            aniListId = remote.aniListId,
            malId = remote.malId,
            kitsuId = remote.kitsuId,
        )
        if (existing == null) {
            libraryDao.upsert(remote)
            runCatching { onLocalBookmarkChanged?.invoke(remote, false) }
            return true
        }
        val mergedProgress = maxOf(existing.chaptersRead, remote.chaptersRead)
        val mergedStatus = if (remote.savedAt > existing.savedAt || remote.chaptersRead > existing.chaptersRead) {
            remote.readingStatus
        } else {
            existing.readingStatus
        }
        val merged = existing.copy(
            title = existing.title.ifBlank { remote.title },
            cover = existing.cover.ifBlank { remote.cover },
            banner = existing.banner.ifBlank { remote.banner },
            kind = if (existing.kind.isBlank()) remote.kind else existing.kind,
            format = if (existing.format.isBlank()) remote.format else existing.format,
            status = if (existing.status == "Unknown") remote.status else existing.status,
            readingStatus = mergedStatus,
            chaptersTotal = existing.chaptersTotal ?: remote.chaptersTotal,
            averageScore = existing.averageScore ?: remote.averageScore,
            savedAt = maxOf(existing.savedAt, remote.savedAt),
            canonicalKey = existing.canonicalKey.ifBlank { remote.canonicalKey },
            aniListId = existing.aniListId ?: remote.aniListId,
            malId = existing.malId ?: remote.malId,
            kitsuId = existing.kitsuId ?: remote.kitsuId,
            chaptersRead = mergedProgress,
        )
        val changed = merged != existing
        if (changed) {
            libraryDao.upsert(merged)
            runCatching { onLocalBookmarkChanged?.invoke(merged, false) }
        }
        return changed
    }

    suspend fun mergeRemoteBookmark(remote: LibraryEntity) {
        val existing = libraryDao.findMatching(
            mediaId = remote.mediaId,
            canonicalKey = remote.canonicalKey,
            aniListId = remote.aniListId,
            malId = remote.malId,
            kitsuId = remote.kitsuId,
        )
        if (existing == null || remote.savedAt >= existing.savedAt) {
            libraryDao.upsert(
                remote.copy(
                    mediaId = existing?.mediaId ?: remote.mediaId,
                    aniListId = remote.aniListId ?: existing?.aniListId,
                    malId = remote.malId ?: existing?.malId,
                    kitsuId = remote.kitsuId ?: existing?.kitsuId,
                    chaptersRead = maxOf(remote.chaptersRead, existing?.chaptersRead ?: 0),
                )
            )
        }
    }

    suspend fun mergeRemoteHistory(remote: HistoryEntity) {
        val existing = historyDao.findMatching(
            mediaId = remote.mediaId,
            canonicalKey = remote.canonicalKey,
            aniListId = remote.aniListId,
            malId = remote.malId,
            kitsuId = remote.kitsuId,
        )
        if (existing == null || remote.updatedAt >= existing.updatedAt) {
            historyDao.upsert(
                remote.copy(
                    mediaId = existing?.mediaId ?: remote.mediaId,
                    aniListId = remote.aniListId ?: existing?.aniListId,
                    malId = remote.malId ?: existing?.malId,
                    kitsuId = remote.kitsuId ?: existing?.kitsuId,
                )
            )
        }
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }

    suspend fun clearLibrary() {
        libraryDao.clearAll()
    }

    private suspend fun upsertMedia(media: MangaMedia, status: ReadingStatus): LibraryEntity {
        val canonicalKey = media.resolvedCanonicalKey
        val existing = libraryDao.findMatching(
            mediaId = media.id,
            canonicalKey = canonicalKey,
            aniListId = media.externalIds.aniListId,
            malId = media.externalIds.malId,
            kitsuId = media.externalIds.kitsuId,
        )
        val historyMatch = historyDao.findMatching(
            mediaId = existing?.mediaId ?: media.id,
            canonicalKey = canonicalKey,
            aniListId = media.externalIds.aniListId,
            malId = media.externalIds.malId,
            kitsuId = media.externalIds.kitsuId,
        )
        val historyCh = historyMatch?.chapterNumber?.toFloatOrNull()?.toInt()?.coerceAtLeast(0) ?: 0
        val entity = LibraryEntity(
            mediaId = existing?.mediaId ?: media.id,
            title = media.displayTitle,
            cover = media.bestCover,
            banner = media.bestBanner,
            kind = media.kind.name,
            format = media.format,
            status = media.formattedStatus,
            readingStatus = status.key,
            chaptersTotal = media.chapters,
            averageScore = media.averageScore,
            savedAt = System.currentTimeMillis(),
            canonicalKey = canonicalKey,
            aniListId = media.externalIds.aniListId ?: existing?.aniListId,
            malId = media.externalIds.malId ?: existing?.malId,
            kitsuId = media.externalIds.kitsuId ?: existing?.kitsuId,
            chaptersRead = maxOf(existing?.chaptersRead ?: 0, historyCh),
        )
        libraryDao.upsert(entity)
        return entity
    }

    companion object {
        fun normalizeCanonicalKey(title: String, fallbackId: Int): String {
            val slug = title.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(96)
            return slug.ifBlank { "media_$fallbackId" }
        }

        private fun extractChNum(label: String): String =
            Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.getOrNull(1).orEmpty()
    }
}
