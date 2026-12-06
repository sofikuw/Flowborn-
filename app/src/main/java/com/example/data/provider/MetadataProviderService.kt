package com.example.data.provider

import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

interface MetadataProviderService {
    val provider: ApiProvider
    suspend fun checkHealth(): ProviderHealthInfo
    suspend fun getHomeFeed(): HomeFeed
    suspend fun discoverManga(
        query: String,
        kind: MediaKind,
        genre: String?,
        sort: DiscoverSort,
        page: Int,
    ): List<MangaMedia>
    suspend fun getDetails(originalId: String): MangaMedia
    suspend fun searchByTitle(query: String, limit: Int = 8): List<MangaMedia>
}

object ProviderHttpHelper {
    suspend fun executeProviderRequest(
        client: OkHttpClient,
        request: Request,
        maxRetries: Int = 2,
    ): Pair<String, Long> {
        var lastException: ProviderException? = null
        for (attempt in 0..maxRetries) {
            val start = System.currentTimeMillis()
            try {
                client.newCall(request).execute().use { res ->
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val body = res.body?.string().orEmpty()
                    if (res.isSuccessful) {
                        return body to latency
                    }
                    when (res.code) {
                        401, 403 -> throw ProviderException.AuthFailure(
                            code = res.code,
                            message = "Authentication required or rejected (HTTP ${res.code})",
                        )
                        400, 404, 422 -> throw ProviderException.InvalidRequestFailure(
                            code = res.code,
                            message = "Invalid request or item not found (HTTP ${res.code})",
                        )
                        429 -> {
                            val retryAfter = res.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 5L) ?: 2L
                            lastException = ProviderException.RateLimitFailure(
                                retryAfterSec = retryAfter,
                                message = "Rate limited by provider (HTTP 429)",
                            )
                            if (attempt < maxRetries) {
                                delay(retryAfter * 1000L)
                            }
                        }
                        in 500..599 -> {
                            lastException = ProviderException.ServerFailure(
                                code = res.code,
                                message = "Provider server error (HTTP ${res.code})",
                            )
                            if (attempt < maxRetries) {
                                delay(450L * (attempt + 1))
                            }
                        }
                        else -> throw ProviderException.ServerFailure(
                            code = res.code,
                            message = "Unexpected HTTP ${res.code}",
                        )
                    }
                }
            } catch (pe: ProviderException) {
                if (pe is ProviderException.AuthFailure || pe is ProviderException.InvalidRequestFailure) {
                    throw pe
                }
                lastException = pe
            } catch (io: IOException) {
                lastException = ProviderException.NetworkFailure(
                    message = io.message ?: "Network unreachable",
                    cause = io,
                )
                if (attempt < maxRetries) {
                    delay(400L * (attempt + 1))
                }
            }
        }
        throw lastException ?: ProviderException.NetworkFailure("Provider request failed")
    }
}
