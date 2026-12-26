package io.github.aacero.strata.data.network

import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.model.StrataSnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

interface FleetDataSource {
    suspend fun pollAll(): List<StrataSnapshot>
}

/**
 * Concurrently polls all configured inference servers, keeping per-node poller history intact.
 */
class FleetPoller(
    private val servers: List<ServerConfig>,
    private val tokens: Map<String, Pair<String?, String?>> = emptyMap(),
    private val jobsTokens: Map<String, String?> = emptyMap(),
) : FleetDataSource {
    private val sharedClient = ServerPoller.defaultHttpClient(2500L)
    private val sharedAgentClient = ServerPoller.defaultHttpClient(1500L)
    private val sharedJobsClient = ServerPoller.defaultHttpClient(1500L)

    private val pollers: List<ServerPoller> = servers.map { cfg ->
        val (apiKey, agentToken) = tokens[cfg.id] ?: (null to null)
        val jobsToken = jobsTokens[cfg.id]
        ServerPoller(
            config = cfg,
            apiKey = apiKey,
            gpuAgentToken = agentToken,
            jobsToken = jobsToken,
            httpClient = sharedClient,
            agentHttpClient = sharedAgentClient,
            jobsHttpClient = sharedJobsClient,
        )
    }

    override suspend fun pollAll(): List<StrataSnapshot> = supervisorScope {
        pollers.map { poller ->
            async { poller.poll() }
        }.awaitAll()
    }
}
