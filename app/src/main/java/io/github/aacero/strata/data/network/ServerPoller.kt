package io.github.aacero.strata.data.network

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
import io.github.aacero.strata.data.model.asDoubleOrNull
import io.github.aacero.strata.data.model.asIntOrNull
import io.github.aacero.strata.data.model.asLongOrNull
import io.github.aacero.strata.data.model.asStringOrNull
import io.github.aacero.strata.data.model.doubleVal
import io.github.aacero.strata.data.model.toAnyMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

const val MAX_HISTORY_POINTS = 90
const val MAX_REQUEST_HISTORY = 200
const val MAX_EVENTS = 200
const val STATIC_META_TTL_MS = 60_000L

data class ConnectionTestResult(
    val ok: Boolean,
    val detectedBackend: BackendType? = null,
    val modelName: String? = null,
    val latencyMs: Double = 0.0,
    val gpuAgentStatus: String? = null,
    val jobsProxyStatus: String? = null,
    val error: String? = null,
)

private data class FetchResult<T>(
    val data: T? = null,
    val error: String? = null,
    val code: Int? = null,
    val fromCache: Boolean = false,
)

private class ActiveLlamaSlotState(
    val slotId: Int,
    val idTask: Int?,
    val startedWall: Double,
    val startedMonoMs: Long,
    var firstTokenMonoMs: Long? = null,
    var promptTokens: Int = 0,
    var promptProcessed: Int = 0,
    var promptCached: Int = 0,
    var decoded: Int = 0,
)

/**
 * Polls one inference server (Strata, llama.cpp, vLLM/SGLang, or Ollama) plus optional gpu-agent.
 * Mirrors `StrataPoller` in strata-tui's `client.py`.
 */
class ServerPoller(
    val config: ServerConfig,
    private val apiKey: String? = null,
    private val gpuAgentToken: String? = null,
    private val jobsToken: String? = null,
    private val httpClient: OkHttpClient = defaultHttpClient(2500L),
    private val agentHttpClient: OkHttpClient = defaultHttpClient(1500L),
    private val jobsHttpClient: OkHttpClient = defaultHttpClient(1500L),
    private val metaTtlMs: Long = STATIC_META_TTL_MS,
    private val monoClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClockSec: () -> Double = { System.currentTimeMillis() / 1000.0 },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val baseUrl = config.url.trimEnd('/')
    private val agentUrl = config.gpuAgentUrl?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    private val jobsUrl = config.jobsUrl?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    private var resolvedBackend: BackendType? =
        if (config.backend == BackendType.AUTO) null else config.backend

    private var seededHistory = false
    private val histTokS = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histPrefill = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histGpuUtil = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histGpuTemp = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histGpuPower = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histRamGib = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histGttGib = ArrayDeque<Float>(MAX_HISTORY_POINTS)
    private val histCpu = ArrayDeque<Float>(MAX_HISTORY_POINTS)

    private val requestsById = LinkedHashMap<String, CompletedRequest>()
    private val eventsBySeq = LinkedHashMap<Int, ActivityEvent>()

    // Client-side delta rates & llama.cpp slot completion synthesis
    private var prevPollMonoMs: Long? = null
    private val prevPromCounters = HashMap<String, Double>()
    private val llamaActiveSlots = HashMap<Int, ActiveLlamaSlotState>()
    private var llamaObsRequests = 0
    private var llamaObsPromptTok = 0
    private var llamaObsReusedTok = 0
    private var llamaObsOutputTok = 0
    private var llamaObsDecodeS = 0.0
    private var llamaTokSEma = 0.0
    private var llamaPrefillEma = 0.0

    // Static metadata cache (/props, /v1/models, /api/tags, /api/version)
    private val metaCache = HashMap<String, Pair<Long, JsonElement>>()

    // strata-job-proxy auto-detection state (60s backoff on non-proxied backends)
    private var jobsProbeBackoffUntilMs: Long = 0L
    private var jobsDetected: Boolean = false

    suspend fun poll(): StrataSnapshot = withContext(Dispatchers.IO) {
        val t0 = monoClockMs()
        if (resolvedBackend == null) {
            resolvedBackend = detectBackend()
        }
        val snap = when (resolvedBackend) {
            BackendType.LLAMACPP -> pollLlamaCpp(t0)
            BackendType.VLLM -> pollVllm(t0)
            BackendType.OLLAMA -> pollOllama(t0)
            else -> pollStrata(t0)
        }
        if (!snap.connected) {
            metaCache.clear()
            jobsDetected = false
            jobsProbeBackoffUntilMs = 0L
            if (config.backend == BackendType.AUTO) {
                resolvedBackend = null
            }
        }
        attachBuffers(snap)
    }

    suspend fun testConnection(): ConnectionTestResult = withContext(Dispatchers.IO) {
        val snap = poll()
        val agentStatus = if (agentUrl != null) {
            val res = fetchTextFrom(agentHttpClient, "$agentUrl/health", gpuAgentToken)
            if (res.data != null) "gpu-agent OK" else "gpu-agent unreachable (${res.error ?: res.code})"
        } else {
            null
        }
        val jobsStatus = when {
            jobsUrl != null -> {
                val res = fetchTextFrom(jobsHttpClient, "$jobsUrl/_strata/jobs", jobsToken ?: apiKey)
                val isProxy = res.data?.let { raw ->
                    runCatching {
                        json.parseToJsonElement(raw).jsonObject["service"]?.asStringOrNull() == "strata-job-proxy"
                    }.getOrDefault(false)
                } == true
                when {
                    isProxy -> "job-proxy OK"
                    res.data != null -> "job-proxy invalid response"
                    else -> "job-proxy unreachable (${res.error ?: res.code})"
                }
            }
            snap.hasCap("jobs") -> "job-proxy OK (auto-detected)"
            else -> null
        }
        if (!snap.connected) {
            ConnectionTestResult(
                ok = false,
                latencyMs = snap.pollLatencyMs,
                gpuAgentStatus = agentStatus,
                jobsProxyStatus = jobsStatus,
                error = snap.error ?: "Unreachable",
            )
        } else {
            ConnectionTestResult(
                ok = true,
                detectedBackend = snap.backend,
                modelName = snap.modelName,
                latencyMs = snap.pollLatencyMs,
                gpuAgentStatus = agentStatus,
                jobsProxyStatus = jobsStatus,
            )
        }
    }

    private suspend fun detectBackend(): BackendType = coroutineScope {
        val telemD = async { fetchJson("/v1/telemetry") }
        val propsD = async { fetchJson("/props") }
        val metricsD = async { fetchText("/metrics") }
        val ollamaD = async { fetchJson("/api/ps") }

        val telem = telemD.await().data as? JsonObject
        val props = propsD.await().data as? JsonObject
        val metricsTxt = metricsD.await().data
        val ollamaPs = ollamaD.await().data as? JsonObject

        if (telem != null && (telem.containsKey("work") || telem.containsKey("activity"))) {
            return@coroutineScope BackendType.STRATA
        }
        if (props != null && (
                props.containsKey("total_slots") ||
                    props.containsKey("model_alias") ||
                    props.containsKey("default_generation_settings")
                )
        ) {
            return@coroutineScope BackendType.LLAMACPP
        }
        if (!metricsTxt.isNullOrBlank()) {
            val stripped = metricsTxt.trimStart()
            if (stripped.startsWith("{") && (stripped.contains("\"engine\"") || stripped.contains("\"live\""))) {
                return@coroutineScope BackendType.STRATA
            }
            if (metricsTxt.contains("llamacpp:")) return@coroutineScope BackendType.LLAMACPP
            if (metricsTxt.contains("vllm:") || metricsTxt.contains("sglang:")) return@coroutineScope BackendType.VLLM
        }
        if (ollamaPs != null && ollamaPs["models"] is JsonArray) {
            return@coroutineScope BackendType.OLLAMA
        }

        val slots = fetchJson("/slots").data
        if (slots is JsonArray) return@coroutineScope BackendType.LLAMACPP
        val v1Status = fetchJson("/v1/status").data
        if (v1Status is JsonObject) return@coroutineScope BackendType.STRATA
        BackendType.STRATA
    }

    private suspend fun pollStrata(t0: Long): StrataSnapshot = coroutineScope {
        val metricsD = async { fetchJson("/metrics") }
        val statusD = async { fetchJson("/status") }
        val v1StatusD = async { fetchJson("/v1/status") }
        val telemD = async { fetchJson("/v1/telemetry") }
        val hwD = async { collectHardware() }
        val jobsD = async { fetchJobs() }

        val metricsRes = metricsD.await()
        val statusRes = statusD.await()
        val v1StatusRes = v1StatusD.await()
        val telemRes = telemD.await()
        val (sysfsGpu, rawSrc) = hwD.await()
        val (jobs, jobsOk) = jobsD.await()
        val gpuSource = if (rawSrc == "api") "strata" else rawSrc

        val latencyMs = (monoClockMs() - t0).toDouble().coerceAtLeast(0.0)
        val now = wallClockSec()

        val metrics = metricsRes.data as? JsonObject
        val status = statusRes.data as? JsonObject
        val v1Status = v1StatusRes.data as? JsonObject
        val telem = telemRes.data as? JsonObject

        if (metrics == null && status == null && v1Status == null) {
            return@coroutineScope StrataSnapshot(
                serverId = config.id,
                url = baseUrl,
                serverName = config.name,
                backend = BackendType.STRATA,
                capabilities = STRATA_DEFAULT_CAPS,
                gpuSource = gpuSource,
                connected = false,
                error = metricsRes.error ?: statusRes.error ?: "Cannot connect to Strata server",
                sampledAt = now,
                pollLatencyMs = latencyMs,
                sysfsGpu = sysfsGpu,
            )
        }

        val engine = (metrics?.get("engine") as? JsonObject)?.toAnyMap().orEmpty()
        val live = (metrics?.get("live") as? JsonObject)?.toAnyMap().orEmpty()
        val convCache = (metrics?.get("conversation_cache") as? JsonObject)?.toAnyMap().orEmpty()
        val totals = (metrics?.get("totals") as? JsonObject)?.toAnyMap().orEmpty()
        val hardware = (metrics?.get("hardware") as? JsonObject)?.toAnyMap() ?: mutableMapOf()
        val hardwareStatic = (metrics?.get("hardware_static") as? JsonObject)?.toAnyMap() ?: mutableMapOf()
        val histObj = metrics?.get("history") as? JsonObject

        (metrics?.get("requests") as? JsonArray)?.let { mergeRequests(it) }

        var workMap: Map<String, Any?> = emptyMap()
        val activeReqs = mutableListOf<ActiveRequest>()
        if (telem != null) {
            val workObj = telem["work"] as? JsonObject
            workMap = workObj?.toAnyMap().orEmpty()
            (workObj?.get("requests") as? JsonArray)?.forEach { elem ->
                val r = elem as? JsonObject ?: return@forEach
                activeReqs.add(
                    ActiveRequest(
                        id = r["id"]?.asStringOrNull() ?: "?",
                        state = r["state"]?.asStringOrNull() ?: "",
                        queuedAt = r["queued_at"]?.asDoubleOrNull(),
                        admittedAt = r["admitted_at"]?.asDoubleOrNull(),
                        promptTokens = r["prompt_tokens"]?.asIntOrNull(),
                        firstEngineTokenS = r["first_engine_token_s"]?.asDoubleOrNull(),
                        generated = r["generated"]?.asIntOrNull(),
                        promptRead = r["prompt_read"]?.asIntOrNull(),
                    )
                )
            }
            val actObj = telem["activity"] as? JsonObject
            (actObj?.get("events") as? JsonArray)?.let { mergeEvents(it) }
        }

        val caps = if (jobsOk) STRATA_DEFAULT_CAPS + "jobs" else STRATA_DEFAULT_CAPS
        val snap = StrataSnapshot(
            serverId = config.id,
            url = baseUrl,
            serverName = config.name,
            backend = BackendType.STRATA,
            capabilities = caps,
            gpuSource = gpuSource,
            connected = true,
            sampledAt = now,
            pollLatencyMs = latencyMs,
            engine = engine,
            live = live,
            status = status?.toAnyMap().orEmpty(),
            v1Status = v1Status?.toAnyMap().orEmpty(),
            conversationCache = convCache,
            totals = totals,
            hardware = hardware,
            hardwareStatic = hardwareStatic,
            work = workMap,
            sysfsGpu = sysfsGpu,
            activeRequests = activeReqs,
            jobs = jobs,
        )
        mergeHostHardware(snap, sysfsGpu)
        updateHistories(snap, sysfsGpu, histObj)
        snap
    }

    private suspend fun pollLlamaCpp(t0: Long): StrataSnapshot = coroutineScope {
        val propsD = async { fetchCachedJson("/props") }
        val slotsD = async { fetchJson("/slots") }
        val modelsD = async { fetchCachedJson("/v1/models") }
        val metricsD = async { fetchText("/metrics") }
        val hwD = async { collectHardware() }
        val jobsD = async { fetchJobs() }

        val propsRes = propsD.await()
        val slotsRes = slotsD.await()
        val modelsRes = modelsD.await()
        val metricsRes = metricsD.await()
        val (sysfsGpu, gpuSource) = hwD.await()
        val (jobs, jobsOk) = jobsD.await()

        val nowMonoMs = monoClockMs()
        val latencyMs = (nowMonoMs - t0).toDouble().coerceAtLeast(0.0)
        val now = wallClockSec()

        val props = propsRes.data as? JsonObject
        val slotsRaw = slotsRes.data as? JsonArray
        val v1Models = modelsRes.data as? JsonObject
        val metricsTxt = metricsRes.data

        val caps = linkedSetOf("slots", "prompt_cache")
        if (!metricsTxt.isNullOrBlank() && metricsRes.code == 200) {
            caps.add("prometheus_metrics")
        }
        if (jobsOk) {
            caps.add("jobs")
        }

        val hasLiveProps = props != null && !propsRes.fromCache && propsRes.error == null
        val hasLiveModels = v1Models != null && !modelsRes.fromCache && modelsRes.error == null
        if (!hasLiveProps && slotsRaw == null && !hasLiveModels) {
            return@coroutineScope StrataSnapshot(
                serverId = config.id,
                url = baseUrl,
                serverName = config.name,
                backend = BackendType.LLAMACPP,
                capabilities = caps,
                gpuSource = gpuSource,
                connected = false,
                error = propsRes.error ?: slotsRes.error ?: "Cannot connect to llama-server",
                sampledAt = now,
                pollLatencyMs = latencyMs,
                sysfsGpu = sysfsGpu,
            )
        }

        val prom = if (!metricsTxt.isNullOrBlank()) PrometheusParser.parse(metricsTxt) else emptyMap()

        var modelName = "—"
        var nCtx: Int? = null
        var ftype: String? = null
        var totalSlots = 0
        var buildInfo: String? = null
        var modalities: List<String> = emptyList()

        if (props != null) {
            modelName = props["model_alias"]?.asStringOrNull() ?: modelName
            ftype = props["model_ftype"]?.asStringOrNull()
            totalSlots = props["total_slots"]?.asIntOrNull() ?: 0
            buildInfo = props["build_info"]?.asStringOrNull()
            val modObj = props["modalities"] as? JsonObject
            if (modObj != null) {
                modalities = modObj.entries.filter {
                    runCatching { it.value.jsonPrimitive.booleanOrNull == true }.getOrDefault(false)
                }.map { it.key }
            }
            val dgs = props["default_generation_settings"] as? JsonObject
            nCtx = dgs?.get("n_ctx")?.asIntOrNull()
        }
        if (v1Models != null) {
            val first = (v1Models["data"] as? JsonArray)?.firstOrNull() as? JsonObject
            if (first != null) {
                if (modelName == "—") modelName = first["id"]?.asStringOrNull() ?: "—"
                val meta = first["meta"] as? JsonObject
                if (nCtx == null) nCtx = meta?.get("n_ctx")?.asIntOrNull()
                if (ftype == null) ftype = meta?.get("ftype")?.asStringOrNull()
            }
        }

        val slots = mutableListOf<SlotInfo>()
        slotsRaw?.forEach { elem ->
            val raw = elem as? JsonObject ?: return@forEach
            val nt = (raw["next_token"] as? JsonArray)?.firstOrNull() as? JsonObject
            val decoded = nt?.get("n_decoded")?.asIntOrNull() ?: 0
            val remain = nt?.get("n_remain")?.asIntOrNull() ?: -1
            val proc = raw["n_prompt_tokens_processed"]?.asIntOrNull() ?: 0
            val cached = raw["n_prompt_tokens_cache"]?.asIntOrNull() ?: 0
            val rawPtok = raw["n_prompt_tokens"]?.asIntOrNull() ?: 0
            val promptTokens = if (proc + cached > 0) proc + cached else max(0, rawPtok - decoded)
            slots.add(
                SlotInfo(
                    id = raw["id"]?.asIntOrNull() ?: 0,
                    nCtx = raw["n_ctx"]?.asIntOrNull() ?: nCtx ?: 0,
                    isProcessing = runCatching { raw["is_processing"]?.jsonPrimitive?.booleanOrNull == true }.getOrDefault(false),
                    idTask = raw["id_task"]?.asIntOrNull(),
                    promptTokens = promptTokens,
                    promptProcessed = proc,
                    promptCached = cached,
                    decoded = decoded,
                    remain = remain,
                    speculative = runCatching { raw["speculative"]?.jsonPrimitive?.booleanOrNull == true }.getOrDefault(false),
                )
            )
        }
        if (totalSlots == 0) totalSlots = slots.size

        val dtSec = prevPollMonoMs?.let { (nowMonoMs - it) / 1000.0 }
        var slotDecDelta = 0
        var slotPfDelta = 0
        val processingSlots = slots.filter { it.isProcessing }

        for (s in slots) {
            val prev = llamaActiveSlots[s.id]
            if (s.isProcessing) {
                if (prev == null || (s.idTask != null && prev.idTask != s.idTask)) {
                    if (prev != null) finalizeLlamaSlot(prev, now, nowMonoMs)
                    llamaActiveSlots[s.id] = ActiveLlamaSlotState(
                        slotId = s.id,
                        idTask = s.idTask,
                        startedWall = now,
                        startedMonoMs = nowMonoMs,
                        firstTokenMonoMs = if (s.decoded > 0) nowMonoMs else null,
                        promptTokens = s.promptTokens,
                        promptProcessed = s.promptProcessed,
                        promptCached = s.promptCached,
                        decoded = s.decoded,
                    )
                } else {
                    if (prev.firstTokenMonoMs == null && s.decoded > 0) {
                        prev.firstTokenMonoMs = nowMonoMs
                    }
                    if (s.decoded >= prev.decoded) slotDecDelta += s.decoded - prev.decoded
                    if (s.promptProcessed >= prev.promptProcessed) slotPfDelta += s.promptProcessed - prev.promptProcessed
                    prev.promptTokens = max(prev.promptTokens, s.promptTokens)
                    prev.promptProcessed = max(prev.promptProcessed, s.promptProcessed)
                    prev.promptCached = max(prev.promptCached, s.promptCached)
                    prev.decoded = s.decoded
                }
            } else if (prev != null) {
                finalizeLlamaSlot(prev, now, nowMonoMs)
                llamaActiveSlots.remove(s.id)
            }
        }

        val activeReqs = processingSlots.map { s ->
            val info = llamaActiveSlots[s.id]
            val ttft = if (info?.firstTokenMonoMs != null) {
                max(0.0, (info.firstTokenMonoMs!! - info.startedMonoMs) / 1000.0)
            } else null
            ActiveRequest(
                id = if (s.idTask != null) "s${s.id}:${s.idTask}" else "slot-${s.id}",
                state = "admitted",
                queuedAt = info?.startedWall,
                admittedAt = info?.startedWall,
                promptTokens = s.promptTokens,
                firstEngineTokenS = ttft,
                generated = s.decoded,
                promptRead = s.promptProcessed,
            )
        }

        val promGenTot = prom["llamacpp:tokens_predicted_total"]
        val promPfTot = prom["llamacpp:prompt_tokens_total"]
        val promCachedTot = prom["llamacpp:prompt_tokens_cached_total"]
        val promGenSTot = prom["llamacpp:tokens_predicted_seconds_total"]
        val promAvgDec = prom["llamacpp:predicted_tokens_seconds"]
        val promAvgPf = prom["llamacpp:prompt_tokens_seconds"]
        val promDeferred = (prom["llamacpp:requests_deferred"] ?: 0.0).toInt()
        val promDraftOff = (prom["llamacpp:spec_decode_num_draft_tokens_total"] ?: 0.0).toInt()
        val promDraftAcc = (prom["llamacpp:spec_decode_num_accepted_tokens_total"] ?: 0.0).toInt()

        var liveTokS = 0.0
        var livePfS = 0.0
        if (dtSec != null && dtSec > 0.05) {
            if (slotDecDelta > 0) {
                liveTokS = slotDecDelta / dtSec
            } else if (promGenTot != null && prevPromCounters.containsKey("llamacpp:tokens_predicted_total")) {
                val dGen = promGenTot - (prevPromCounters["llamacpp:tokens_predicted_total"] ?: 0.0)
                if (dGen > 0) liveTokS = dGen / dtSec
            }
            if (slotPfDelta > 0) {
                livePfS = slotPfDelta / dtSec
            } else if (promPfTot != null && prevPromCounters.containsKey("llamacpp:prompt_tokens_total")) {
                val dPf = promPfTot - (prevPromCounters["llamacpp:prompt_tokens_total"] ?: 0.0)
                if (dPf > 0) livePfS = dPf / dtSec
            }
        }

        val displayTokS = when {
            processingSlots.isNotEmpty() && liveTokS > 0.0 -> {
                llamaTokSEma = if (llamaTokSEma == 0.0) liveTokS else (0.65 * liveTokS + 0.35 * llamaTokSEma)
                llamaTokSEma
            }
            processingSlots.isEmpty() -> {
                llamaTokSEma = 0.0
                0.0
            }
            else -> llamaTokSEma
        }
        llamaPrefillEma = when {
            livePfS > 0.0 -> livePfS
            processingSlots.isEmpty() -> 0.0
            else -> llamaPrefillEma
        }

        prevPollMonoMs = nowMonoMs
        prevPromCounters.putAll(prom)

        val hasSpec = promDraftOff > 0 || slots.any { it.speculative }
        if (hasSpec) caps.add("speculation")

        val primary = processingSlots.firstOrNull()
        val isBusy = processingSlots.isNotEmpty()
        val phase = when {
            primary == null -> ""
            primary.decoded == 0 -> "prefill"
            else -> "generating"
        }
        val meanDec = promAvgDec ?: if (llamaObsDecodeS > 0.0) llamaObsOutputTok / llamaObsDecodeS else null
        val elapsedS = primary?.let { llamaActiveSlots[it.id] }?.let {
            max(0.0, (nowMonoMs - it.startedMonoMs) / 1000.0)
        }
        val verStr = buildInfo?.substringBefore('-') ?: "llama.cpp"

        val totReqs = max(llamaObsRequests, requestsById.size)
        val totPtok = promPfTot?.toInt() ?: llamaObsPromptTok
        val totCached = promCachedTot?.toInt() ?: llamaObsReusedTok
        val totOtok = promGenTot?.toInt() ?: llamaObsOutputTok
        val totDecMs = promGenSTot?.let { it * 1000.0 } ?: (llamaObsDecodeS * 1000.0)

        val snap = StrataSnapshot(
            serverId = config.id,
            url = baseUrl,
            serverName = config.name,
            backend = BackendType.LLAMACPP,
            capabilities = caps,
            gpuSource = gpuSource,
            connected = true,
            sampledAt = now,
            pollLatencyMs = latencyMs,
            engine = mapOf(
                "model" to modelName,
                "version" to verStr,
                "max_context" to nCtx,
                "kv" to (ftype ?: "—"),
                "drafting" to if (hasSpec) "speculative" else "none",
                "total_slots" to totalSlots,
                "active_slots" to processingSlots.size,
                "modalities" to modalities,
                "metrics_enabled" to ("prometheus_metrics" in caps),
            ),
            live = mapOf(
                "state" to if (isBusy) "generating" else "idle",
                "phase" to phase,
                "queued" to promDeferred,
                "tok_s" to displayTokS,
                "tok_s_mean" to meanDec,
                "prefill_tok_s_mean" to if (llamaPrefillEma > 0.0) llamaPrefillEma else promAvgPf,
                "prompt_tokens" to if (isBusy) processingSlots.sumOf { it.promptTokens } else null,
                "reused" to if (isBusy) processingSlots.sumOf { it.promptCached } else null,
                "generated" to if (isBusy) processingSlots.sumOf { it.decoded } else null,
                "elapsed_s" to elapsedS,
            ),
            status = mapOf("busy" to isBusy, "phase" to phase),
            v1Status = mapOf("model" to modelName, "engine" to verStr),
            totals = mapOf(
                "requests" to totReqs,
                "prompt_tokens" to totPtok,
                "reused" to totCached,
                "output_tokens" to totOtok,
                "decode_ms" to totDecMs,
                "drafts_offered" to promDraftOff,
                "drafts_accepted" to promDraftAcc,
            ),
            conversationCache = mapOf(
                "enabled" to true,
                "slots" to totalSlots,
                "parked" to processingSlots.size,
                "prompt_tokens" to totPtok,
                "reused_tokens" to totCached,
                "busy_slots_per_decode" to prom["llamacpp:n_busy_slots_per_decode"],
                "n_tokens_max" to prom["llamacpp:n_tokens_max"]?.toInt(),
            ),
            sysfsGpu = sysfsGpu,
            slots = slots,
            activeRequests = activeReqs,
            jobs = jobs,
        )
        mergeHostHardware(snap, sysfsGpu)
        updateHistories(snap, sysfsGpu, null)
        snap
    }

    private fun finalizeLlamaSlot(info: ActiveLlamaSlotState, nowWall: Double, nowMonoMs: Long) {
        if (info.decoded == 0 && info.promptTokens == 0) return
        val dur = max(0.05, (nowMonoMs - info.startedMonoMs) / 1000.0)
        val ttft = info.firstTokenMonoMs?.let { max(0.0, (it - info.startedMonoMs) / 1000.0) }
        val decodeS = max(0.05, dur - (ttft ?: 0.0))
        val decodeTokS = if (info.decoded > 0) info.decoded / decodeS else null
        val reqId = if (info.idTask != null) "s${info.slotId}:${info.idTask}" else "s${info.slotId}:${nowWall.toLong()}"

        val req = CompletedRequest(
            id = reqId,
            time = nowWall,
            durationS = dur,
            finish = "stop",
            promptTokens = info.promptTokens,
            reused = info.promptCached,
            outputTokens = info.decoded,
            firstEngineTokenS = ttft,
            promptRead = info.promptProcessed,
            promptMs = ttft?.let { it * 1000.0 },
            decodeMs = decodeS * 1000.0,
            decodeTokS = decodeTokS,
        )
        requestsById[req.id] = req
        llamaObsRequests += 1
        llamaObsPromptTok += info.promptTokens
        llamaObsReusedTok += info.promptCached
        llamaObsOutputTok += info.decoded
        llamaObsDecodeS += decodeS
        trimRequests()
    }

    private suspend fun pollVllm(t0: Long): StrataSnapshot = coroutineScope {
        val metricsD = async { fetchText("/metrics") }
        val modelsD = async { fetchCachedJson("/v1/models") }
        val hwD = async { collectHardware() }
        val jobsD = async { fetchJobs() }

        val metricsRes = metricsD.await()
        val modelsRes = modelsD.await()
        val (sysfsGpu, gpuSource) = hwD.await()
        val (jobs, jobsOk) = jobsD.await()

        val nowMonoMs = monoClockMs()
        val latencyMs = (nowMonoMs - t0).toDouble().coerceAtLeast(0.0)
        val now = wallClockSec()

        val metricsTxt = metricsRes.data
        val v1Models = modelsRes.data as? JsonObject

        val hasLiveModels = v1Models != null && !modelsRes.fromCache && modelsRes.error == null
        if (metricsTxt.isNullOrBlank() && !hasLiveModels) {
            return@coroutineScope StrataSnapshot(
                serverId = config.id,
                url = baseUrl,
                serverName = config.name,
                backend = BackendType.VLLM,
                capabilities = setOf("prometheus_metrics", "kv_cache_pct"),
                gpuSource = gpuSource,
                connected = false,
                error = metricsRes.error ?: "Cannot connect to vLLM/SGLang server",
                sampledAt = now,
                pollLatencyMs = latencyMs,
                sysfsGpu = sysfsGpu,
            )
        }

        val prom = if (!metricsTxt.isNullOrBlank()) PrometheusParser.parse(metricsTxt) else emptyMap()
        var modelName = "—"
        var nCtx: Int? = null
        val first = (v1Models?.get("data") as? JsonArray)?.firstOrNull() as? JsonObject
        if (first != null) {
            modelName = first["id"]?.asStringOrNull() ?: "—"
            nCtx = first["max_model_len"]?.asIntOrNull()
        }

        val running = (prom["vllm:num_requests_running"] ?: prom["sglang:num_running_reqs"] ?: 0.0).toInt()
        val waiting = (prom["vllm:num_requests_waiting"] ?: prom["sglang:num_queue_reqs"] ?: 0.0).toInt()
        val kvRaw = prom["vllm:gpu_cache_usage_perc"] ?: prom["sglang:token_usage"]
        val kvPct = kvRaw?.let { if (it <= 1.0) it * 100.0 else it }

        val genTot = prom["vllm:generation_tokens_total"] ?: prom["sglang:num_generation_tokens_total"]
        val pfTot = prom["vllm:prompt_tokens_total"] ?: prom["sglang:num_prompt_tokens_total"]
        val prefixHits = prom["vllm:prefix_cache_hits_total"]
        val prefixQueries = prom["vllm:prefix_cache_queries_total"]

        val dtSec = prevPollMonoMs?.let { (nowMonoMs - it) / 1000.0 }
        var tokS = 0.0
        var pfS = 0.0
        if (dtSec != null && dtSec > 0.05) {
            if (genTot != null && prevPromCounters.containsKey("vllm_gen")) {
                tokS = max(0.0, (genTot - (prevPromCounters["vllm_gen"] ?: 0.0)) / dtSec)
            }
            if (pfTot != null && prevPromCounters.containsKey("vllm_pf")) {
                pfS = max(0.0, (pfTot - (prevPromCounters["vllm_pf"] ?: 0.0)) / dtSec)
            }
        }
        prevPollMonoMs = nowMonoMs
        if (genTot != null) prevPromCounters["vllm_gen"] = genTot
        if (pfTot != null) prevPromCounters["vllm_pf"] = pfTot

        val isBusy = running > 0 || tokS > 0.5
        val engineLabel = if (prom.keys.any { it.startsWith("sglang:") }) "SGLang" else "vLLM"

        val caps = linkedSetOf("prometheus_metrics", "kv_cache_pct")
        if (jobsOk) caps.add("jobs")
        val snap = StrataSnapshot(
            serverId = config.id,
            url = baseUrl,
            serverName = config.name,
            backend = BackendType.VLLM,
            capabilities = caps,
            gpuSource = gpuSource,
            connected = true,
            sampledAt = now,
            pollLatencyMs = latencyMs,
            engine = mapOf(
                "model" to modelName,
                "version" to engineLabel,
                "max_context" to nCtx,
                "kv" to (kvPct?.let { "${it.toInt()}% used" } ?: "—"),
                "drafting" to "none",
                "active_slots" to running,
            ),
            live = mapOf(
                "state" to if (isBusy) "generating" else "idle",
                "phase" to if (isBusy) "generating" else "",
                "queued" to waiting,
                "tok_s" to tokS,
                "prefill_tok_s_mean" to pfS,
            ),
            status = mapOf("busy" to isBusy),
            v1Status = mapOf("model" to modelName, "engine" to engineLabel),
            totals = mapOf(
                "requests" to (prom["vllm:request_success_total"] ?: 0.0).toInt(),
                "prompt_tokens" to (pfTot ?: 0.0).toInt(),
                "output_tokens" to (genTot ?: 0.0).toInt(),
            ),
            conversationCache = mapOf(
                "enabled" to true,
                "kv_cache_pct" to kvPct,
                "prompt_tokens" to (prefixQueries ?: 0.0).toInt(),
                "reused_tokens" to (prefixHits ?: 0.0).toInt(),
            ),
            sysfsGpu = sysfsGpu,
            jobs = jobs,
        )
        mergeHostHardware(snap, sysfsGpu)
        updateHistories(snap, sysfsGpu, null)
        snap
    }

    private suspend fun pollOllama(t0: Long): StrataSnapshot = coroutineScope {
        val psD = async { fetchJson("/api/ps") }
        val verD = async { fetchCachedJson("/api/version") }
        val tagsD = async { fetchCachedJson("/api/tags") }
        val hwD = async { collectHardware() }
        val jobsD = async { fetchJobs() }

        val psRes = psD.await()
        val verRes = verD.await()
        val tagsRes = tagsD.await()
        val (sysfsGpu, gpuSource) = hwD.await()
        val (jobs, jobsOk) = jobsD.await()

        val latencyMs = (monoClockMs() - t0).toDouble().coerceAtLeast(0.0)
        val now = wallClockSec()

        val psData = psRes.data as? JsonObject
        val verData = verRes.data as? JsonObject
        val tagsData = tagsRes.data as? JsonObject

        val hasLiveVersion = verData != null && !verRes.fromCache && verRes.error == null
        if (psData == null && !hasLiveVersion) {
            return@coroutineScope StrataSnapshot(
                serverId = config.id,
                url = baseUrl,
                serverName = config.name,
                backend = BackendType.OLLAMA,
                capabilities = setOf("model_residency"),
                gpuSource = gpuSource,
                connected = false,
                error = psRes.error ?: "Cannot connect to Ollama server",
                sampledAt = now,
                pollLatencyMs = latencyMs,
                sysfsGpu = sysfsGpu,
            )
        }

        val modelsPs = (psData?.get("models") as? JsonArray).orEmpty()
        val loaded = modelsPs.firstOrNull() as? JsonObject

        var modelName = loaded?.get("name")?.asStringOrNull()
            ?: loaded?.get("model")?.asStringOrNull()
            ?: "idle (unloaded)"
        if (modelName == "idle (unloaded)") {
            val firstTag = (tagsData?.get("models") as? JsonArray)?.firstOrNull() as? JsonObject
            if (firstTag != null) {
                modelName = "${firstTag["name"]?.asStringOrNull() ?: "—"} (unloaded)"
            }
        }
        val details = loaded?.get("details") as? JsonObject
        val quant = details?.get("quantization_level")?.asStringOrNull() ?: "—"
        val nCtx = loaded?.get("context_length")?.asIntOrNull()
        val sizeTotal = loaded?.get("size")?.asLongOrNull() ?: 0L
        val sizeVram = loaded?.get("size_vram")?.asLongOrNull() ?: 0L
        val ver = verData?.get("version")?.asStringOrNull() ?: "ollama"

        val caps = if (jobsOk) setOf("model_residency", "jobs") else setOf("model_residency")
        val snap = StrataSnapshot(
            serverId = config.id,
            url = baseUrl,
            serverName = config.name,
            backend = BackendType.OLLAMA,
            capabilities = caps,
            gpuSource = gpuSource,
            connected = true,
            sampledAt = now,
            pollLatencyMs = latencyMs,
            engine = mapOf(
                "model" to modelName,
                "version" to ver,
                "max_context" to nCtx,
                "kv" to quant,
                "drafting" to "none",
                "loaded_models" to modelsPs.size,
                "size_bytes" to sizeTotal,
                "size_vram_bytes" to sizeVram,
            ),
            live = mapOf(
                "state" to if (modelsPs.isNotEmpty()) "ready" else "idle",
                "phase" to if (modelsPs.isNotEmpty()) "loaded" else "",
                "queued" to 0,
                "tok_s" to 0.0,
            ),
            status = mapOf("busy" to false),
            v1Status = mapOf("model" to modelName, "engine" to ver),
            sysfsGpu = sysfsGpu,
            jobs = jobs,
        )
        mergeHostHardware(snap, sysfsGpu)
        updateHistories(snap, sysfsGpu, null)
        snap
    }

    private fun mergeHostHardware(snap: StrataSnapshot, gpu: SysfsGpuInfo?) {
        if (gpu == null) return
        val hw = snap.hardware
        val hws = snap.hardwareStatic
        if (gpu.gpuName != null && hws["gpu_name"] == null) hws["gpu_name"] = gpu.gpuName
        if (gpu.cpuName != null && hws["cpu_name"] == null) hws["cpu_name"] = gpu.cpuName
        if (gpu.cpuCores != null && hws["cores"] == null) hws["cores"] = gpu.cpuCores
        if (gpu.cpuThreads != null && hws["threads"] == null) hws["threads"] = gpu.cpuThreads

        if (gpu.cpuPct != null && hw["cpu"] == null) hw["cpu"] = gpu.cpuPct
        if (gpu.ramUsedBytes != null && hw["ram_used"] == null) hw["ram_used"] = gpu.ramUsedBytes
        if (gpu.ramTotalBytes != null && hw["ram_total"] == null) hw["ram_total"] = gpu.ramTotalBytes
        if (gpu.diskReadMbS != null && hw["disk_read_mb"] == null) hw["disk_read_mb"] = gpu.diskReadMbS
        if (gpu.diskWriteMbS != null && hw["disk_write_mb"] == null) hw["disk_write_mb"] = gpu.diskWriteMbS
        if (gpu.pcieGen != null && hw["gpu_pcie_gen"] == null) hw["gpu_pcie_gen"] = gpu.pcieGen
        if (gpu.pcieWidth != null && hw["gpu_pcie_width"] == null) hw["gpu_pcie_width"] = gpu.pcieWidth

        if (gpu.gttTotalBytes == null) {
            if (gpu.vramUsedBytes != null && hw["gpu_mem_used"] == null) hw["gpu_mem_used"] = gpu.vramUsedBytes
            if (gpu.vramTotalBytes != null && hw["gpu_mem_total"] == null) hw["gpu_mem_total"] = gpu.vramTotalBytes
            if (gpu.gpuBusyPct != null && hw["gpu_util"] == null) hw["gpu_util"] = gpu.gpuBusyPct
            if (gpu.tempC != null && hw["gpu_temp"] == null) hw["gpu_temp"] = gpu.tempC
            if (gpu.powerW != null && hw["gpu_power"] == null) hw["gpu_power"] = gpu.powerW
        }
    }

    private fun mergeRequests(rows: JsonArray) {
        for (elem in rows) {
            val obj = elem as? JsonObject ?: continue
            if (obj["id"]?.asStringOrNull().isNullOrBlank()) continue
            val req = CompletedRequest.fromJsonObject(obj)
            requestsById[req.id] = req
        }
        trimRequests()
    }

    private fun trimRequests() {
        if (requestsById.size <= MAX_REQUEST_HISTORY) return
        val keep = requestsById.values.sortedByDescending { it.time }.take(MAX_REQUEST_HISTORY)
        requestsById.clear()
        for (r in keep) requestsById[r.id] = r
    }

    private fun mergeEvents(events: JsonArray) {
        for (elem in events) {
            val obj = elem as? JsonObject ?: continue
            val seq = obj["seq"]?.asIntOrNull() ?: continue
            eventsBySeq[seq] = ActivityEvent(
                seq = seq,
                at = obj["at"]?.asDoubleOrNull() ?: 0.0,
                requestId = obj["request_id"]?.asStringOrNull() ?: "",
                event = obj["event"]?.asStringOrNull() ?: "",
                outcome = obj["outcome"]?.asStringOrNull(),
            )
        }
        if (eventsBySeq.size > MAX_EVENTS) {
            val keep = eventsBySeq.keys.sorted().takeLast(MAX_EVENTS)
            val map = LinkedHashMap<Int, ActivityEvent>()
            for (k in keep) eventsBySeq[k]?.let { map[k] = it }
            eventsBySeq.clear()
            eventsBySeq.putAll(map)
        }
    }

    private fun updateHistories(snap: StrataSnapshot, gpu: SysfsGpuInfo?, histObj: JsonObject?) {
        val hw = snap.hardware
        val live = snap.live

        if (!seededHistory && histObj != null) {
            seedDeque(histTokS, histObj["tok_s"] as? JsonArray)
            seedDeque(histPrefill, histObj["prefill_tok_s_mean"] as? JsonArray)
            seedDeque(histGpuUtil, histObj["gpu_util"] as? JsonArray)
            seedDeque(histGpuTemp, histObj["gpu_temp"] as? JsonArray)
            seedDeque(histGpuPower, histObj["gpu_power"] as? JsonArray)
            seedDeque(histCpu, histObj["cpu"] as? JsonArray)
            (histObj["ram_used"] as? JsonArray)?.forEach { elem ->
                val v = elem.asDoubleOrNull() ?: return@forEach
                pushCapped(histRamGib, (v / (1024.0 * 1024.0 * 1024.0)).toFloat())
            }
            seededHistory = true
        }

        val tokS = live.doubleVal("tok_s") ?: hw.doubleVal("tok_s") ?: 0.0
        pushCapped(histTokS, max(0.0, tokS).toFloat())

        val prefill = live.doubleVal("prefill_tok_s_mean") ?: hw.doubleVal("prefill_tok_s_mean") ?: 0.0
        pushCapped(histPrefill, max(0.0, prefill).toFloat())

        val gpuUtil = gpu?.gpuBusyPct ?: hw.doubleVal("gpu_util")
        if (gpuUtil != null) pushCapped(histGpuUtil, max(0.0, gpuUtil).toFloat())

        val gpuTemp = gpu?.tempC ?: hw.doubleVal("gpu_temp")
        if (gpuTemp != null) pushCapped(histGpuTemp, max(0.0, gpuTemp).toFloat())

        val gpuPower = gpu?.powerW ?: hw.doubleVal("gpu_power")
        if (gpuPower != null) pushCapped(histGpuPower, max(0.0, gpuPower).toFloat())

        val cpu = hw.doubleVal("cpu")
        if (cpu != null) pushCapped(histCpu, max(0.0, cpu).toFloat())

        val ramUsed = hw.doubleVal("ram_used")
        if (ramUsed != null) pushCapped(histRamGib, (ramUsed / (1024.0 * 1024.0 * 1024.0)).toFloat())

        when {
            gpu?.gttUsedBytes != null ->
                pushCapped(histGttGib, (gpu.gttUsedBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat())
            gpu?.vramUsedBytes != null && (gpu.vramTotalBytes ?: 0L) > 2L * 1024 * 1024 * 1024 ->
                pushCapped(histGttGib, (gpu.vramUsedBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat())
        }
    }

    private fun seedDeque(target: ArrayDeque<Float>, values: JsonArray?) {
        values?.forEach { elem ->
            val v = elem.asDoubleOrNull() ?: return@forEach
            pushCapped(target, max(0.0, v).toFloat())
        }
    }

    private fun pushCapped(target: ArrayDeque<Float>, value: Float) {
        if (target.size >= MAX_HISTORY_POINTS) target.removeFirst()
        target.addLast(value)
    }

    private fun attachBuffers(snap: StrataSnapshot): StrataSnapshot = snap.copy(
        completedRequests = requestsById.values.sortedByDescending { it.time },
        events = eventsBySeq.keys.sortedDescending().mapNotNull { eventsBySeq[it] },
        histTokS = histTokS.toList(),
        histPrefillTokS = histPrefill.toList(),
        histGpuUtil = histGpuUtil.toList(),
        histGpuTemp = histGpuTemp.toList(),
        histGpuPower = histGpuPower.toList(),
        histRamGib = histRamGib.toList(),
        histGttGib = histGttGib.toList(),
        histCpu = histCpu.toList(),
    )

    private suspend fun collectHardware(): Pair<SysfsGpuInfo?, String> {
        if (agentUrl == null) return null to "api"
        val res = fetchTextFrom(agentHttpClient, "$agentUrl/gpu", gpuAgentToken)
        val raw = res.data ?: return null to "api"
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null to "api"
        val info = SysfsGpuInfo.fromJsonObject(obj) ?: return null to "api"
        return info to "gpu-agent"
    }

    private fun fetchJobs(): Pair<List<JobRecord>, Boolean> {
        val nowMs = monoClockMs()
        val targetClient: OkHttpClient
        val targetUrl: String
        val token: String?
        if (jobsUrl != null) {
            targetClient = jobsHttpClient
            targetUrl = "$jobsUrl/_strata/jobs"
            token = jobsToken ?: apiKey
        } else {
            if (!jobsDetected && nowMs < jobsProbeBackoffUntilMs) {
                return emptyList<JobRecord>() to false
            }
            targetClient = httpClient
            targetUrl = "$baseUrl/_strata/jobs"
            token = jobsToken ?: apiKey
        }

        val res = fetchTextFrom(targetClient, targetUrl, token, "/_strata/jobs")
        val raw = res.data
        if (raw != null) {
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            if (obj != null && obj["service"]?.asStringOrNull() == "strata-job-proxy") {
                jobsDetected = true
                jobsProbeBackoffUntilMs = 0L
                val active = (obj["active"] as? JsonArray)?.mapNotNull { elem ->
                    (elem as? JsonObject)?.let { JobRecord.fromJsonObject(it) }
                }.orEmpty()
                val recent = (obj["recent"] as? JsonArray)?.mapNotNull { elem ->
                    (elem as? JsonObject)?.let { JobRecord.fromJsonObject(it) }
                }.orEmpty()
                return (active + recent) to true
            }
        }

        if (jobsUrl == null) {
            jobsDetected = false
            jobsProbeBackoffUntilMs = nowMs + metaTtlMs
        }
        return emptyList<JobRecord>() to false
    }

    private fun fetchCachedJson(path: String): FetchResult<JsonElement> {
        val nowMs = monoClockMs()
        val cached = metaCache[path]
        if (cached != null && (nowMs - cached.first) < metaTtlMs) {
            return FetchResult(data = cached.second, fromCache = true)
        }
        val res = fetchJson(path)
        if (res.data != null) {
            metaCache[path] = nowMs to res.data
            return res
        }
        if (cached != null) {
            return FetchResult(data = cached.second, error = res.error, fromCache = true)
        }
        return res
    }

    private fun fetchJson(path: String): FetchResult<JsonElement> {
        val textRes = fetchText(path)
        val body = textRes.data ?: return FetchResult(error = textRes.error, code = textRes.code)
        return try {
            val elem = json.parseToJsonElement(body)
            if (elem is JsonObject || elem is JsonArray) {
                FetchResult(data = elem, code = textRes.code)
            } else {
                FetchResult(error = "$path: unexpected JSON type", code = textRes.code)
            }
        } catch (exc: Exception) {
            FetchResult(error = "$path: invalid JSON (${exc.message})", code = textRes.code)
        }
    }

    private fun fetchText(path: String): FetchResult<String> =
        fetchTextFrom(httpClient, "$baseUrl$path", apiKey, path)

    private fun fetchTextFrom(
        client: OkHttpClient,
        fullUrl: String,
        bearerToken: String?,
        label: String = fullUrl,
    ): FetchResult<String> {
        val reqBuilder = Request.Builder().url(fullUrl).get()
        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $bearerToken")
        }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) {
                    FetchResult(error = "$label: HTTP ${resp.code}", code = resp.code)
                } else {
                    FetchResult(data = body, code = resp.code)
                }
            }
        } catch (exc: IOException) {
            FetchResult(error = "$label: ${exc.message ?: exc.javaClass.simpleName}")
        } catch (exc: IllegalArgumentException) {
            FetchResult(error = "$label: invalid URL (${exc.message})")
        }
    }

    companion object {
        fun defaultHttpClient(timeoutMs: Long): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 500L, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
