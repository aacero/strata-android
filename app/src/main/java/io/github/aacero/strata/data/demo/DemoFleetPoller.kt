package io.github.aacero.strata.data.demo

import io.github.aacero.strata.data.model.ActiveRequest
import io.github.aacero.strata.data.model.ActivityEvent
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.CompletedRequest
import io.github.aacero.strata.data.model.JobRecord
import io.github.aacero.strata.data.model.STRATA_DEFAULT_CAPS
import io.github.aacero.strata.data.model.ServerConfig
import io.github.aacero.strata.data.model.SlotInfo
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.SysfsGpuInfo
import io.github.aacero.strata.data.network.FleetDataSource
import io.github.aacero.strata.data.network.MAX_HISTORY_POINTS
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

val DEMO_SERVERS: List<ServerConfig> = listOf(
    ServerConfig(
        id = "demo-strix-01",
        name = "strix-01",
        url = "https://strix-01.tailnet.ts.net",
        backend = BackendType.STRATA,
        gpuAgentUrl = "https://strix-01.tailnet.ts.net:8443",
    ),
    ServerConfig(
        id = "demo-strix-02",
        name = "strix-02",
        url = "https://strix-02.tailnet.ts.net",
        backend = BackendType.STRATA,
        gpuAgentUrl = "https://strix-02.tailnet.ts.net:8443",
    ),
    ServerConfig(
        id = "demo-llama-box",
        name = "llama-box",
        url = "https://llama-box.tailnet.ts.net",
        backend = BackendType.LLAMACPP,
        gpuAgentUrl = "https://llama-box.tailnet.ts.net:8443",
    ),
    ServerConfig(
        id = "demo-rtx-ws",
        name = "rtx-workstation",
        url = "https://rtx-ws.tailnet.ts.net",
        backend = BackendType.STRATA,
    ),
)

private val THINKING_TEXT = listOf(
    "Comparing speculative draft depth spec=8 against unified LPDDR5x-8000 bandwidth limits. ",
    "With 24,576 MoE expert slots pinned resident in the 112 GiB GTT pool, zero experts spill over PCIe. ",
    "Conversation KV cache restores hit 83% of prompt tokens, cutting prefill latency from 8.4s down to 1.4s. ",
    "Draft acceptance with dflash2 is holding steady at ~73.5% across reasoning turns, keeping decode near 78 tok/s. ",
    "Now verifying int8 KV quantization overhead at 128K context window and checking slot eviction pressure...",
).joinToString("")

private val ANSWERING_TEXT = listOf(
    "Here is the tuning summary for your unified-memory cluster:\n",
    "1. Pin `resident_budget_gib = 55` so all active MoE experts remain in GTT with 0 file blobs.\n",
    "2. Keep `conversation_cache_slots = 12` (8 GiB) to maintain >80% prefix reuse across multi-turn agent loops.\n",
    "3. Enable `dflash2` with `--spec 8 --draft-conf 0.35` for ~2.1x effective decode speedup.",
).joinToString("")

private val STRIX2_TEXT = listOf(
    "Generating pytest fixtures for async HTTP retry backoff and connection pooling... ",
    "Adding edge-case tests for partial telemetry payloads, 503 recovery, and graceful timeout clamping. ",
    "All 14 async unit tests pass in 0.42s with zero leaked file descriptors.",
).joinToString("")

/**
 * Simulated 4-node fleet matching `strata-tui --demo` for instant previews and offline testing.
 */
class DemoFleetPoller(
    private val servers: List<ServerConfig> = DEMO_SERVERS,
) : FleetDataSource {
    private var tick = 0
    private val bootTs = System.currentTimeMillis() / 1000.0 - 18_420.0

    private val strix1Tok = seedWave(76.0, 7.5, phase = 0.2)
    private val strix1Gpu = seedWave(94.0, 4.0, phase = 0.5)
    private val strix1Pwr = seedWave(114.0, 8.0, phase = 1.0)
    private val strix1Tmp = seedWave(70.0, 3.0, phase = 0.8)
    private val strix1Gtt = seedWave(91.2, 0.8, phase = 0.3)

    private val strix2Tok = seedWave(44.0, 5.0, phase = 1.4)
    private val strix2Gpu = seedWave(78.0, 12.0, phase = 2.0)
    private val strix2Pwr = seedWave(92.0, 10.0, phase = 0.4)
    private val strix2Tmp = seedWave(64.0, 2.5, phase = 1.8)
    private val strix2Gtt = seedWave(68.4, 0.6, phase = 0.9)

    private val llamaTok = seedWave(54.0, 6.0, phase = 0.7)
    private val llamaGpu = seedWave(84.0, 9.0, phase = 1.1)
    private val llamaPwr = seedWave(98.0, 7.0, phase = 0.2)
    private val llamaTmp = seedWave(66.0, 2.0, phase = 2.2)
    private val llamaGtt = seedWave(54.6, 0.4, phase = 0.5)

    private val rtxTok = seedWave(118.0, 11.0, phase = 0.3)
    private val rtxGpu = seedWave(62.0, 18.0, phase = 1.7)
    private val rtxPwr = seedWave(265.0, 45.0, phase = 0.6)
    private val rtxTmp = seedWave(68.0, 3.5, phase = 1.2)
    private val rtxRam = seedWave(19.8, 0.3, phase = 0.1)

    override suspend fun pollAll(): List<StrataSnapshot> {
        tick += 1
        val now = System.currentTimeMillis() / 1000.0
        return listOf(
            buildStrix01(servers[0], now),
            buildStrix02(servers[1], now),
            buildLlamaBox(servers[2], now),
            buildRtxWs(servers[3], now),
        )
    }

    private fun buildStrix01(cfg: ServerConfig, now: Double): StrataSnapshot {
        val phase = if ((tick / 6) % 2 == 0) "thinking" else "answering"
        val tokS = (76.0 + 7.2 * sin(tick * 0.35)).coerceAtLeast(52.0)
        val gpuU = (94.0 + 4.0 * sin(tick * 0.2)).coerceIn(80.0, 100.0)
        val pwr = 114.0 + 7.5 * sin(tick * 0.28)
        val tmp = 69.5 + 3.0 * sin(tick * 0.18)
        val gttGib = 91.2 + 0.5 * sin(tick * 0.12)
        push(strix1Tok, tokS.toFloat())
        push(strix1Gpu, gpuU.toFloat())
        push(strix1Pwr, pwr.toFloat())
        push(strix1Tmp, tmp.toFloat())
        push(strix1Gtt, gttGib.toFloat())

        val sourceTail = if (phase == "thinking") THINKING_TEXT else ANSWERING_TEXT
        val tailLen = (80 + (tick * 24) % sourceTail.length).coerceAtMost(sourceTail.length)
        val gib = 1024L * 1024 * 1024

        val completed = listOf(
            CompletedRequest(
                id = "req-8a2f19",
                time = now - 14.0,
                durationS = 31.6,
                finish = "stop",
                promptTokens = 28_412,
                reused = 23_580,
                outputTokens = 1_940,
                firstEngineTokenS = 1.42,
                promptRead = 4_832,
                promptMs = 1_380.0,
                decodeMs = 25_120.0,
                decodeTokS = 77.2,
                hitRate = 0.994,
                pcieShare = 0.006,
                ramBlobs = 24_576,
                fileBlobs = 0,
                draftsOffered = 2_610,
                draftsAccepted = 1_922,
            ),
            CompletedRequest(
                id = "req-8a2e04",
                time = now - 78.0,
                durationS = 18.2,
                finish = "tool_calls",
                promptTokens = 19_200,
                reused = 15_360,
                outputTokens = 884,
                firstEngineTokenS = 0.95,
                promptRead = 3_840,
                promptMs = 910.0,
                decodeMs = 11_700.0,
                decodeTokS = 75.6,
                hitRate = 1.0,
                draftsOffered = 1_190,
                draftsAccepted = 868,
            ),
        )
        val events = listOf(
            ActivityEvent(seq = 42, at = now - 12.0, requestId = "req-8a30c1", event = "first_token"),
            ActivityEvent(seq = 41, at = now - 13.4, requestId = "req-8a30c1", event = "admitted"),
            ActivityEvent(seq = 40, at = now - 14.0, requestId = "req-8a2f19", event = "finished", outcome = "stop"),
            ActivityEvent(seq = 39, at = now - 45.6, requestId = "req-8a2f19", event = "queued"),
        )
        val gpu = SysfsGpuInfo(
            card = "card1",
            gttUsedBytes = (gttGib * gib).toLong(),
            gttTotalBytes = 112L * gib,
            vramUsedBytes = 512L * 1024 * 1024,
            vramTotalBytes = 1024L * 1024 * 1024,
            gpuBusyPct = gpuU,
            tempC = tmp,
            powerW = pwr,
            sclkMhz = 2_890.0,
            gpuName = "AMD Radeon 8060S (Strix Halo)",
            cpuName = "AMD Ryzen AI MAX+ 395",
            cpuPct = 18.4,
            cpuCores = 16,
            cpuThreads = 32,
            ramUsedBytes = (96.4 * gib).toLong(),
            ramTotalBytes = 128L * gib,
            diskReadMbS = 4.2,
            diskWriteMbS = 0.8,
        )
        return StrataSnapshot(
            serverId = cfg.id,
            url = cfg.url,
            serverName = cfg.name,
            backend = BackendType.STRATA,
            capabilities = STRATA_DEFAULT_CAPS,
            gpuSource = "gpu-agent",
            connected = true,
            sampledAt = now,
            pollLatencyMs = 14.2,
            engine = mapOf(
                "model" to "Qwen3.5-122B-A10B-Q4",
                "version" to "0.9.4",
                "max_context" to 131_072,
                "kv" to "int8",
                "drafting" to "dflash2",
                "spec" to 8,
                "expert_slots" to 24_576,
                "expert_cache_mib" to 56_320,
                "pool_workers" to 16,
            ),
            live = mapOf(
                "state" to "generating",
                "phase" to phase,
                "queued" to (tick % 3 == 0).let { if (it) 1 else 0 },
                "tok_s" to tokS,
                "tok_s_mean" to 74.8,
                "prefill_tok_s_mean" to 3_420.0,
                "prompt_tokens" to 31_488,
                "reused" to 26_112,
                "generated" to (420 + (tick * 28) % 2_400),
                "max_tokens" to 8_192,
                "elapsed_s" to (12.0 + (tick % 40) * 0.9),
            ),
            status = mapOf(
                "busy" to true,
                "phase" to phase,
                "tail" to sourceTail.take(tailLen),
                "thinking_budget" to 4_096,
            ),
            v1Status = mapOf("model" to "Qwen3.5-122B-A10B-Q4", "engine" to "0.9.4", "uptime_s" to (now - bootTs)),
            conversationCache = mapOf(
                "enabled" to true,
                "slots" to 12,
                "parked" to 9,
                "bytes" to (6.2 * gib),
                "budget_mib" to 8_192,
                "prompt_tokens" to 1_840_200,
                "reused_tokens" to 1_527_366,
                "requests" to 148,
                "requests_reused" to 131,
                "parks" to 192,
                "restores" to 176,
                "evictions" to 11,
            ),
            totals = mapOf(
                "requests" to 148,
                "prompt_tokens" to 1_840_200,
                "output_tokens" to 284_910,
                "decode_ms" to 3_808_900.0,
                "drafts_offered" to 381_200,
                "drafts_accepted" to 280_182,
            ),
            hardware = mutableMapOf(
                "gpu_util" to gpuU,
                "gpu_temp" to tmp,
                "gpu_power" to pwr,
                "gpu_power_limit" to 120.0,
                "ram_used" to (96.4 * gib).toLong(),
                "ram_total" to 128L * gib,
                "cpu" to 18.4,
                "disk_read_mb" to 4.2,
                "disk_write_mb" to 0.8,
            ),
            hardwareStatic = mutableMapOf(
                "gpu_name" to "AMD Radeon 8060S",
                "cpu_name" to "AMD Ryzen AI MAX+ 395",
                "cores" to 16,
                "threads" to 32,
            ),
            sysfsGpu = gpu,
            activeRequests = listOf(
                ActiveRequest(
                    id = "req-8a30c1",
                    state = "admitted",
                    queuedAt = now - 14.0,
                    admittedAt = now - 13.4,
                    promptTokens = 31_488,
                    firstEngineTokenS = 1.4,
                    generated = 420 + (tick * 28) % 2_400,
                    promptRead = 5_376,
                )
            ),
            completedRequests = completed,
            events = events,
            histTokS = strix1Tok.toList(),
            histGpuUtil = strix1Gpu.toList(),
            histGpuPower = strix1Pwr.toList(),
            histGpuTemp = strix1Tmp.toList(),
            histGttGib = strix1Gtt.toList(),
        )
    }

    private fun buildStrix02(cfg: ServerConfig, now: Double): StrataSnapshot {
        val tokS = (44.0 + 4.8 * sin(tick * 0.25 + 1.0)).coerceAtLeast(30.0)
        val gpuU = (78.0 + 10.0 * cos(tick * 0.2)).coerceIn(45.0, 99.0)
        val pwr = 92.0 + 9.0 * sin(tick * 0.22)
        val tmp = 64.0 + 2.5 * sin(tick * 0.16)
        val gttGib = 68.4 + 0.4 * cos(tick * 0.15)
        push(strix2Tok, tokS.toFloat())
        push(strix2Gpu, gpuU.toFloat())
        push(strix2Pwr, pwr.toFloat())
        push(strix2Tmp, tmp.toFloat())
        push(strix2Gtt, gttGib.toFloat())

        val gib = 1024L * 1024 * 1024
        val tailLen = (60 + (tick * 19) % STRIX2_TEXT.length).coerceAtMost(STRIX2_TEXT.length)
        return StrataSnapshot(
            serverId = cfg.id,
            url = cfg.url,
            serverName = cfg.name,
            backend = BackendType.STRATA,
            capabilities = STRATA_DEFAULT_CAPS,
            gpuSource = "gpu-agent",
            connected = true,
            sampledAt = now,
            pollLatencyMs = 19.6,
            engine = mapOf(
                "model" to "Gemma-3-27B-Q8_0",
                "version" to "0.9.4",
                "max_context" to 65_536,
                "kv" to "bf16",
                "drafting" to "dflash2",
                "spec" to 6,
                "expert_slots" to 0,
            ),
            live = mapOf(
                "state" to "generating",
                "phase" to "answering",
                "queued" to 0,
                "tok_s" to tokS,
                "tok_s_mean" to 42.9,
                "prefill_tok_s_mean" to 2_180.0,
                "prompt_tokens" to 8_192,
                "reused" to 6_144,
                "generated" to (210 + (tick * 15) % 900),
                "max_tokens" to 4_096,
                "elapsed_s" to (5.0 + (tick % 30) * 0.7),
            ),
            status = mapOf("busy" to true, "phase" to "answering", "tail" to STRIX2_TEXT.take(tailLen)),
            v1Status = mapOf("model" to "Gemma-3-27B-Q8_0", "engine" to "0.9.4", "uptime_s" to (now - bootTs + 4_100)),
            conversationCache = mapOf(
                "enabled" to true,
                "slots" to 8,
                "parked" to 5,
                "bytes" to (3.1 * gib),
                "budget_mib" to 6_144,
                "prompt_tokens" to 612_000,
                "reused_tokens" to 440_640,
                "requests" to 92,
                "requests_reused" to 74,
            ),
            totals = mapOf(
                "requests" to 92,
                "prompt_tokens" to 612_000,
                "output_tokens" to 118_400,
                "decode_ms" to 2_760_000.0,
                "drafts_offered" to 141_000,
                "drafts_accepted" to 94_470,
            ),
            hardware = mutableMapOf(
                "gpu_util" to gpuU,
                "gpu_temp" to tmp,
                "gpu_power" to pwr,
                "ram_used" to (74.0 * gib).toLong(),
                "ram_total" to 128L * gib,
                "cpu" to 12.1,
            ),
            hardwareStatic = mutableMapOf("gpu_name" to "AMD Radeon 8060S", "cores" to 16, "threads" to 32),
            sysfsGpu = SysfsGpuInfo(
                card = "card1",
                gttUsedBytes = (gttGib * gib).toLong(),
                gttTotalBytes = 112L * gib,
                gpuBusyPct = gpuU,
                tempC = tmp,
                powerW = pwr,
                sclkMhz = 2_610.0,
                cpuPct = 12.1,
                ramUsedBytes = (74.0 * gib).toLong(),
                ramTotalBytes = 128L * gib,
            ),
            completedRequests = listOf(
                CompletedRequest(
                    id = "req-4b11f2",
                    time = now - 42.0,
                    durationS = 14.8,
                    finish = "stop",
                    promptTokens = 6_400,
                    reused = 4_800,
                    outputTokens = 610,
                    firstEngineTokenS = 0.72,
                    decodeTokS = 43.2,
                    draftsOffered = 820,
                    draftsAccepted = 552,
                )
            ),
            histTokS = strix2Tok.toList(),
            histGpuUtil = strix2Gpu.toList(),
            histGpuPower = strix2Pwr.toList(),
            histGpuTemp = strix2Tmp.toList(),
            histGttGib = strix2Gtt.toList(),
        )
    }

    private fun buildLlamaBox(cfg: ServerConfig, now: Double): StrataSnapshot {
        val tokS = (54.0 + 5.5 * sin(tick * 0.3 + 0.5)).coerceAtLeast(36.0)
        val gpuU = (84.0 + 8.0 * sin(tick * 0.2)).coerceIn(50.0, 99.0)
        val pwr = 98.0 + 6.5 * cos(tick * 0.25)
        val tmp = 66.0 + 2.0 * sin(tick * 0.14)
        val gttGib = 54.6 + 0.3 * sin(tick * 0.1)
        push(llamaTok, tokS.toFloat())
        push(llamaGpu, gpuU.toFloat())
        push(llamaPwr, pwr.toFloat())
        push(llamaTmp, tmp.toFloat())
        push(llamaGtt, gttGib.toFloat())

        val gib = 1024L * 1024 * 1024
        val slots = listOf(
            SlotInfo(id = 0, nCtx = 32_768, isProcessing = true, idTask = 408, promptTokens = 14_210, promptProcessed = 2_010, promptCached = 12_200, decoded = 380 + (tick * 19) % 1_200, speculative = true),
            SlotInfo(id = 1, nCtx = 32_768, isProcessing = true, idTask = 409, promptTokens = 4_820, promptProcessed = 4_820, promptCached = 0, decoded = 112 + (tick * 12) % 800, speculative = true),
            SlotInfo(id = 2, nCtx = 32_768, isProcessing = false),
            SlotInfo(id = 3, nCtx = 32_768, isProcessing = false),
        )
        return StrataSnapshot(
            serverId = cfg.id,
            url = cfg.url,
            serverName = cfg.name,
            backend = BackendType.LLAMACPP,
            capabilities = setOf("slots", "prompt_cache", "prometheus_metrics", "speculation", "jobs"),
            gpuSource = "gpu-agent",
            connected = true,
            sampledAt = now,
            pollLatencyMs = 11.8,
            engine = mapOf(
                "model" to "Llama-4-Scout-Q4_K_M",
                "version" to "b5142",
                "max_context" to 131_072,
                "kv" to "q8_0",
                "drafting" to "speculative",
                "total_slots" to 4,
                "active_slots" to 2,
                "modalities" to listOf("text", "vision"),
                "metrics_enabled" to true,
            ),
            live = mapOf(
                "state" to "generating",
                "phase" to "generating",
                "queued" to 0,
                "tok_s" to tokS,
                "tok_s_mean" to 51.3,
                "prefill_tok_s_mean" to 1_890.0,
                "prompt_tokens" to 19_030,
                "reused" to 12_200,
                "generated" to (slots[0].decoded + slots[1].decoded),
                "elapsed_s" to (9.0 + (tick % 25) * 0.8),
            ),
            status = mapOf("busy" to true, "phase" to "generating"),
            v1Status = mapOf("model" to "Llama-4-Scout-Q4_K_M", "engine" to "b5142"),
            conversationCache = mapOf(
                "enabled" to true,
                "slots" to 4,
                "parked" to 2,
                "prompt_tokens" to 412_000,
                "reused_tokens" to 296_640,
                "busy_slots_per_decode" to 1.84,
                "n_tokens_max" to 28_900,
            ),
            totals = mapOf(
                "requests" to 64,
                "prompt_tokens" to 412_000,
                "reused" to 296_640,
                "output_tokens" to 88_200,
                "decode_ms" to 1_719_000.0,
                "drafts_offered" to 96_000,
                "drafts_accepted" to 62_400,
            ),
            hardware = mutableMapOf(
                "gpu_util" to gpuU,
                "gpu_temp" to tmp,
                "gpu_power" to pwr,
                "ram_used" to (61.2 * gib).toLong(),
                "ram_total" to 128L * gib,
                "cpu" to 24.6,
            ),
            hardwareStatic = mutableMapOf("gpu_name" to "AMD Radeon 8060S", "cores" to 16, "threads" to 32),
            sysfsGpu = SysfsGpuInfo(
                card = "card1",
                gttUsedBytes = (gttGib * gib).toLong(),
                gttTotalBytes = 96L * gib,
                gpuBusyPct = gpuU,
                tempC = tmp,
                powerW = pwr,
                sclkMhz = 2_720.0,
            ),
            slots = slots,
            activeRequests = listOf(
                ActiveRequest(id = "s0:408", state = "admitted", queuedAt = now - 16.0, admittedAt = now - 16.0, promptTokens = 14_210, firstEngineTokenS = 0.85, generated = slots[0].decoded),
                ActiveRequest(id = "s1:409", state = "admitted", queuedAt = now - 8.0, admittedAt = now - 8.0, promptTokens = 4_820, firstEngineTokenS = 1.12, generated = slots[1].decoded),
            ),
            completedRequests = listOf(
                CompletedRequest(id = "s0:407", time = now - 55.0, durationS = 22.1, finish = "stop", promptTokens = 9_120, reused = 6_400, outputTokens = 1_104, firstEngineTokenS = 0.64, decodeTokS = 52.8)
            ),
            jobs = listOf(
                JobRecord(
                    id = "a91f30c2e4",
                    state = "running",
                    method = "POST",
                    path = "/v1/chat/completions",
                    startedAt = now - 16.0,
                    firstByteS = 0.85,
                    clientIp = "100.64.0.21",
                    clientHost = "workstation",
                    clientUser = "alice@example.com",
                    userAgent = "opencode/1.2.0",
                    model = "Llama-4-Scout-Q4_K_M",
                    stream = true,
                    promptPreview = "Refactor the retry backoff helper to preserve Retry-After headers",
                    promptTokens = 14_210,
                    reusedTokens = 12_200,
                    outputTokens = slots[0].decoded,
                    bytesIn = 42_180L,
                    bytesOut = 6_420L,
                ),
                JobRecord(
                    id = "a91e88b1d0",
                    state = "done",
                    method = "POST",
                    path = "/v1/chat/completions",
                    startedAt = now - 77.1,
                    finishedAt = now - 55.0,
                    durationS = 22.1,
                    firstByteS = 0.64,
                    clientIp = "100.64.0.24",
                    clientHost = "laptop",
                    clientUser = "alice@example.com",
                    userAgent = "curl/8.12.1",
                    model = "Llama-4-Scout-Q4_K_M",
                    stream = true,
                    promptPreview = "Summarize the llama.cpp slot eviction warnings from journalctl",
                    statusCode = 200,
                    finishReason = "stop",
                    promptTokens = 9_120,
                    reusedTokens = 6_400,
                    outputTokens = 1_104,
                    decodeTokS = 52.8,
                    bytesIn = 28_400L,
                    bytesOut = 14_920L,
                ),
            ),
            histTokS = llamaTok.toList(),
            histGpuUtil = llamaGpu.toList(),
            histGpuPower = llamaPwr.toList(),
            histGpuTemp = llamaTmp.toList(),
            histGttGib = llamaGtt.toList(),
        )
    }

    private fun buildRtxWs(cfg: ServerConfig, now: Double): StrataSnapshot {
        val idle = (tick / 8) % 2 == 1
        val tokS = if (idle) 0.0 else max(95.0, 118.0 + 10.0 * sin(tick * 0.4))
        val gpuU = if (idle) 6.0 else 72.0 + 14.0 * sin(tick * 0.3)
        val pwr = if (idle) 34.0 else 285.0 + 38.0 * sin(tick * 0.3)
        val tmp = if (idle) 41.0 else 69.0 + 3.0 * sin(tick * 0.2)
        push(rtxTok, tokS.toFloat())
        push(rtxGpu, gpuU.toFloat())
        push(rtxPwr, pwr.toFloat())
        push(rtxTmp, tmp.toFloat())
        push(rtxRam, 19.8f)

        val gib = 1024L * 1024 * 1024
        return StrataSnapshot(
            serverId = cfg.id,
            url = cfg.url,
            serverName = cfg.name,
            backend = BackendType.STRATA,
            capabilities = STRATA_DEFAULT_CAPS,
            gpuSource = "strata",
            connected = true,
            sampledAt = now,
            pollLatencyMs = 8.4,
            engine = mapOf(
                "model" to "Qwen3-32B-FP8",
                "version" to "0.9.4",
                "max_context" to 32_768,
                "kv" to "fp8",
                "drafting" to "dflash2",
                "spec" to 8,
            ),
            live = mapOf(
                "state" to if (idle) "idle" else "generating",
                "phase" to if (idle) "" else "answering",
                "queued" to 0,
                "tok_s" to tokS,
                "tok_s_mean" to 114.2,
                "prefill_tok_s_mean" to 6_840.0,
            ),
            status = mapOf("busy" to !idle, "phase" to if (idle) "" else "answering"),
            v1Status = mapOf("model" to "Qwen3-32B-FP8", "engine" to "0.9.4", "uptime_s" to (now - bootTs + 9_200)),
            conversationCache = mapOf(
                "enabled" to true,
                "slots" to 6,
                "parked" to 4,
                "bytes" to (1.8 * gib),
                "budget_mib" to 4_096,
                "prompt_tokens" to 920_000,
                "reused_tokens" to 726_800,
            ),
            totals = mapOf(
                "requests" to 214,
                "prompt_tokens" to 920_000,
                "output_tokens" to 312_000,
                "decode_ms" to 2_732_000.0,
                "drafts_offered" to 410_000,
                "drafts_accepted" to 303_400,
            ),
            hardware = mutableMapOf(
                "gpu_util" to gpuU,
                "gpu_temp" to tmp,
                "gpu_power" to pwr,
                "gpu_power_limit" to 450.0,
                "gpu_mem_used" to (19.8 * gib).toLong(),
                "gpu_mem_total" to 24L * gib,
                "gpu_pcie_gen" to 4,
                "gpu_pcie_width" to 16,
                "ram_used" to (28.4 * gib).toLong(),
                "ram_total" to 64L * gib,
                "cpu" to if (idle) 3.2 else 14.8,
            ),
            hardwareStatic = mutableMapOf("gpu_name" to "NVIDIA GeForce RTX 4090", "cores" to 16, "threads" to 32),
            completedRequests = listOf(
                CompletedRequest(id = "req-9c4410", time = now - 22.0, durationS = 9.4, finish = "stop", promptTokens = 4_200, reused = 3_600, outputTokens = 1_040, firstEngineTokenS = 0.18, decodeTokS = 119.5, draftsOffered = 1_240, draftsAccepted = 928)
            ),
            histTokS = rtxTok.toList(),
            histGpuUtil = rtxGpu.toList(),
            histGpuPower = rtxPwr.toList(),
            histGpuTemp = rtxTmp.toList(),
            histRamGib = rtxRam.toList(),
        )
    }

    private fun seedWave(base: Double, amp: Double, count: Int = 60, phase: Double = 0.0): ArrayDeque<Float> {
        val dq = ArrayDeque<Float>(MAX_HISTORY_POINTS)
        for (i in 0 until count) {
            val v = base + amp * sin(i * 0.24 + phase) + (amp * 0.28) * cos(i * 0.67 + phase)
            dq.addLast(max(0.0, v).toFloat())
        }
        return dq
    }

    private fun push(dq: ArrayDeque<Float>, value: Float) {
        if (dq.size >= MAX_HISTORY_POINTS) dq.removeFirst()
        dq.addLast(value)
    }
}
