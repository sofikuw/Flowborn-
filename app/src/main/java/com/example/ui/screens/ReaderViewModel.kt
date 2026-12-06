package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.remote.EverythingMoeRepository
import com.example.data.remote.ExtensionRepository
import com.example.data.remote.MultiSourceMangaRepository
import com.example.domain.model.ChapterInfo
import com.example.domain.model.ChapterPagesResult
import com.example.domain.model.MediaKind
import com.example.domain.model.NovelReaderTheme
import com.example.domain.model.ReaderContentType
import com.example.domain.model.ReaderMode
import com.example.domain.model.SourceExtension
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReaderUiState(
    val title: String = "",
    val isNovel: Boolean = false,
    val contentType: ReaderContentType = ReaderContentType.IMAGES,
    val chapters: List<ChapterInfo> = emptyList(),
    val currentChapter: ChapterInfo? = null,
    val pageUrls: List<String> = emptyList(),
    val chapterTitle: String = "",
    val novelParagraphs: List<String> = emptyList(),
    val novelImages: List<String> = emptyList(),
    val estimatedMinutes: Int = 0,
    val currentPageIndex: Int = 0,
    val initialScrollIndex: Int = 0,
    val readerMode: ReaderMode = ReaderMode.WEBTOON,
    val dataSaver: Boolean = true,
    val novelFontSizeSp: Float = 17f,
    val novelSerif: Boolean = true,
    val novelTheme: NovelReaderTheme = NovelReaderTheme.DARK,
    val activeSourceId: String = MultiSourceMangaRepository.SOURCE_MANGADEX,
    val activeSourceName: String = "MangaDex",
    val nativeSources: List<SourceExtension> = emptyList(),
    val everythingMoeSources: List<SourceExtension> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

class ReaderViewModel(
    private val mediaId: Int,
    private val title: String,
    private val altTitle: String?,
    private val cover: String,
    private val initialChapterUrl: String?,
    private val initialSourceId: String?,
    private val initialPageIndex: Int = 0,
    private val mediaKind: MediaKind = MediaKind.MANGA,
    private val canonicalKey: String? = null,
    private val aniListId: Int? = null,
    private val malId: Int? = null,
    private val kitsuId: String? = null,
    private val multiSourceMangaRepository: MultiSourceMangaRepository,
    private val everythingMoeRepository: EverythingMoeRepository,
    private val extensionRepository: ExtensionRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsPreferences: SettingsPreferences,
) : ViewModel() {

    private val isNovelMedia: Boolean = mediaKind == MediaKind.LIGHT_NOVEL ||
        multiSourceMangaRepository.isNovelSource(initialSourceId)

    private val defaultSourceId = initialSourceId ?: if (isNovelMedia) {
        MultiSourceMangaRepository.SOURCE_NOVELBIN
    } else {
        MultiSourceMangaRepository.SOURCE_MANGADEX
    }

    private val _uiState = MutableStateFlow(
        ReaderUiState(
            title = title,
            isNovel = isNovelMedia,
            contentType = if (isNovelMedia) ReaderContentType.NOVEL_TEXT else ReaderContentType.IMAGES,
            initialScrollIndex = initialPageIndex.coerceAtLeast(0),
            currentPageIndex = initialPageIndex.coerceAtLeast(0),
            activeSourceId = defaultSourceId,
            activeSourceName = multiSourceMangaRepository.displayNameFor(defaultSourceId),
        )
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var saveProgressJob: Job? = null
    private var hasAppliedInitialScroll = false

    init {
        observeAvailableSources()
        initializeReader(targetSourceId = initialSourceId)
    }

    private fun observeAvailableSources() {
        viewModelScope.launch {
            runCatching { extensionRepository.loadEverythingMoeSources(forceRefresh = false) }
        }
        viewModelScope.launch {
            extensionRepository.sourcesFlow.collect { allSources ->
                val native = allSources.filter { src ->
                    multiSourceMangaRepository.isNativeSource(src.id) &&
                        src.isEnabled &&
                        if (isNovelMedia) {
                            MediaKind.LIGHT_NOVEL in src.supportedKinds
                        } else {
                            MediaKind.LIGHT_NOVEL !in src.supportedKinds
                        }
                }
                val em = allSources.filter { src ->
                    src.fromEverythingMoe && src.isEnabled &&
                        if (isNovelMedia) {
                            MediaKind.LIGHT_NOVEL in src.supportedKinds
                        } else {
                            MediaKind.LIGHT_NOVEL !in src.supportedKinds
                        }
                }
                _uiState.update {
                    it.copy(
                        nativeSources = native,
                        everythingMoeSources = em,
                    )
                }
            }
        }
    }

    private fun initializeReader(
        targetSourceId: String?,
        preferredChapterNumber: String? = null,
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    activeSourceId = targetSourceId ?: it.activeSourceId,
                    activeSourceName = multiSourceMangaRepository.displayNameFor(targetSourceId ?: it.activeSourceId),
                )
            }
            val settings = settingsPreferences.settingsFlow.first()
            _uiState.update {
                it.copy(
                    readerMode = settings.readerMode,
                    dataSaver = settings.dataSaver,
                    novelFontSizeSp = settings.novelFontSizeSp,
                    novelSerif = settings.novelSerif,
                    novelTheme = settings.novelTheme,
                )
            }

            val preferred = targetSourceId ?: if (isNovelMedia) MultiSourceMangaRepository.SOURCE_NOVELBIN else null
            val match = runCatching {
                multiSourceMangaRepository.findChapters(
                    sourceId = preferred,
                    title = title,
                    altTitle = altTitle,
                    kind = mediaKind,
                    language = settings.preferredLanguage,
                    disabledSources = settings.disabledSources,
                )
            }.getOrNull()

            val orderedAscending = match?.chapters.orEmpty()
                .sortedBy { it.chapterNumber?.toFloatOrNull() ?: Float.MAX_VALUE }

            if (orderedAscending.isEmpty()) {
                val triedName = multiSourceMangaRepository.displayNameFor(targetSourceId)
                _uiState.update {
                    it.copy(
                        chapters = emptyList(),
                        isLoading = false,
                        errorMessage = if (targetSourceId != null) {
                            "No readable chapters found on $triedName. Try switching to another source."
                        } else {
                            "No readable chapters found across built-in sources. Tap Switch Source to pick another."
                        },
                    )
                }
                return@launch
            }

            val targetChapter = orderedAscending.firstOrNull { it.id == initialChapterUrl }
                ?: preferredChapterNumber?.let { num ->
                    orderedAscending.firstOrNull { it.chapterNumber == num }
                }
                ?: orderedAscending.first()

            val startPage = if (!hasAppliedInitialScroll && targetChapter.id == initialChapterUrl && initialPageIndex > 0) {
                hasAppliedInitialScroll = true
                initialPageIndex
            } else {
                0
            }

            _uiState.update {
                it.copy(
                    chapters = orderedAscending,
                    activeSourceId = match!!.sourceId,
                    activeSourceName = multiSourceMangaRepository.displayNameFor(match.sourceId),
                )
            }
            loadChapter(
                chapter = targetChapter,
                dataSaver = settings.dataSaver,
                allowSourceFallback = targetSourceId == null,
                restorePageIndex = startPage,
            )
        }
    }

    fun switchSource(sourceId: String) {
        val currentChNum = _uiState.value.currentChapter?.chapterNumber
        initializeReader(targetSourceId = sourceId, preferredChapterNumber = currentChNum)
    }

    fun switchEverythingMoeSource(source: SourceExtension) {
        val mapped = extensionRepository.resolveExtractorId(source)
        if (mapped != null) {
            switchSource(mapped)
            return
        }
        val currentChNum = _uiState.value.currentChapter?.chapterNumber
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    activeSourceId = source.id,
                    activeSourceName = source.name,
                )
            }
            val settings = settingsPreferences.settingsFlow.first()
            val match = runCatching {
                multiSourceMangaRepository.findChaptersForEverythingMoeSource(
                    source = source,
                    everythingMoeRepository = everythingMoeRepository,
                    title = title,
                    altTitle = altTitle,
                    kind = mediaKind,
                    language = settings.preferredLanguage,
                    forceRefresh = true,
                )
            }.getOrNull()

            val orderedAscending = match?.chapters.orEmpty()
                .sortedBy { it.chapterNumber?.toFloatOrNull() ?: Float.MAX_VALUE }

            if (orderedAscending.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "No matching chapters extracted from ${source.name}. Try another source.",
                    )
                }
                return@launch
            }

            val targetChapter = currentChNum?.let { num ->
                orderedAscending.firstOrNull { it.chapterNumber == num }
            } ?: orderedAscending.first()

            _uiState.update {
                it.copy(
                    chapters = orderedAscending,
                    activeSourceId = match!!.sourceId,
                    activeSourceName = source.name,
                )
            }
            loadChapter(targetChapter, settings.dataSaver, allowSourceFallback = false, restorePageIndex = 0)
        }
    }

    fun selectChapter(chapter: ChapterInfo) {
        viewModelScope.launch {
            loadChapter(chapter, _uiState.value.dataSaver, allowSourceFallback = true, restorePageIndex = 0)
        }
    }

    fun openPreviousChapter() {
        val list = _uiState.value.chapters
        val idx = list.indexOfFirst { it.id == _uiState.value.currentChapter?.id }
        if (idx > 0) {
            selectChapter(list[idx - 1])
        }
    }

    fun openNextChapter() {
        val list = _uiState.value.chapters
        val idx = list.indexOfFirst { it.id == _uiState.value.currentChapter?.id }
        if (idx >= 0 && idx + 1 < list.size) {
            selectChapter(list[idx + 1])
        }
    }

    fun setReaderMode(mode: ReaderMode) {
        _uiState.update { it.copy(readerMode = mode) }
        viewModelScope.launch { settingsPreferences.setReaderMode(mode) }
    }

    fun toggleDataSaver() {
        val next = !_uiState.value.dataSaver
        _uiState.update { it.copy(dataSaver = next) }
        viewModelScope.launch {
            settingsPreferences.setDataSaver(next)
            _uiState.value.currentChapter?.let { loadChapter(it, next, allowSourceFallback = false, restorePageIndex = _uiState.value.currentPageIndex) }
        }
    }

    fun adjustNovelFontSize(delta: Float) {
        val next = (_uiState.value.novelFontSizeSp + delta).coerceIn(13f, 26f)
        _uiState.update { it.copy(novelFontSizeSp = next) }
        viewModelScope.launch { settingsPreferences.setNovelFontSize(next) }
    }

    fun toggleNovelSerif() {
        val next = !_uiState.value.novelSerif
        _uiState.update { it.copy(novelSerif = next) }
        viewModelScope.launch { settingsPreferences.setNovelSerif(next) }
    }

    fun setNovelTheme(theme: NovelReaderTheme) {
        _uiState.update { it.copy(novelTheme = theme) }
        viewModelScope.launch { settingsPreferences.setNovelTheme(theme) }
    }

    fun onPageVisible(index: Int) {
        val state = _uiState.value
        val ch = state.currentChapter ?: return
        val total = if (state.contentType == ReaderContentType.NOVEL_TEXT) {
            state.novelParagraphs.size
        } else {
            state.pageUrls.size
        }
        if (total == 0 || index == state.currentPageIndex) return
        _uiState.update { it.copy(currentPageIndex = index) }

        saveProgressJob?.cancel()
        saveProgressJob = viewModelScope.launch {
            delay(450)
            libraryRepository.saveReadingProgress(
                mediaId = mediaId,
                title = title,
                cover = cover,
                chapterId = ch.id,
                chapterLabel = ch.displayLabel,
                sourceId = ch.sourceId,
                pageIndex = index,
                totalPages = total,
                canonicalKey = canonicalKey ?: LibraryRepository.normalizeCanonicalKey(title, mediaId),
                chapterNumber = ch.chapterNumber.orEmpty(),
                aniListId = aniListId ?: if (mediaId in 1 until 1_000_000_000) mediaId else null,
                malId = malId,
                kitsuId = kitsuId,
            )
        }
    }

    fun retry() {
        val ch = _uiState.value.currentChapter
        if (ch == null) {
            initializeReader(targetSourceId = _uiState.value.activeSourceId)
        } else {
            viewModelScope.launch { loadChapter(ch, _uiState.value.dataSaver, allowSourceFallback = true, restorePageIndex = 0) }
        }
    }

    private suspend fun loadChapter(
        chapter: ChapterInfo,
        dataSaver: Boolean,
        allowSourceFallback: Boolean,
        restorePageIndex: Int = 0,
    ) {
        val isNovelCh = chapter.isNovel || isNovelMedia
        _uiState.update {
            it.copy(
                currentChapter = chapter,
                activeSourceId = chapter.sourceId,
                activeSourceName = multiSourceMangaRepository.displayNameFor(chapter.sourceId),
                isLoading = true,
                errorMessage = null,
                currentPageIndex = restorePageIndex,
                initialScrollIndex = restorePageIndex,
            )
        }

        val primaryResult = runCatching {
            multiSourceMangaRepository.getChapterPages(
                sourceId = chapter.sourceId,
                chapterIdOrUrl = chapter.id,
                dataSaver = dataSaver,
                isNovel = isNovelCh,
            )
        }.getOrNull()

        if (primaryResult != null && hasReadableContent(primaryResult)) {
            applyLoadedContent(chapter, primaryResult, dataSaver, restorePageIndex)
            return
        }

        if (allowSourceFallback) {
            val fallbackSources = multiSourceMangaRepository.nativeSourcesForKind(mediaKind)
                .map { it.id }
                .filter { it != chapter.sourceId }
            val settings = settingsPreferences.settingsFlow.first()

            for (fallbackId in fallbackSources) {
                if (fallbackId in settings.disabledSources) continue
                val altMatch = runCatching {
                    multiSourceMangaRepository.findChapters(
                        sourceId = fallbackId,
                        title = title,
                        altTitle = altTitle,
                        kind = mediaKind,
                        language = settings.preferredLanguage,
                    )
                }.getOrNull() ?: continue

                val altAsc = altMatch.chapters.sortedBy { it.chapterNumber?.toFloatOrNull() ?: Float.MAX_VALUE }
                val altCh = chapter.chapterNumber?.let { num ->
                    altAsc.firstOrNull { it.chapterNumber == num }
                } ?: altAsc.firstOrNull() ?: continue

                val altPages = runCatching {
                    multiSourceMangaRepository.getChapterPages(
                        sourceId = fallbackId,
                        chapterIdOrUrl = altCh.id,
                        dataSaver = dataSaver,
                        isNovel = isNovelCh || altCh.isNovel,
                    )
                }.getOrNull()

                if (altPages != null && hasReadableContent(altPages)) {
                    _uiState.update {
                        it.copy(
                            chapters = altAsc,
                            currentChapter = altCh,
                            activeSourceId = fallbackId,
                            activeSourceName = multiSourceMangaRepository.displayNameFor(fallbackId),
                        )
                    }
                    applyLoadedContent(altCh, altPages, dataSaver, restorePageIndex)
                    return
                }
            }
        }

        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = "Could not load chapter from ${multiSourceMangaRepository.displayNameFor(chapter.sourceId)}. Tap Retry or Switch Source.",
            )
        }
    }

    private fun hasReadableContent(result: ChapterPagesResult): Boolean =
        if (result.contentType == ReaderContentType.NOVEL_TEXT) {
            result.novelParagraphs.isNotEmpty()
        } else {
            result.pageUrls.isNotEmpty()
        }

    private suspend fun applyLoadedContent(
        chapter: ChapterInfo,
        result: ChapterPagesResult,
        dataSaver: Boolean,
        restorePageIndex: Int,
    ) {
        val total = if (result.contentType == ReaderContentType.NOVEL_TEXT) {
            result.novelParagraphs.size
        } else {
            result.pageUrls.size
        }
        val clampedStart = restorePageIndex.coerceIn(0, (total - 1).coerceAtLeast(0))

        _uiState.update {
            it.copy(
                contentType = result.contentType,
                pageUrls = result.pageUrls,
                chapterTitle = result.chapterTitle,
                novelParagraphs = result.novelParagraphs,
                novelImages = result.novelImages,
                estimatedMinutes = result.estimatedMinutes,
                initialScrollIndex = clampedStart,
                currentPageIndex = clampedStart,
                isLoading = false,
                errorMessage = null,
            )
        }

        libraryRepository.saveReadingProgress(
            mediaId = mediaId,
            title = title,
            cover = cover,
            chapterId = chapter.id,
            chapterLabel = chapter.displayLabel,
            sourceId = chapter.sourceId,
            pageIndex = clampedStart,
            totalPages = total,
            canonicalKey = canonicalKey ?: LibraryRepository.normalizeCanonicalKey(title, mediaId),
            chapterNumber = chapter.chapterNumber.orEmpty(),
            aniListId = aniListId ?: if (mediaId in 1 until 1_000_000_000) mediaId else null,
            malId = malId,
            kitsuId = kitsuId,
        )

        // Quietly prefetch next chapter for fast transitions
        val list = _uiState.value.chapters
        val idx = list.indexOfFirst { it.id == chapter.id }
        if (idx >= 0 && idx + 1 < list.size) {
            val nextChapter = list[idx + 1]
            viewModelScope.launch {
                runCatching {
                    multiSourceMangaRepository.getChapterPages(
                        sourceId = nextChapter.sourceId,
                        chapterIdOrUrl = nextChapter.id,
                        dataSaver = dataSaver,
                        isNovel = nextChapter.isNovel || isNovelMedia,
                    )
                }
            }
        }
    }
}
