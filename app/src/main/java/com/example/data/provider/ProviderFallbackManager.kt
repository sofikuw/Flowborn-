package com.example.data.provider

import com.example.domain.model.ApiProvider
import com.example.domain.model.ProviderException

data class FallbackExecutionResult<T>(
    val value: T,
    val usedProvider: ApiProvider,
    val failedPrimary: ApiProvider? = null,
)

class ProviderFallbackManager(
    private val healthMonitor: ProviderHealthMonitor,
) {
    fun orderedFallbackChain(primary: ApiProvider): List<ApiProvider> {
        val standardOrder = listOf(ApiProvider.ANILIST, ApiProvider.MAL, ApiProvider.KITSU)
        return listOf(primary) + standardOrder.filter { it != primary }
    }

    fun shouldTriggerFallback(error: Throwable): Boolean = when (error) {
        is ProviderException.AuthFailure -> false
        is ProviderException.InvalidRequestFailure -> false
        is ProviderException.NetworkFailure,
        is ProviderException.ServerFailure,
        is ProviderException.RateLimitFailure -> true
        is java.io.IOException -> true
        else -> true
    }

    suspend fun <T> executeWithFallback(
        primary: ApiProvider,
        autoFallbackEnabled: Boolean,
        operation: suspend (ApiProvider) -> T,
    ): FallbackExecutionResult<T> {
        val tried = mutableSetOf<ApiProvider>()
        val candidates = if (autoFallbackEnabled) orderedFallbackChain(primary) else listOf(primary)
        var primaryError: Throwable? = null

        for (candidate in candidates) {
            if (!tried.add(candidate)) continue // Prevent fallback loops
            val started = System.currentTimeMillis()
            val attempt = runCatching { operation(candidate) }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)

            if (attempt.isSuccess) {
                healthMonitor.recordSuccess(candidate, elapsed)
                val failedFrom = if (candidate != primary && primaryError != null) primary else null
                return FallbackExecutionResult(
                    value = attempt.getOrThrow(),
                    usedProvider = candidate,
                    failedPrimary = failedFrom,
                )
            }

            val err = attempt.exceptionOrNull()!!
            healthMonitor.recordFailure(candidate, err)
            if (candidate == primary) {
                primaryError = err
            }
            if (!shouldTriggerFallback(err)) {
                // Auth errors and invalid requests must NOT trigger automatic provider failover
                throw err
            }
        }

        throw primaryError ?: ProviderException.NetworkFailure("All metadata providers are currently unavailable")
    }
}
