package io.github.aacero.strata

import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.model.doubleVal
import io.github.aacero.strata.data.model.intVal
import io.github.aacero.strata.data.network.ServerPoller
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ServerPollerTest {
    private lateinit var server: MockWebServer
    private lateinit var agent: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        agent = MockWebServer()
        server.start()
        agent.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        agent.shutdown()
    }

    @Test
    fun autoDetectsStrataSeedsHistoryMergesGpuAgentAndSendsBearerToken() = runTest {
        var authHeader: String? = null
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                authHeader = request.getHeader("Authorization")
                return when (request.path) {
                    "/v1/telemetry" -> MockResponse().setBody(
                        """{"work":{"requests":[{"id":"r1","state":"admitted","prompt_tokens":1000,"generated":50}]},"activity":{"events":[{"seq":1,"at":100,"request_id":"r1","event":"admitted"}]}}"""
                    )
                    "/metrics" -> MockResponse().setBody(
                        """{"engine":{"model":"Qwen3-Test","version":"0.9.4"},"live":{"state":"generating","phase":"thinking","tok_s":72.5},"totals":{"requests":10,"output_tokens":5000},"hardware":{},"history":{"tok_s":[60.0,65.0,70.0]}}"""
                    )
                    "/status" -> MockResponse().setBody("""{"busy":true,"phase":"thinking","tail":"hello"}""")
                    "/v1/status" -> MockResponse().setBody("""{"model":"Qwen3-Test","uptime_s":120}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        agent.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/gpu" -> MockResponse().setBody(
                    """{"available":true,"card":"card1","gtt_used_bytes":53687091200,"gtt_total_bytes":107374182400,"gpu_busy_pct":88.0,"temp_c":68.5,"power_w":110.0,"cpu_pct":22.0,"ram_used_bytes":60000000000,"ram_total_bytes":128000000000}"""
                )
                "/health" -> MockResponse().setBody("""{"status":"ok"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val poller = ServerPoller(
            config = ServerConfig(
                name = "strix-test",
                url = server.url("").toString().trimEnd('/'),
                backend = BackendType.AUTO,
                gpuAgentUrl = agent.url("").toString().trimEnd('/'),
            ),
            apiKey = "secret-tok",
        )
        val snap = poller.poll()
        assertTrue(snap.connected)
        assertEquals(BackendType.STRATA, snap.backend)
        assertEquals("Qwen3-Test", snap.modelName)
        assertEquals("gpu-agent", snap.gpuSource)
        assertEquals("Bearer secret-tok", authHeader)
        assertEquals(4, snap.histTokS.size) // 3 seeded + 1 live
        assertEquals(72.5f, snap.histTokS.last(), 0.01f)
        assertEquals(22.0, snap.hardware.doubleVal("cpu")!!, 0.01)
        assertEquals(1, snap.events.size)
        assertEquals(1, snap.activeRequests.size)
    }

    @Test
    fun pollsLlamaCppSynthesizesCompletionAndCachesProps() = runTest {
        val propsHits = AtomicInteger(0)
        val slotBusy = AtomicInteger(1)
        var monoMs = 1_000L

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/props" -> {
                    propsHits.incrementAndGet()
                    MockResponse().setBody(
                        """{"model_alias":"Llama-Test","total_slots":2,"default_generation_settings":{"n_ctx":8192}}"""
                    )
                }
                "/slots" -> {
                    val busy = slotBusy.get() == 1
                    val decoded = if (monoMs > 1_000L) 60 else 10
                    MockResponse().setBody(
                        """[{"id":0,"n_ctx":8192,"is_processing":$busy,"id_task":7,"n_prompt_tokens_processed":200,"n_prompt_tokens_cache":100,"next_token":[{"n_decoded":$decoded,"n_remain":-1}]}]"""
                    )
                }
                "/v1/models" -> MockResponse().setBody("""{"data":[{"id":"Llama-Test"}]}""")
                "/metrics" -> MockResponse().setBody(
                    """
                    llamacpp:spec_decode_num_draft_tokens_total 100
                    llamacpp:spec_decode_num_accepted_tokens_total 75
                    """.trimIndent()
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val poller = ServerPoller(
            config = ServerConfig(
                name = "llama-test",
                url = server.url("").toString().trimEnd('/'),
                backend = BackendType.AUTO,
            ),
            monoClockMs = { monoMs },
        )

        val s1 = poller.poll()
        assertTrue(s1.connected)
        assertEquals(BackendType.LLAMACPP, s1.backend)
        assertTrue(s1.hasCap("speculation"))
        assertEquals(1, s1.activeRequests.size)

        // Second poll with delta tokens computes live tok/s
        monoMs = 2_000L
        val s2 = poller.poll()
        assertEquals(50.0, s2.live.doubleVal("tok_s")!!, 0.1)

        // Third poll slot becomes idle -> synthesizes CompletedRequest
        slotBusy.set(0)
        monoMs = 3_000L
        val s3 = poller.poll()
        assertEquals(0, s3.activeRequests.size)
        assertEquals(1, s3.completedRequests.size)
        assertEquals("s0:7", s3.completedRequests.first().id)
        assertEquals(60, s3.completedRequests.first().outputTokens)

        // /props hit once during auto-detect + once for cache fill (not re-fetched on polls 2 & 3)
        assertTrue("Expected /props caching, got ${propsHits.get()} hits", propsHits.get() <= 2)
    }

    @Test
    fun detectsVllmAndSglangMetrics() = runTest {
        var monoMs = 10_000L
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/metrics" -> MockResponse().setBody(
                    """
                    vllm:num_requests_running 2
                    vllm:num_requests_waiting 1
                    vllm:gpu_cache_usage_perc 0.65
                    vllm:generation_tokens_total ${if (monoMs == 10_000L) 100 else 180}
                    vllm:prompt_tokens_total 500
                    """.trimIndent()
                )
                "/v1/models" -> MockResponse().setBody("""{"data":[{"id":"Mixtral-vLLM","max_model_len":32768}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val poller = ServerPoller(
            config = ServerConfig(name = "vllm", url = server.url("").toString().trimEnd('/')),
            monoClockMs = { monoMs },
        )
        val first = poller.poll()
        assertEquals(BackendType.VLLM, first.backend)
        assertEquals(65.0, first.conversationCache.doubleVal("kv_cache_pct")!!, 0.1)
        assertEquals(2, first.engine.intVal("active_slots"))

        monoMs = 12_000L
        val second = poller.poll()
        assertEquals(40.0, second.live.doubleVal("tok_s")!!, 0.1)
    }

    @Test
    fun detectsOllamaAndReportsOfflineCleanly() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/ps" -> MockResponse().setBody(
                    """{"models":[{"name":"llama3:8b","size":5000000000,"size_vram":4000000000,"context_length":8192,"details":{"quantization_level":"Q4_K_M"}}]}"""
                )
                "/api/version" -> MockResponse().setBody("""{"version":"0.6.0"}""")
                "/api/tags" -> MockResponse().setBody("""{"models":[{"name":"llama3:8b"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val poller = ServerPoller(
            config = ServerConfig(name = "ollama", url = server.url("").toString().trimEnd('/')),
        )
        val snap = poller.poll()
        assertTrue(snap.connected)
        assertEquals(BackendType.OLLAMA, snap.backend)
        assertEquals("llama3:8b", snap.modelName)
        assertEquals("ready", snap.live["state"])
        assertFalse(snap.isBusy)

        // Force disconnect
        server.shutdown()
        val offline = poller.poll()
        assertFalse(offline.connected)
    }

    @Test
    fun fetchesExplicitJobsProxyWithBearerToken() = runTest {
        val proxyServer = MockWebServer()
        proxyServer.start()
        try {
            var proxyAuth: String? = null
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/props" -> MockResponse().setBody("""{"model_alias":"Llama-Proxy","total_slots":2}""")
                    "/slots" -> MockResponse().setBody("[]")
                    "/v1/models" -> MockResponse().setBody("""{"data":[{"id":"Llama-Proxy"}]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
            proxyServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    proxyAuth = request.getHeader("Authorization")
                    return when (request.path) {
                        "/_strata/jobs" -> MockResponse().setBody(
                            """
                            {
                              "service": "strata-job-proxy",
                              "active": [
                                {
                                  "id": "job-act-1",
                                  "state": "running",
                                  "method": "POST",
                                  "path": "/v1/chat/completions",
                                  "started_at": 1000.0,
                                  "client_ip": "100.64.0.10",
                                  "client_host": "workstation",
                                  "client_user": "alice@example.com",
                                  "user_agent": "opencode/1.2.0 extra",
                                  "model": "Llama-Proxy",
                                  "stream": true,
                                  "prompt_preview": "Explain KV cache reuse"
                                }
                              ],
                              "recent": [
                                {
                                  "id": "job-done-1",
                                  "state": "done",
                                  "method": "POST",
                                  "path": "/v1/chat/completions",
                                  "started_at": 900.0,
                                  "finished_at": 910.0,
                                  "duration_s": 10.0,
                                  "first_byte_s": 0.45,
                                  "client_ip": "100.64.0.11",
                                  "status_code": 200,
                                  "finish_reason": "stop",
                                  "prompt_tokens": 1000,
                                  "reused_tokens": 750,
                                  "output_tokens": 250,
                                  "decode_tok_s": 42.5,
                                  "bytes_in": 4096,
                                  "bytes_out": 8192
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val poller = ServerPoller(
                config = ServerConfig(
                    name = "proxied-llama",
                    url = server.url("").toString().trimEnd('/'),
                    backend = BackendType.LLAMACPP,
                    jobsUrl = proxyServer.url("").toString().trimEnd('/'),
                ),
                jobsToken = "jobs-secret",
            )

            val snap = poller.poll()
            assertTrue(snap.connected)
            assertTrue(snap.hasCap("jobs"))
            assertEquals("Bearer jobs-secret", proxyAuth)
            assertEquals(2, snap.jobs.size)

            val active = snap.jobs[0]
            assertEquals("job-act-1", active.id)
            assertEquals("workstation", active.clientLabel)
            assertEquals("opencode/1.2.0", active.shortUa)
            assertEquals("Explain KV cache reuse", active.promptPreview)
            assertTrue(active.stream)

            val done = snap.jobs[1]
            assertEquals("job-done-1", done.id)
            assertEquals("100.64.0.11", done.clientLabel)
            assertEquals(75.0, done.reusePct!!, 0.01)
            assertEquals(4096L, done.bytesIn)
            assertEquals(8192L, done.bytesOut)

            val check = poller.testConnection()
            assertTrue(check.ok)
            assertEquals("job-proxy OK", check.jobsProxyStatus)
        } finally {
            proxyServer.shutdown()
        }
    }

    @Test
    fun autoDetectsJobsAndBacksOffOnNonProxiedBackend() = runTest {
        val jobsHits = AtomicInteger(0)
        var monoMs = 1_000L

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/ps" -> MockResponse().setBody("""{"models":[]}""")
                "/api/version" -> MockResponse().setBody("""{"version":"0.6.0"}""")
                "/api/tags" -> MockResponse().setBody("""{"models":[]}""")
                "/_strata/jobs" -> {
                    jobsHits.incrementAndGet()
                    if (monoMs < 70_000L) {
                        MockResponse().setResponseCode(404)
                    } else {
                        MockResponse().setBody("""{"service":"strata-job-proxy","active":[],"recent":[{"id":"j1","state":"done","started_at":10.0}]}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val poller = ServerPoller(
            config = ServerConfig(
                name = "ollama-auto",
                url = server.url("").toString().trimEnd('/'),
                backend = BackendType.OLLAMA,
            ),
            monoClockMs = { monoMs },
        )

        val s1 = poller.poll()
        assertFalse(s1.hasCap("jobs"))
        assertEquals(1, jobsHits.get())

        // Within 60s backoff: does not re-probe /_strata/jobs
        monoMs = 30_000L
        val s2 = poller.poll()
        assertFalse(s2.hasCap("jobs"))
        assertEquals(1, jobsHits.get())
        assertNull(poller.testConnection().jobsProxyStatus)

        // Past 60s backoff: re-probes and detects proxy
        monoMs = 70_000L
        val s3 = poller.poll()
        assertTrue(s3.hasCap("jobs"))
        assertEquals(1, s3.jobs.size)
        assertEquals("j1", s3.jobs[0].id)
    }
}
