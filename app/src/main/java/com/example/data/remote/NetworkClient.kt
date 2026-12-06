package com.example.data.remote

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

object NetworkClient {

    const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        explicitNulls = false
    }

    const val APP_API_USER_AGENT = "Flowborn/1.0 (Android)"

    fun createOkHttpClient(context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "http_cache")
        val cache = Cache(cacheDir, 45L * 1024L * 1024L)
        return OkHttpClient.Builder()
            .cache(cache)
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val original = chain.request()
                if (original.header("User-Agent") != null) {
                    chain.proceed(original)
                } else {
                    val host = original.url.host.lowercase()
                    val ua = if (host.contains("api.mangadex.org")) APP_API_USER_AGENT else BROWSER_USER_AGENT
                    val req = original.newBuilder()
                        .header("User-Agent", ua)
                        .build()
                    chain.proceed(req)
                }
            }
            .build()
    }

    fun createImageOkHttpClient(context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "coil_http_cache")
        val cache = Cache(cacheDir, 90L * 1024L * 1024L)
        return OkHttpClient.Builder()
            .cache(cache)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = runCatching { URI(original.url.toString()).host.orEmpty().lowercase() }.getOrDefault("")
                val referer = when {
                    host.contains("mangadex") -> "https://mangadex.org/"
                    host.contains("myanimelist") -> "https://myanimelist.net/"
                    host.contains("kitsu") -> "https://kitsu.app/"
                    host.contains("weebcentral") || host.contains("planeptune") || host.contains("lowee") ->
                        "https://weebcentral.com/"
                    host.contains("mangapill") || host.contains("readdetectiveconan") -> "https://mangapill.com/"
                    host.contains("mangakatana") -> "https://mangakatana.com/"
                    host.contains("manhwatop") -> "https://manhwatop.com/"
                    host.contains("dynasty") -> "https://dynasty-scans.com/"
                    host.contains("asura") -> "https://asuracomic.net/"
                    host.contains("bato") || host.contains("mbwww") || host.contains("kuku") -> "https://bato.to/"
                    host.contains("mangafire") || host.contains("mfcdn") -> "https://mangafire.to/"
                    host.contains("novelbin") -> "https://novelbin.com/"
                    host.contains("freewebnovel") -> "https://freewebnovel.com/"
                    host.contains("novelbuddy") -> "https://novelbuddy.com/"
                    host.contains("royalroad") -> "https://www.royalroad.com/"
                    host.contains("wtr-lab") -> "https://wtr-lab.com/"
                    else -> null
                }
                val builder = original.newBuilder()
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (referer != null) {
                    builder.header("Referer", referer)
                }
                chain.proceed(builder.build())
            }
            .build()
    }
}

suspend fun OkHttpClient.executeWithRetry(
    request: Request,
    maxAttempts: Int = 3,
): String {
    var lastError: Throwable? = null
    for (attempt in 0 until maxAttempts) {
        try {
            val response: Response = newCall(request).execute()
            response.use { res ->
                val body = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    return body
                }
                if (res.code == 429 || res.code in 500..599) {
                    val retryAfterSec = res.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 2L)
                    val waitMs = retryAfterSec?.times(1000L) ?: (250L * (attempt + 1))
                    lastError = IOException("HTTP ${res.code}")
                    if (attempt < maxAttempts - 1) {
                        delay(waitMs)
                    }
                } else {
                    throw IOException("HTTP ${res.code}: ${body.take(160)}")
                }
            }
        } catch (e: IOException) {
            lastError = e
            if (attempt < maxAttempts - 1) {
                delay(220L * (attempt + 1))
            }
        }
    }
    throw lastError ?: IOException("Network request failed")
}
