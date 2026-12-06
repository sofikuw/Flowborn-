package com.example.data.provider

import com.example.domain.model.ApiProvider
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ProviderHealthMonitor(
    private val services: Map<ApiProvider, MetadataProviderService>,
) {
    private val _healthMap = MutableStateFlow(
        ApiProvider.entries.associateWith { provider ->
            ProviderHealthInfo(
                provider = provider,
                status = ProviderConnectionStatus.ONLINE,
                latencyMs = null,
                lastConnectedMs = null,
                lastCheckedMs = null,
            )
        }
    )
    val healthMap: StateFlow<Map<ApiProvider, ProviderHealthInfo>> = _healthMap.asStateFlow()

    suspend fun testConnection(provider: ApiProvider): ProviderHealthInfo {
        val service = services[provider] ?: return ProviderHealthInfo(
            provider = provider,
            status = ProviderConnectionStatus.OFFLINE,
            lastError = "Service unavailable",
        )
        val previous = _healthMap.value[provider]
        val probed = service.checkHealth()
        val merged = probed.copy(
            lastConnectedMs = probed.lastConnectedMs ?: previous?.lastConnectedMs,
        )
        _healthMap.update { it + (provider to merged) }
        return merged
    }

    suspend fun refreshAll(): Map<ApiProvider, ProviderHealthInfo> = coroutineScope {
        ApiProvider.entries.map { provider ->
            async { testConnection(provider) }
        }.awaitAll()
        _healthMap.value
    }

    fun recordSuccess(provider: ApiProvider, latencyMs: Long) {
        val now = System.currentTimeMillis()
        _healthMap.update { current ->
            current + (provider to ProviderHealthInfo(
                provider = provider,
                status = if (latencyMs >= 1800L) ProviderConnectionStatus.SLOW else ProviderConnectionStatus.ONLINE,
                latencyMs = latencyMs,
                lastConnectedMs = now,
                lastCheckedMs = now,
                lastError = null,
            ))
        }
    }

    fun recordFailure(provider: ApiProvider, error: Throwable) {
        if (error is ProviderException.InvalidRequestFailure || error is ProviderException.AuthFailure) {
            return
        }
        val now = System.currentTimeMillis()
        _healthMap.update { current ->
            val prev = current[provider]
            current + (provider to ProviderHealthInfo(
                provider = provider,
                status = ProviderConnectionStatus.OFFLINE,
                latencyMs = null,
                lastConnectedMs = prev?.lastConnectedMs,
                lastCheckedMs = now,
                lastError = error.message ?: "Connection failed",
            ))
        }
    }
}
