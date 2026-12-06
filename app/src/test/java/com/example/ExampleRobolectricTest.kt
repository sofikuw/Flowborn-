package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.FlowbornDatabase
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.provider.AniListService
import com.example.data.provider.KitsuService
import com.example.data.provider.MyAnimeListService
import com.example.data.provider.ProviderSettingsManager
import com.example.data.provider.TrackerSyncManager
import com.example.domain.model.ApiProvider
import com.example.domain.model.MediaKind
import com.example.domain.model.ReadingStatus
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Flowborn", appName)
    }

    @Test
    fun `tracker sync manager parses AniList MAL and Kitsu user lists cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = OkHttpClient()
        val db = FlowbornDatabase.build(context)
        val settingsPrefs = SettingsPreferences(context)
        val settingsManager = ProviderSettingsManager(context, settingsPrefs, client)
        val libraryRepo = LibraryRepository(db.libraryDao(), db.historyDao())
        val syncManager = TrackerSyncManager(
            httpClient = client,
            settingsManager = settingsManager,
            settingsPreferences = settingsPrefs,
            libraryRepository = libraryRepo,
            aniListService = AniListService(client),
            malService = MyAnimeListService(client),
            kitsuService = KitsuService(client),
        )

        val alJson = """
            {
              "data": {
                "MediaListCollection": {
                  "lists": [{
                    "entries": [{
                      "id": 991,
                      "status": "CURRENT",
                      "progress": 45,
                      "updatedAt": 1700000000,
                      "media": {
                        "id": 105398,
                        "idMal": 121496,
                        "format": "MANGA",
                        "countryOfOrigin": "KR",
                        "status": "FINISHED",
                        "chapters": 201,
                        "averageScore": 86,
                        "title": { "romaji": "Solo Leveling", "english": "Solo Leveling" },
                        "coverImage": { "large": "https://img/l.jpg" }
                      }
                    }]
                  }]
                }
              }
            }
        """.trimIndent()
        val alParsed = syncManager.parseAniListCollectionJson(alJson)
        assertEquals(1, alParsed.size)
        assertEquals(ApiProvider.ANILIST, alParsed[0].provider)
        assertEquals(ReadingStatus.READING, alParsed[0].readingStatus)
        assertEquals(45, alParsed[0].chaptersRead)
        assertEquals(MediaKind.MANHWA, alParsed[0].kind)

        val malJson = """
            {
              "data": [{
                "node": {
                  "id": 2,
                  "title": "Berserk",
                  "main_picture": { "large": "https://cdn.myanimelist.net/images/manga/1/157897.jpg" },
                  "media_type": "manga",
                  "num_chapters": 376,
                  "mean": 9.46,
                  "status": "currently_publishing"
                },
                "list_status": {
                  "status": "reading",
                  "num_chapters_read": 120,
                  "updated_at": "2024-05-01T10:00:00Z"
                }
              }]
            }
        """.trimIndent()
        val malParsed = syncManager.parseMalListJson(malJson)
        assertEquals(1, malParsed.size)
        assertEquals("Berserk", malParsed[0].title)
        assertEquals(120, malParsed[0].chaptersRead)
        assertEquals(ReadingStatus.READING, malParsed[0].readingStatus)

        val kitsuJson = """
            {
              "data": [{
                "id": "555",
                "attributes": { "status": "completed", "progress": 18, "updatedAt": "2024-06-01T00:00:00.000Z" },
                "relationships": { "manga": { "data": { "type": "manga", "id": "41928" } } }
              }],
              "included": [{
                "id": "41928",
                "type": "manga",
                "attributes": {
                  "canonicalTitle": "Omniscient Reader",
                  "subtype": "novel",
                  "chapterCount": 551,
                  "averageRating": "88.0",
                  "posterImage": { "large": "https://media.kitsu.app/41928.jpg" }
                }
              }]
            }
        """.trimIndent()
        val kitsuParsed = syncManager.parseKitsuListJson(kitsuJson)
        assertEquals(1, kitsuParsed.size)
        assertEquals(MediaKind.LIGHT_NOVEL, kitsuParsed[0].kind)
        assertEquals(ReadingStatus.COMPLETED, kitsuParsed[0].readingStatus)
        assertEquals(18, kitsuParsed[0].chaptersRead)
    }
}
