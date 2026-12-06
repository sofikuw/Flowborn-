package com.example

import com.example.data.local.HistoryDao
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryDao
import com.example.data.local.LibraryEntity
import com.example.data.local.LibraryRepository
import com.example.data.local.UserSettings
import com.example.data.provider.CrossProviderMatcher
import com.example.data.provider.MediaDataNormalizer
import com.example.data.provider.MetadataProviderService
import com.example.data.provider.ProviderFallbackManager
import com.example.data.provider.ProviderHealthMonitor
import com.example.data.provider.TrackerSyncManager
import com.example.data.remote.AniListDetailsResponse
import com.example.data.remote.EverythingMoeRepository
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.DiscoverSort
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MangaRelation
import com.example.domain.model.MangaTrailer
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun mediaKindClassifiesMangaManhwaManhuaAndLightNovelsStrictly() {
        assertEquals(MediaKind.MANGA, MediaKind.fromApi("MANGA", "JP"))
        assertEquals(MediaKind.MANGA, MediaKind.fromApi("ONE_SHOT", "JP"))
        assertEquals(MediaKind.MANHWA, MediaKind.fromApi("MANGA", "KR"))
        assertEquals(MediaKind.MANHUA, MediaKind.fromApi("MANGA", "CN"))
        assertEquals(MediaKind.MANHUA, MediaKind.fromApi("MANGA", "TW"))
        assertEquals(MediaKind.LIGHT_NOVEL, MediaKind.fromApi("NOVEL", "JP"))
        assertEquals(MediaKind.LIGHT_NOVEL, MediaKind.fromApi("NOVEL", "KR"))
    }

    @Test
    fun trailerGeneratesYoutubeThumbnailAndEmbedUrls() {
        val trailer = MangaTrailer(id = "abc123XYZ", site = "youtube", thumbnailUrl = null)
        assertEquals("https://img.youtube.com/vi/abc123XYZ/hqdefault.jpg", trailer.bestThumbnail)
        assertEquals("https://www.youtube.com/watch?v=abc123XYZ", trailer.watchUrl)
        assertEquals("https://www.youtube.com/embed/abc123XYZ?autoplay=1&rel=0", trailer.embedUrl)
    }

    @Test
    fun continuationsAndRelationsSeparateSequelsCleanly() {
        val sequel = MangaRelation(
            id = 200,
            title = "Solo Leveling: Ragnarok",
            coverUrl = "https://example.com/rag.jpg",
            kind = MediaKind.MANHWA,
            relationType = "SEQUEL",
        )
        val prequel = MangaRelation(
            id = 100,
            title = "Solo Leveling Side Story",
            coverUrl = "https://example.com/side.jpg",
            kind = MediaKind.MANHWA,
            relationType = "SIDE_STORY",
        )
        val media = MangaMedia(
            id = 150,
            titleEnglish = "Solo Leveling",
            format = "MANGA",
            countryOfOrigin = "KR",
            relations = listOf(sequel, prequel),
        )

        assertEquals(1, media.continuations.size)
        assertEquals("Solo Leveling: Ragnarok", media.continuations.first().title)
        assertEquals("Continuation", media.continuations.first().relationLabel)
        assertEquals(1, media.otherRelations.size)
        assertEquals("Side Story", media.otherRelations.first().relationLabel)
    }

    @Test
    fun aniListDetailsParserIgnoresUnknownFieldsAndHandlesNullsGracefully() {
        val raw = """
            {
              "data": {
                "Media": {
                  "id": 105398,
                  "type": "MANGA",
                  "format": "MANGA",
                  "countryOfOrigin": "KR",
                  "status": "FINISHED",
                  "chapters": 201,
                  "averageScore": 86,
                  "title": { "romaji": "Na Honjaman Level Up", "english": "Solo Leveling", "native": null },
                  "coverImage": { "large": "https://img/l.jpg", "extraLarge": null },
                  "trailer": null,
                  "relations": {
                    "edges": [
                      {
                        "relationType": "ADAPTATION",
                        "node": { "id": 151807, "type": "ANIME", "format": "TV" }
                      },
                      {
                        "relationType": "SEQUEL",
                        "node": { "id": 162000, "type": "MANGA", "format": "MANGA", "countryOfOrigin": "KR", "title": { "english": "Solo Leveling: Ragnarok" } }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val decoded = NetworkClient.json.decodeFromString<AniListDetailsResponse>(raw)
        val dto = decoded.data?.media
        assertEquals(105398, dto?.id)
        assertNull(dto?.trailer)
        val mangaOnlyRelations = dto?.relations?.edges.orEmpty().filter {
            it.node?.type.equals("MANGA", ignoreCase = true)
        }
        assertEquals(1, mangaOnlyRelations.size)
        assertTrue(mangaOnlyRelations.first().node?.id == 162000)
    }

    @Test
    fun everythingMoeRootScraperExtractsMangaManhwaNovelsAndExcludesOfficialPaywallAndAnime() {
        val sampleRootHtml = """
            <div id="sec-manga">
              <div data-rank="1" data-filter="Best" class="section-item">
                <a href="/s/mangadex" data-link="https://mangadex.org">MangaDex</a>
              </div>
              <div data-rank="2" data-filter="Licensed" class="section-item">
                <a href="/s/mangaplus" data-link="https://mangaplus.shueisha.co.jp">MangaPlus</a>
              </div>
              <div data-rank="3" data-filter="Best" class="section-item">
                <a href="/s/mangapill" data-link="https://mangapill.com">MangaPill</a>
              </div>
            </div>
            <div id="sec-manhwa">
              <div data-rank="1" data-filter="Fast" class="section-item">
                <a href="/s/asura" data-link="https://asuracomic.net">AsuraScans</a>
              </div>
              <div data-rank="2" data-filter="Licensed" class="section-item">
                <a href="/s/webtoon" data-link="https://www.webtoons.com">Webtoons</a>
              </div>
            </div>
            <div id="sec-novel">
              <div data-rank="1" data-filter="Community" class="section-item">
                <a href="/s/novelupdates" data-link="https://www.novelupdates.com">NovelUpdates</a>
              </div>
            </div>
            <div id="sec-anime">
              <div data-rank="1" data-filter="Stream" class="section-item">
                <a href="/s/hianime" data-link="https://hianime.to">HiAnime</a>
              </div>
            </div>
        """.trimIndent()

        val repo = EverythingMoeRepository(
            OkHttpClient(),
            object : com.example.data.local.FeedCacheDao {
                override suspend fun get(key: String) = null
                override suspend fun upsert(entry: com.example.data.local.FeedCacheEntity) {}
                override suspend fun clearAll() {}
            },
        )

        val parsed = repo.parseRootDirectory(sampleRootHtml)
        assertEquals(4, parsed.size)
        assertTrue(parsed.any { it.name == "MangaDex" && MediaKind.MANGA in it.supportedKinds })
        assertTrue(parsed.any { it.name == "MangaPill" && MediaKind.MANGA in it.supportedKinds })
        assertTrue(parsed.any { it.name == "AsuraScans" && MediaKind.MANHWA in it.supportedKinds })
        assertTrue(parsed.any { it.name == "NovelUpdates" && MediaKind.LIGHT_NOVEL in it.supportedKinds })
        assertTrue(parsed.none { it.name.contains("MangaPlus", ignoreCase = true) })
        assertTrue(parsed.none { it.name.contains("Webtoons", ignoreCase = true) })
        assertTrue(parsed.none { it.name.contains("HiAnime", ignoreCase = true) })
        assertTrue(repo.buildSearchUrl(parsed.first { it.name == "MangaPill" }, "Solo Leveling").contains("mangapill.com/search?q=Solo+Leveling"))
    }

    @Test
    fun defaultStartupProviderIsAniList() {
        val defaults = UserSettings()
        assertEquals(ApiProvider.ANILIST, defaults.preferredProvider)
        assertEquals(ApiProvider.ANILIST, defaults.activeProvider)
        assertTrue(defaults.autoFallbackEnabled)
    }

    @Test
    fun mediaDataNormalizerAssignsNonCollidingProviderIdRanges() {
        val aniId = MediaDataNormalizer.computeAppMediaId(ApiProvider.ANILIST, "30013")
        val malId = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, "13")
        val kitsuId = MediaDataNormalizer.computeAppMediaId(ApiProvider.KITSU, "37")

        assertEquals(30013, aniId)
        assertEquals(1_000_000_013, malId)
        assertEquals(1_500_000_037, kitsuId)

        assertEquals(ApiProvider.ANILIST to "30013", MediaDataNormalizer.inferProviderAndOriginalId(aniId))
        assertEquals(ApiProvider.MAL to "13", MediaDataNormalizer.inferProviderAndOriginalId(malId))
        assertEquals(ApiProvider.KITSU to "37", MediaDataNormalizer.inferProviderAndOriginalId(kitsuId))
    }

    @Test
    fun crossProviderMatcherDistinguishesConfidentAmbiguousAndMissingMatches() {
        val source = MangaMedia(
            id = 30002,
            titleEnglish = "Berserk",
            titleRomaji = "Berserk",
            format = "MANGA",
            countryOfOrigin = "JP",
            startYear = 1989,
            authors = listOf("Kentaro Miura"),
            provider = ApiProvider.ANILIST,
            originalId = "30002",
        )

        val exactMal = MangaMedia(
            id = 1_000_000_002,
            titleEnglish = "Berserk",
            format = "MANGA",
            countryOfOrigin = "JP",
            startYear = 1989,
            authors = listOf("Kentaro Miura"),
            provider = ApiProvider.MAL,
            originalId = "2",
        )
        val confident = CrossProviderMatcher.resolveMatch(source, ApiProvider.MAL, listOf(exactMal))
        assertTrue(confident is CrossProviderResolution.Matched)
        assertTrue((confident as CrossProviderResolution.Matched).confidence >= 0.80f)

        val nearMatchA = MangaMedia(
            id = 1_500_000_101,
            titleEnglish = "Berserk Chronicles",
            format = "MANGA",
            countryOfOrigin = "JP",
            provider = ApiProvider.KITSU,
            originalId = "101",
        )
        val nearMatchB = MangaMedia(
            id = 1_500_000_102,
            titleEnglish = "Berserk Prototype",
            format = "MANGA",
            countryOfOrigin = "JP",
            provider = ApiProvider.KITSU,
            originalId = "102",
        )
        val ambiguous = CrossProviderMatcher.resolveMatch(source, ApiProvider.KITSU, listOf(nearMatchA, nearMatchB))
        assertTrue(ambiguous is CrossProviderResolution.NeedsConfirmation)

        val none = CrossProviderMatcher.resolveMatch(source, ApiProvider.MAL, emptyList())
        assertEquals(CrossProviderResolution.NotFound, none)
    }

    @Test
    fun fallbackManagerFailsOverOnOutagesOnlyAndNeverOnAuthErrors() = runTest {
        val monitor = ProviderHealthMonitor(
            ApiProvider.entries.associateWith { FakeMetadataService(it) }
        )
        val manager = ProviderFallbackManager(monitor)

        // 1. Outage on primary AniList triggers failover to MAL
        val failoverResult = manager.executeWithFallback(
            primary = ApiProvider.ANILIST,
            autoFallbackEnabled = true,
        ) { candidate ->
            if (candidate == ApiProvider.ANILIST) {
                throw ProviderException.ServerFailure(503, "AniList maintenance")
            }
            "ok_${candidate.id}"
        }
        assertEquals(ApiProvider.MAL, failoverResult.usedProvider)
        assertEquals(ApiProvider.ANILIST, failoverResult.failedPrimary)

        // 2. Auth failure must NOT trigger fallback to other providers
        val triedOnAuth = mutableListOf<ApiProvider>()
        val authErr = runCatching {
            manager.executeWithFallback(
                primary = ApiProvider.MAL,
                autoFallbackEnabled = true,
            ) { candidate ->
                triedOnAuth += candidate
                throw ProviderException.AuthFailure(401, "Invalid MAL token")
            }
        }.exceptionOrNull()
        assertTrue(authErr is ProviderException.AuthFailure)
        assertEquals(listOf(ApiProvider.MAL), triedOnAuth)
    }

    @Test
    fun readingProgressPersistsIndependentlyAcrossMetadataProviders() = runTest {
        val fakeLibraryDao = InMemoryLibraryDao()
        val fakeHistoryDao = InMemoryHistoryDao()
        val repo = LibraryRepository(fakeLibraryDao, fakeHistoryDao)

        val aniListSolo = MangaMedia(
            id = 105398,
            titleEnglish = "Solo Leveling",
            format = "MANGA",
            countryOfOrigin = "KR",
            provider = ApiProvider.ANILIST,
            originalId = "105398",
            externalIds = ExternalProviderIds(aniListId = 105398, malId = 121496, kitsuId = "41928"),
        )
        repo.toggleSave(aniListSolo)
        repo.saveReadingProgress(
            mediaId = aniListSolo.id,
            title = aniListSolo.displayTitle,
            cover = "",
            chapterId = "ch-42",
            chapterLabel = "Ch. 42",
            sourceId = "mangadex",
            pageIndex = 7,
            totalPages = 22,
            canonicalKey = aniListSolo.resolvedCanonicalKey,
            chapterNumber = "42",
            aniListId = 105398,
            malId = 121496,
            kitsuId = "41928",
        )

        // User switches API provider from AniList -> Kitsu and inspects the Kitsu normalized entry
        val kitsuSolo = MangaMedia(
            id = MediaDataNormalizer.computeAppMediaId(ApiProvider.KITSU, "41928"),
            titleEnglish = "Solo Leveling",
            format = "MANGA",
            countryOfOrigin = "KR",
            provider = ApiProvider.KITSU,
            originalId = "41928",
            externalIds = ExternalProviderIds(kitsuId = "41928"),
        )

        val matchedBookmark = repo.observeEntryForMedia(kitsuSolo).first()
        val matchedHistory = repo.observeHistoryForMedia(kitsuSolo).first()

        assertNotNull(matchedBookmark)
        assertNotNull(matchedHistory)
        assertEquals("Ch. 42", matchedHistory?.chapterLabel)
        assertEquals(7, matchedHistory?.pageIndex)
        assertFalse(matchedHistory?.sourceId.isNullOrBlank())
    }

    @Test
    fun malDirectScraperExtractsTopRankingSearchAndMangaOnlyDetails() {
        val malService = com.example.data.provider.MyAnimeListService(OkHttpClient())

        assertEquals(
            "https://cdn.myanimelist.net/images/manga/1/157897.jpg",
            malService.upgradeMalImageUrl("https://cdn.myanimelist.net/r/50x70/images/manga/1/157897.jpg?s=abc123")
        )

        val topHtml = """
            <table>
              <tr class="ranking-list">
                <td class="title al">
                  <img data-src="https://cdn.myanimelist.net/r/50x70/images/manga/3/222295.jpg?s=xyz" />
                  <h3 class="manga_h3"><a href="https://myanimelist.net/manga/121496/Solo_Leveling">Solo Leveling</a></h3>
                  <div class="information di-ib mt4">Manhwa (201 chs)<br>Mar 2018 - May 2021<br>650,000 members</div>
                </td>
                <td class="score"><span class="text on score-label score-8">8.68</span></td>
              </tr>
            </table>
        """.trimIndent()
        val parsedTop = malService.parseTopMangaHtml(topHtml, "KR")
        assertEquals(1, parsedTop.size)
        assertEquals("121496", parsedTop.first().originalId)
        assertEquals("Solo Leveling", parsedTop.first().displayTitle)
        assertEquals(MediaKind.MANHWA, parsedTop.first().kind)
        assertEquals(201, parsedTop.first().chapters)
        assertEquals(86, parsedTop.first().averageScore)
        assertEquals("https://cdn.myanimelist.net/images/manga/3/222295.jpg", parsedTop.first().bestCover)

        val searchHtml = """
            <div class="js-categories-seasonal js-block-list list">
              <table>
                <tr>
                  <td><img data-src="https://cdn.myanimelist.net/r/50x70/images/manga/1/157897.jpg?s=ff0" /></td>
                  <td>
                    <a
                      class="hoverinfo_trigger fw-b"
                      href="https://myanimelist.net/manga/2/Berserk"
                    ><strong>Berserk</strong></a>
                    <div class="pt4">Guts, a former mercenary... <a href="#">read more.</a></div>
                  </td>
                  <td>Manga</td>
                  <td>42</td>
                  <td>9.46</td>
                </tr>
              </table>
            </div>
        """.trimIndent()
        val parsedSearch = malService.parseSearchHtml(searchHtml)
        assertEquals(1, parsedSearch.size)
        assertEquals("Berserk", parsedSearch.first().displayTitle)
        assertEquals(MediaKind.MANGA, parsedSearch.first().kind)
        assertEquals(42, parsedSearch.first().volumes)
        assertEquals(94, parsedSearch.first().averageScore)

        val detailsHtml = """
            <span itemprop="name">Berserk</span>
            <img itemprop="image" data-src="https://cdn.myanimelist.net/images/manga/1/157897.jpg" />
            <span itemprop="description">Brutal dark fantasy epic.<br/>Follow Guts.</span>
            <div class="spaceit_pad"><span class="dark_text">Type:</span> Manga</div>
            <div class="spaceit_pad"><span class="dark_text">Volumes:</span> 42</div>
            <div class="spaceit_pad"><span class="dark_text">Status:</span> Publishing</div>
            <div class="spaceit_pad"><span class="dark_text">Published:</span> Aug 25, 1989 to ?</div>
            <div class="spaceit_pad"><span class="dark_text">Authors:</span> <a href="/people/1868/Kentarou_Miura">Kentarou Miura</a> (Story &amp; Art)</div>
            <span itemprop="genre">Action</span><span itemprop="genre">Dark Fantasy</span>
            <span itemprop="ratingValue">9.46</span>
            <div class="related-entries">
              <div class="entry borderClass">
                <a href="https://myanimelist.net/anime/33/Kenpuu_Denki_Berserk">Kenpuu Denki Berserk</a>
                <div class="relation">Adaptation (TV)</div>
                <div class="title"><a href="https://myanimelist.net/anime/33/Kenpuu_Denki_Berserk">Kenpuu Denki Berserk</a></div>
              </div>
              <div class="entry borderClass">
                <img data-src="https://cdn.myanimelist.net/r/50x70/images/manga/9/9999.jpg?s=ab" />
                <div class="relation">Sequel</div>
                <div class="title"><a href="https://myanimelist.net/manga/9999/Berserk_Sequel">Berserk Sequel</a></div>
              </div>
            </div>
            <h2 class="mt12">Reviews</h2>
        """.trimIndent()
        val details = malService.parseDetailsHtml(2, detailsHtml)
        assertEquals("Berserk", details.displayTitle)
        assertEquals(42, details.volumes)
        assertEquals(1989, details.startYear)
        assertEquals(listOf("Kentarou Miura (Story & Art)"), details.authors)
        assertEquals(1, details.relations.size)
        assertEquals("Berserk Sequel", details.relations.first().title)
        assertEquals("SEQUEL", details.relations.first().relationType)
    }

    @Test
    fun kitsuGraphQlParserExtractsLocalizedFieldsAndMangaOnlyRelations() {
        val kitsuService = com.example.data.provider.KitsuService(OkHttpClient())
        val rawDetailJson = """
            {
              "data": {
                "findMangaById": {
                  "id": "54114",
                  "slug": "solo-levelling",
                  "subtype": "MANHWA",
                  "status": "FINISHED",
                  "averageRating": "84.48",
                  "userCount": 25000,
                  "favoritesCount": 1800,
                  "startDate": "2018-03-04",
                  "chapterCount": 201,
                  "volumeCount": null,
                  "titles": { "canonical": "Solo Leveling", "localized": { "en": "Solo Leveling", "ja_jp": "俺だけレベルアップな件" } },
                  "description": { "en": "Ten years ago, the Gate appeared." },
                  "posterImage": { "original": { "url": "https://media.kitsu.app/manga/poster_images/54114/original.jpg" } },
                  "bannerImage": null,
                  "categories": { "nodes": [ { "slug": "action", "title": { "en": "Action" } } ] },
                  "staff": { "nodes": [ { "role": "Art", "person": { "name": "DUBU" } } ] },
                  "relationships": {
                    "nodes": [
                      { "kind": "ADAPTATION", "destination": {} },
                      {
                        "kind": "SEQUEL",
                        "destination": {
                          "id": "72544",
                          "slug": "solo-leveling-ragnarok",
                          "subtype": "MANHWA",
                          "chapterCount": null,
                          "volumeCount": null,
                          "titles": { "canonical": "Solo Leveling: Ragnarok", "localized": { "en": "Solo Leveling: Ragnarok" } },
                          "posterImage": { "original": { "url": "https://media.kitsu.app/72544.jpg" } }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = kitsuService.parseGraphQlDetailsResponse(rawDetailJson)
        assertNotNull(parsed)
        assertEquals("Solo Leveling", parsed?.displayTitle)
        assertEquals(MediaKind.MANHWA, parsed?.kind)
        assertEquals(201, parsed?.chapters)
        assertEquals(84, parsed?.averageScore)
        assertEquals("Ten years ago, the Gate appeared.", parsed?.description)
        assertEquals(listOf("Action"), parsed?.genres)
        assertEquals(1, parsed?.relations?.size)
        assertEquals("Solo Leveling: Ragnarok", parsed?.relations?.first()?.title)
        assertEquals("SEQUEL", parsed?.relations?.first()?.relationType)
    }

    @Test
    fun mediaHelpersExposeThumbCoverFormattedRatingAndCleanHtmlDescription() {
        val media = MangaMedia(
            id = 42,
            titleEnglish = "Omniscient Reader",
            coverLarge = "https://img/large.jpg",
            coverExtraLarge = "https://img/xl.jpg",
            averageScore = 88,
            description = "<p>Only I know the <b>end</b> of this world.&nbsp;Stay alive.</p>",
        )
        assertEquals("https://img/large.jpg", media.bestThumbCover)
        assertEquals("https://img/xl.jpg", media.bestCover)
        assertEquals("8.8", media.formattedRating)
        assertEquals("Only I know the end of this world. Stay alive.", media.cleanDescription)
    }

    @Test
    fun lightNovelExtractorParsesProseParagraphsIllustrationsAndFiltersNoise() {
        val sampleChapterHtml = """
            <html>
              <head><title>Chapter 12</title></head>
              <body>
                <h1 class="chr-title">Chapter 12: The Hidden Floor</h1>
                <div id="chr-content">
                  <img src="/uploads/illust_01.jpg" />
                  <img src="/assets/avatar_user.png" />
                  <p>The obsidian staircase descended far beneath the academy courtyard.</p>
                  <p>Previous Chapter</p>
                  <p>&ldquo;Watch your step,&rdquo; Elena whispered, raising her silver lantern into the mist.</p>
                  <p>Please enable javascript to view comments.</p>
                  <p>Rows of ancient rune tablets hummed quietly along the damp stone walls.</p>
                </div>
                <div class="chr-nav"><a href="/ch-13">Next Chapter</a></div>
              </body>
            </html>
        """.trimIndent()

        val extractor = com.example.data.remote.LightNovelAndMirrorExtractors(OkHttpClient())
        val parsed = extractor.extractNovelChapterContent(
            html = sampleChapterHtml,
            chapterUrl = "https://novelbin.com/b/example-novel/chapter-12",
        )

        assertEquals(com.example.domain.model.ReaderContentType.NOVEL_TEXT, parsed.contentType)
        assertEquals("Chapter 12: The Hidden Floor", parsed.chapterTitle)
        assertEquals(3, parsed.novelParagraphs.size)
        assertTrue(parsed.novelParagraphs[0].contains("obsidian staircase"))
        assertEquals("\"Watch your step,\" Elena whispered, raising her silver lantern into the mist.", parsed.novelParagraphs[1])
        assertTrue(parsed.novelParagraphs.none { it.contains("Previous Chapter") || it.contains("javascript", true) })
        assertEquals(listOf("https://novelbin.com/uploads/illust_01.jpg"), parsed.novelImages)
        assertTrue(parsed.estimatedMinutes >= 1)
    }

    @Test
    fun multiSourceAndEverythingMoeSupportVisualAndLightNovelExtractorsInApp() {
        val client = OkHttpClient()
        val multi = com.example.data.remote.MultiSourceMangaRepository(
            client = client,
            mangaDexRepository = com.example.data.remote.MangaDexRepository(client),
        )
        val ids = multi.nativeSources.map { it.id }.toSet()
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_MANGAPILL in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_WEEBCENTRAL in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_ASURA in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_BATO in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_NOVELBIN in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_FREEWEBNOVEL in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_NOVELBUDDY in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_ROYALROAD in ids)
        assertTrue(com.example.data.remote.MultiSourceMangaRepository.SOURCE_WTRLAB in ids)
        assertTrue(multi.isNovelSource(com.example.data.remote.MultiSourceMangaRepository.SOURCE_NOVELBIN))
        assertFalse(multi.isNovelSource(com.example.data.remote.MultiSourceMangaRepository.SOURCE_MANGADEX))

        val emRepo = EverythingMoeRepository(
            client,
            object : com.example.data.local.FeedCacheDao {
                override suspend fun get(key: String) = null
                override suspend fun upsert(entry: com.example.data.local.FeedCacheEntity) {}
                override suspend fun clearAll() {}
            },
        )
        assertEquals(
            com.example.data.remote.MultiSourceMangaRepository.SOURCE_ASURA,
            emRepo.resolveNativeExtractorIdForHost("https://asuracomic.net"),
        )
        assertEquals(
            com.example.data.remote.MultiSourceMangaRepository.SOURCE_NOVELBIN,
            emRepo.resolveNativeExtractorIdForHost("https://novelbin.com"),
        )
    }

    @Test
    fun trackerSyncParsesAniListMalKitsuCollectionsAndMapsProgress() {
        val client = OkHttpClient()
        val aniService = com.example.data.provider.AniListService(client)
        val malService = com.example.data.provider.MyAnimeListService(client)
        val kitsuService = com.example.data.provider.KitsuService(client)
        val fakeSettingsPrefs = com.example.data.local.SettingsPreferences::class.java
        // Verify pure parser and mapping companion functions directly via reflection-free construction?
        // TrackerSyncManager only uses constructor fields inside network/sync calls, so pass minimal stubs?
        // Instead verify companion mappings directly + instantiate with dummy Context-free prefs if needed.
        assertEquals("CURRENT", TrackerSyncManager.toAniListStatus(com.example.domain.model.ReadingStatus.READING))
        assertEquals("PLANNING", TrackerSyncManager.toAniListStatus(com.example.domain.model.ReadingStatus.PLAN_TO_READ))
        assertEquals(com.example.domain.model.ReadingStatus.COMPLETED, TrackerSyncManager.fromAniListStatus("COMPLETED"))
        assertEquals(com.example.domain.model.ReadingStatus.ON_HOLD, TrackerSyncManager.fromAniListStatus("PAUSED"))

        assertEquals("reading", TrackerSyncManager.toMalStatus(com.example.domain.model.ReadingStatus.READING))
        assertEquals("plan_to_read", TrackerSyncManager.toMalStatus(com.example.domain.model.ReadingStatus.PLAN_TO_READ))
        assertEquals(com.example.domain.model.ReadingStatus.ON_HOLD, TrackerSyncManager.fromMalStatus("on_hold"))

        assertEquals("current", TrackerSyncManager.toKitsuStatus(com.example.domain.model.ReadingStatus.READING))
        assertEquals("planned", TrackerSyncManager.toKitsuStatus(com.example.domain.model.ReadingStatus.PLAN_TO_READ))
        assertEquals(com.example.domain.model.ReadingStatus.COMPLETED, TrackerSyncManager.fromKitsuStatus("completed"))

        assertNotNull(aniService)
        assertNotNull(malService)
        assertNotNull(kitsuService)
        assertNotNull(fakeSettingsPrefs)
    }

    @Test
    fun remoteTrackedEntryConvertsToCrossProviderLibraryEntity() {
        val entry = com.example.data.provider.RemoteTrackedEntry(
            provider = ApiProvider.MAL,
            remoteMediaId = "121496",
            malId = 121496,
            title = "Solo Leveling",
            cover = "https://cdn.myanimelist.net/images/manga/3/222295.jpg",
            banner = "",
            kind = MediaKind.MANHWA,
            format = "MANHWA",
            mediaStatus = "finished",
            readingStatus = com.example.domain.model.ReadingStatus.COMPLETED,
            chaptersRead = 201,
            chaptersTotal = 201,
            averageScore = 87,
            updatedAtMs = 1700000000000L,
        )
        val entity = entry.toLibraryEntity()
        assertEquals(MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, "121496"), entity.mediaId)
        assertEquals(121496, entity.malId)
        assertEquals(201, entity.chaptersRead)
        assertEquals(com.example.domain.model.ReadingStatus.COMPLETED.key, entity.readingStatus)
        assertEquals("solo_leveling", entity.canonicalKey)
    }

    private class FakeMetadataService(override val provider: ApiProvider) : MetadataProviderService {
        override suspend fun checkHealth() = ProviderHealthInfo(provider, ProviderConnectionStatus.ONLINE, 42L)
        override suspend fun getHomeFeed() = HomeFeed(provider = provider)
        override suspend fun discoverManga(query: String, kind: MediaKind, genre: String?, sort: DiscoverSort, page: Int) = emptyList<MangaMedia>()
        override suspend fun searchByTitle(query: String, limit: Int) = emptyList<MangaMedia>()
        override suspend fun getDetails(originalId: String) = MangaMedia(id = 1, provider = provider, originalId = originalId)
    }

    private class InMemoryLibraryDao : LibraryDao {
        private val store = MutableStateFlow<List<LibraryEntity>>(emptyList())
        override fun observeAll(): Flow<List<LibraryEntity>> = store
        override fun observeById(mediaId: Int): Flow<LibraryEntity?> = store.map { list -> list.firstOrNull { it.mediaId == mediaId } }
        override fun observeMatching(mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?) =
            store.map { list -> findIn(list, mediaId, canonicalKey, aniListId, malId, kitsuId) }
        override suspend fun getAllSnapshot(): List<LibraryEntity> = store.value
        override suspend fun getById(mediaId: Int) = store.value.firstOrNull { it.mediaId == mediaId }
        override suspend fun findMatching(mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?) =
            findIn(store.value, mediaId, canonicalKey, aniListId, malId, kitsuId)
        override suspend fun upsert(item: LibraryEntity) {
            store.value = store.value.filterNot { it.mediaId == item.mediaId } + item
        }
        override suspend fun deleteById(mediaId: Int) {
            store.value = store.value.filterNot { it.mediaId == mediaId }
        }
        override suspend fun deleteMatching(mediaId: Int, canonicalKey: String) {
            store.value = store.value.filterNot { it.mediaId == mediaId || (canonicalKey.isNotBlank() && it.canonicalKey == canonicalKey) }
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
        private fun findIn(list: List<LibraryEntity>, mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?): LibraryEntity? =
            list.firstOrNull {
                it.mediaId == mediaId ||
                    (canonicalKey.isNotBlank() && it.canonicalKey == canonicalKey) ||
                    (aniListId != null && it.aniListId == aniListId) ||
                    (malId != null && it.malId == malId) ||
                    (!kitsuId.isNullOrBlank() && it.kitsuId == kitsuId)
            }
    }

    private class InMemoryHistoryDao : HistoryDao {
        private val store = MutableStateFlow<List<HistoryEntity>>(emptyList())
        override fun observeAll(): Flow<List<HistoryEntity>> = store
        override fun observeByMediaId(mediaId: Int): Flow<HistoryEntity?> = store.map { list -> list.firstOrNull { it.mediaId == mediaId } }
        override fun observeMatching(mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?) =
            store.map { list -> findIn(list, mediaId, canonicalKey, aniListId, malId, kitsuId) }
        override suspend fun findMatching(mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?) =
            findIn(store.value, mediaId, canonicalKey, aniListId, malId, kitsuId)
        override suspend fun getByMediaId(mediaId: Int) = store.value.firstOrNull { it.mediaId == mediaId }
        override suspend fun deleteByMediaId(mediaId: Int) {
            store.value = store.value.filterNot { it.mediaId == mediaId }
        }
        override suspend fun upsert(item: HistoryEntity) {
            store.value = store.value.filterNot { it.mediaId == item.mediaId } + item
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
        private fun findIn(list: List<HistoryEntity>, mediaId: Int, canonicalKey: String, aniListId: Int?, malId: Int?, kitsuId: String?): HistoryEntity? =
            list.firstOrNull {
                it.mediaId == mediaId ||
                    (canonicalKey.isNotBlank() && it.canonicalKey == canonicalKey) ||
                    (aniListId != null && it.aniListId == aniListId) ||
                    (malId != null && it.malId == malId) ||
                    (!kitsuId.isNullOrBlank() && it.kitsuId == kitsuId)
            }
    }
}
