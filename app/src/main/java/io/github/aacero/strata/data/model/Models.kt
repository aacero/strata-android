package io.github.aacero.strata.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.UUID

const val APP_ACRONYM = "Server Telemetry, Runtime & AI Throughput Analyzer"

val STRATA_DEFAULT_CAPS: Set<String> = setOf(
    "tail",
    "conv_cache",
    "expert_cache",
    "speculation",
    "events",
    "thinking",
)

val POLL_INTERVALS_SEC: List<Float> = listOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 30.0f)

@Serializable
enum class BackendType(val key: String, val displayLabel: String) {
    @SerialName("auto") AUTO("auto", "Auto"),
    @SerialName("strata") STRATA("strata", "STRATA"),
    @SerialName("llamacpp") LLAMACPP("llamacpp", "llama.cpp"),
    @SerialName("vllm") VLLM("vllm", "vLLM"),
    @SerialName("ollama") OLLAMA("ollama", "Ollama");

    companion object {
        fun fromKey(raw: String?): BackendType {
            if (raw.isNullOrBlank()) return AUTO
            return when (raw.trim().lowercase()) {
                "auto" -> AUTO
                "strata" -> STRATA
                "llamacpp", "llama.cpp", "llama-server", "llama" -> LLAMACPP
                "vllm", "sglang" -> VLLM
                "ollama" -> OLLAMA
                else -> throw IllegalArgumentException(
                    "Unknown backend '$raw'; expected one of: auto, strata, llamacpp, vllm, ollama"
                )
            }
        }
    }
}

@Serializable
data class ServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val backend: BackendType = BackendType.AUTO,
    val gpuAgentUrl: String? = null,
    val jobsUrl: String? = null,
    val hasApiKey: Boolean = false,
    val hasGpuAgentToken: Boolean = false,
    val hasJobsToken: Boolean = false,
)

@Serializable
data class SysfsGpuInfo(
    val card: String = "",
    @SerialName("gtt_used_bytes") val gttUsedBytes: Long? = null,
    @SerialName("gtt_total_bytes") val gttTotalBytes: Long? = null,
    @SerialName("vram_used_bytes") val vramUsedBytes: Long? = null,
    @SerialName("vram_total_bytes") val vramTotalBytes: Long? = null,
    @SerialName("gpu_busy_pct") val gpuBusyPct: Double? = null,
    @SerialName("temp_c") val tempC: Double? = null,
    @SerialName("power_w") val powerW: Double? = null,
    @SerialName("sclk_mhz") val sclkMhz: Double? = null,
    @SerialName("link_speed") val linkSpeed: String? = null,
    @SerialName("link_width") val linkWidth: Int? = null,
    @SerialName("gpu_name") val gpuName: String? = null,
    @SerialName("cpu_name") val cpuName: String? = null,
    @SerialName("cpu_pct") val cpuPct: Double? = null,
    @SerialName("cpu_cores") val cpuCores: Int? = null,
    @SerialName("cpu_threads") val cpuThreads: Int? = null,
    @SerialName("ram_used_bytes") val ramUsedBytes: Long? = null,
    @SerialName("ram_total_bytes") val ramTotalBytes: Long? = null,
    @SerialName("disk_read_mb_s") val diskReadMbS: Double? = null,
    @SerialName("disk_write_mb_s") val diskWriteMbS: Double? = null,
    @SerialName("pcie_gen") val pcieGen: Int? = null,
    @SerialName("pcie_width") val pcieWidth: Int? = null,
) {
    companion object {
        fun fromJsonObject(obj: JsonObject): SysfsGpuInfo? {
            if (obj["available"]?.asBoolOrNull() == false) return null
            return SysfsGpuInfo(
                card = obj["card"]?.asStringOrNull() ?: "",
                gttUsedBytes = obj["gtt_used_bytes"]?.asLongOrNull(),
                gttTotalBytes = obj["gtt_total_bytes"]?.asLongOrNull(),
                vramUsedBytes = obj["vram_used_bytes"]?.asLongOrNull(),
                vramTotalBytes = obj["vram_total_bytes"]?.asLongOrNull(),
                gpuBusyPct = obj["gpu_busy_pct"]?.asDoubleOrNull(),
                tempC = obj["temp_c"]?.asDoubleOrNull(),
                powerW = obj["power_w"]?.asDoubleOrNull(),
                sclkMhz = obj["sclk_mhz"]?.asDoubleOrNull(),
                linkSpeed = obj["link_speed"]?.asStringOrNull(),
                linkWidth = obj["link_width"]?.asIntOrNull(),
                gpuName = obj["gpu_name"]?.asStringOrNull(),
                cpuName = obj["cpu_name"]?.asStringOrNull(),
                cpuPct = obj["cpu_pct"]?.asDoubleOrNull(),
                cpuCores = obj["cpu_cores"]?.asIntOrNull(),
                cpuThreads = obj["cpu_threads"]?.asIntOrNull(),
                ramUsedBytes = obj["ram_used_bytes"]?.asLongOrNull(),
                ramTotalBytes = obj["ram_total_bytes"]?.asLongOrNull(),
                diskReadMbS = obj["disk_read_mb_s"]?.asDoubleOrNull(),
                diskWriteMbS = obj["disk_write_mb_s"]?.asDoubleOrNull(),
                pcieGen = obj["pcie_gen"]?.asIntOrNull(),
                pcieWidth = obj["pcie_width"]?.asIntOrNull(),
            )
        }
    }
}

data class SlotInfo(
    val id: Int,
    val nCtx: Int = 0,
    val isProcessing: Boolean = false,
    val idTask: Int? = null,
    val promptTokens: Int = 0,
    val promptProcessed: Int = 0,
    val promptCached: Int = 0,
    val decoded: Int = 0,
    val remain: Int = -1,
    val speculative: Boolean = false,
)

sealed interface RequestItem {
    val id: String
}

data class ActiveRequest(
    override val id: String,
    val state: String,
    val queuedAt: Double? = null,
    val admittedAt: Double? = null,
    val promptTokens: Int? = null,
    val firstEngineTokenS: Double? = null,
    val generated: Int? = null,
    val promptRead: Int? = null,
) : RequestItem

data class CompletedRequest(
    override val id: String,
    val time: Double,
    val durationS: Double = 0.0,
    val finish: String = "",
    val promptTokens: Int = 0,
    val reused: Int = 0,
    val outputTokens: Int = 0,
    val firstEngineTokenS: Double? = null,
    val promptTotal: Int? = null,
    val promptRead: Int? = null,
    val reasoningRecoveries: Int = 0,
    val reasoningRepeatCoverage: Double = 0.0,
    val engineGenerated: Int? = null,
    val promptMs: Double? = null,
    val decodeMs: Double? = null,
    val decodeTokS: Double? = null,
    val hitRate: Double? = null,
    val pcieShare: Double? = null,
    val ramBlobs: Int? = null,
    val fileBlobs: Int? = null,
    val fileMb: Double? = null,
    val draftsOffered: Int = 0,
    val draftsAccepted: Int = 0,
) : RequestItem {
    val startedAt: Double?
        get() = if (time > 0.0) (time - durationS.coerceAtLeast(0.0)).coerceAtLeast(0.0) else null

    val reusePct: Double?
        get() = if (promptTokens > 0) ((reused.toDouble() / promptTokens) * 100.0).coerceAtMost(100.0) else null

    val prefillTokS: Double?
        get() {
            val read = promptRead ?: (promptTokens - reused).coerceAtLeast(0)
            return if (promptMs != null && promptMs > 0.0 && read > 0) read / (promptMs / 1000.0) else null
        }

    val draftAcceptPct: Double?
        get() = if (draftsOffered > 0) (draftsAccepted.toDouble() / draftsOffered) * 100.0 else null

    companion object {
        fun fromJsonObject(obj: JsonObject): CompletedRequest = CompletedRequest(
            id = obj["id"]?.asStringOrNull() ?: "?",
            time = obj["time"]?.asDoubleOrNull() ?: 0.0,
            durationS = obj["duration_s"]?.asDoubleOrNull() ?: 0.0,
            finish = obj["finish"]?.asStringOrNull() ?: "",
            promptTokens = obj["prompt_tokens"]?.asIntOrNull() ?: 0,
            reused = obj["reused"]?.asIntOrNull() ?: 0,
            outputTokens = obj["output_tokens"]?.asIntOrNull() ?: 0,
            firstEngineTokenS = obj["first_engine_token_s"]?.asDoubleOrNull(),
            promptTotal = obj["prompt_total"]?.asIntOrNull(),
            promptRead = obj["prompt_read"]?.asIntOrNull(),
            reasoningRecoveries = obj["reasoning_recoveries"]?.asIntOrNull() ?: 0,
            reasoningRepeatCoverage = obj["reasoning_repeat_coverage"]?.asDoubleOrNull() ?: 0.0,
            engineGenerated = obj["engine_generated"]?.asIntOrNull(),
            promptMs = obj["prompt_ms"]?.asDoubleOrNull(),
            decodeMs = obj["decode_ms"]?.asDoubleOrNull(),
            decodeTokS = obj["decode_tok_s"]?.asDoubleOrNull(),
            hitRate = obj["hit_rate"]?.asDoubleOrNull(),
            pcieShare = obj["pcie_share"]?.asDoubleOrNull(),
            ramBlobs = obj["ram_blobs"]?.asIntOrNull(),
            fileBlobs = obj["file_blobs"]?.asIntOrNull(),
            fileMb = obj["file_mb"]?.asDoubleOrNull(),
            draftsOffered = obj["drafts_offered"]?.asIntOrNull() ?: 0,
            draftsAccepted = obj["drafts_accepted"]?.asIntOrNull() ?: 0,
        )
    }
}

data class JobRecord(
    override val id: String,
    val state: String, // "running" | "done" | "error" | "cancelled"
    val method: String = "POST",
    val path: String = "",
    val startedAt: Double = 0.0,
    val finishedAt: Double? = null,
    val durationS: Double? = null,
    val firstByteS: Double? = null,
    val clientIp: String? = null,
    val clientHost: String? = null,
    val clientUser: String? = null,
    val userAgent: String? = null,
    val model: String? = null,
    val stream: Boolean = false,
    val promptPreview: String? = null,
    val statusCode: Int? = null,
    val finishReason: String? = null,
    val promptTokens: Int? = null,
    val reusedTokens: Int? = null,
    val outputTokens: Int? = null,
    val decodeTokS: Double? = null,
    val bytesIn: Long = 0L,
    val bytesOut: Long = 0L,
    val error: String? = null,
) : RequestItem {
    val clientLabel: String
        get() = clientHost?.takeIf { it.isNotBlank() }
            ?: clientIp?.takeIf { it.isNotBlank() }
            ?: "—"

    val reusePct: Double?
        get() {
            val pt = promptTokens
            val rt = reusedTokens
            return if (pt != null && pt > 0 && rt != null) {
                ((rt.toDouble() / pt) * 100.0).coerceAtMost(100.0)
            } else null
        }

    val shortUa: String
        get() = userAgent?.takeIf { it.isNotBlank() }?.substringBefore(' ')?.take(24) ?: ""

    companion object {
        fun fromJsonObject(obj: JsonObject): JobRecord = JobRecord(
            id = obj["id"]?.asStringOrNull() ?: "?",
            state = obj["state"]?.asStringOrNull() ?: "done",
            method = obj["method"]?.asStringOrNull() ?: "POST",
            path = obj["path"]?.asStringOrNull() ?: "",
            startedAt = obj["started_at"]?.asDoubleOrNull() ?: 0.0,
            finishedAt = obj["finished_at"]?.asDoubleOrNull(),
            durationS = obj["duration_s"]?.asDoubleOrNull(),
            firstByteS = obj["first_byte_s"]?.asDoubleOrNull(),
            clientIp = obj["client_ip"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            clientHost = obj["client_host"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            clientUser = obj["client_user"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            userAgent = obj["user_agent"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            model = obj["model"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            stream = obj["stream"]?.asBoolOrNull() ?: false,
            promptPreview = obj["prompt_preview"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            statusCode = obj["status_code"]?.asIntOrNull(),
            finishReason = obj["finish_reason"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
            promptTokens = obj["prompt_tokens"]?.asIntOrNull(),
            reusedTokens = obj["reused_tokens"]?.asIntOrNull(),
            outputTokens = obj["output_tokens"]?.asIntOrNull(),
            decodeTokS = obj["decode_tok_s"]?.asDoubleOrNull(),
            bytesIn = obj["bytes_in"]?.asLongOrNull() ?: 0L,
            bytesOut = obj["bytes_out"]?.asLongOrNull() ?: 0L,
            error = obj["error"]?.asStringOrNull()?.takeIf { it.isNotBlank() },
        )
    }
}

data class ActivityEvent(
    val seq: Int,
    val at: Double,
    val requestId: String,
    val event: String,
    val outcome: String? = null,
)

data class StrataSnapshot(
    val serverId: String = "",
    val url: String,
    val serverName: String = "",
    val backend: BackendType = BackendType.STRATA,
    val capabilities: Set<String> = STRATA_DEFAULT_CAPS,
    val gpuSource: String = "strata",
    val connected: Boolean = false,
    val error: String? = null,
    val sampledAt: Double = 0.0,
    val pollLatencyMs: Double = 0.0,

    // Normalized sections matching strata-tui
    val engine: Map<String, Any?> = emptyMap(),
    val live: Map<String, Any?> = emptyMap(),
    val status: Map<String, Any?> = emptyMap(),
    val v1Status: Map<String, Any?> = emptyMap(),
    val conversationCache: Map<String, Any?> = emptyMap(),
    val totals: Map<String, Any?> = emptyMap(),
    val hardware: MutableMap<String, Any?> = mutableMapOf(),
    val hardwareStatic: MutableMap<String, Any?> = mutableMapOf(),
    val work: Map<String, Any?> = emptyMap(),

    val sysfsGpu: SysfsGpuInfo? = null,

    val slots: List<SlotInfo> = emptyList(),
    val activeRequests: List<ActiveRequest> = emptyList(),
    val completedRequests: List<CompletedRequest> = emptyList(),
    val jobs: List<JobRecord> = emptyList(),
    val events: List<ActivityEvent> = emptyList(),

    val histTokS: List<Float> = emptyList(),
    val histPrefillTokS: List<Float> = emptyList(),
    val histGpuUtil: List<Float> = emptyList(),
    val histGpuTemp: List<Float> = emptyList(),
    val histGpuPower: List<Float> = emptyList(),
    val histRamGib: List<Float> = emptyList(),
    val histGttGib: List<Float> = emptyList(),
    val histCpu: List<Float> = emptyList(),
) {
    fun hasCap(cap: String): Boolean = cap in capabilities

    val isBusy: Boolean
        get() {
            val state = (live["state"]?.toString() ?: if (status.boolVal("busy")) "generating" else "idle").lowercase()
            return state != "idle" && state != "ready" || status.boolVal("busy")
        }

    val modelName: String
        get() = engine["model"]?.toString()?.takeIf { it.isNotBlank() }
            ?: v1Status["model"]?.toString()?.takeIf { it.isNotBlank() }
            ?: "—"
}

// Helper extensions for flexible JsonElement & Map extraction
fun JsonElement.asDoubleOrNull(): Double? = runCatching {
    val p = jsonPrimitive
    if (p.isString) p.content.toDoubleOrNull() else p.doubleOrNull
}.getOrNull()

fun JsonElement.asIntOrNull(): Int? = runCatching {
    val p = jsonPrimitive
    if (p.isString) p.content.toIntOrNull() else (p.intOrNull ?: p.doubleOrNull?.toInt())
}.getOrNull()

fun JsonElement.asLongOrNull(): Long? = runCatching {
    val p = jsonPrimitive
    if (p.isString) p.content.toLongOrNull() else (p.longOrNull ?: p.doubleOrNull?.toLong())
}.getOrNull()

fun JsonElement.asBoolOrNull(): Boolean? = runCatching {
    jsonPrimitive.booleanOrNull
}.getOrNull()

fun JsonElement.asStringOrNull(): String? = runCatching {
    val p = jsonPrimitive
    if (p.content == "null" && !p.isString) null else p.content
}.getOrNull()

fun Map<String, Any?>.doubleVal(key: String): Double? = when (val v = this[key]) {
    is Number -> v.toDouble()
    is String -> v.toDoubleOrNull()
    else -> null
}

fun Map<String, Any?>.intVal(key: String): Int? = when (val v = this[key]) {
    is Boolean -> null
    is Number -> v.toInt()
    is String -> v.toIntOrNull()
    else -> null
}

fun Map<String, Any?>.longVal(key: String): Long? = when (val v = this[key]) {
    is Boolean -> null
    is Number -> v.toLong()
    is String -> v.toLongOrNull()
    else -> null
}

fun Map<String, Any?>.boolVal(key: String): Boolean = when (val v = this[key]) {
    is Boolean -> v
    is String -> v.equals("true", ignoreCase = true)
    is Number -> v.toInt() != 0
    else -> false
}

fun Map<String, Any?>.strVal(key: String): String? = this[key]?.toString()?.takeIf { it.isNotEmpty() }

fun JsonObject.toAnyMap(): MutableMap<String, Any?> {
    val out = LinkedHashMap<String, Any?>(size)
    for ((k, v) in this) {
        out[k] = v.toAnyValue()
    }
    return out
}

private fun JsonElement.toAnyValue(): Any? = when (this) {
    is kotlinx.serialization.json.JsonNull -> null
    is kotlinx.serialization.json.JsonPrimitive -> {
        if (isString) content
        else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
    }
    is JsonObject -> toAnyMap()
    is kotlinx.serialization.json.JsonArray -> map { it.toAnyValue() }
}
