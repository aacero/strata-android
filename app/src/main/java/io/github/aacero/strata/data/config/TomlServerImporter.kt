package io.github.aacero.strata.data.config

import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.Formatters
import io.github.aacero.strata.data.model.ServerConfig

data class TomlImportResult(
    val servers: List<ServerConfig>,
    val intervalSec: Float? = null,
    val warnings: List<String> = emptyList(),
)

/**
 * Lightweight parser for the `[[servers]]` subset of strata-tui's `servers.toml`.
 */
object TomlServerImporter {
    fun parse(content: String): TomlImportResult {
        val warnings = mutableListOf<String>()
        var intervalSec: Float? = null
        val rawBlocks = mutableListOf<MutableMap<String, String>>()
        var currentBlock: MutableMap<String, String>? = null

        for ((lineIdx, rawLine) in content.lines().withIndex()) {
            val line = stripComment(rawLine).trim()
            if (line.isEmpty()) continue

            if (line == "[[servers]]") {
                currentBlock = mutableMapOf()
                rawBlocks.add(currentBlock)
                continue
            }
            if (line.startsWith("[")) {
                currentBlock = null
                continue
            }

            val eq = line.indexOf('=')
            if (eq <= 0) {
                warnings.add("Line ${lineIdx + 1}: ignored unrecognized entry")
                continue
            }
            val key = line.substring(0, eq).trim()
            val value = unquote(line.substring(eq + 1).trim())

            if (currentBlock == null) {
                if (key == "interval") {
                    intervalSec = value.toFloatOrNull()?.coerceIn(0.5f, 30.0f)
                }
            } else {
                currentBlock[key] = value
            }
        }

        val servers = mutableListOf<ServerConfig>()
        for ((idx, map) in rawBlocks.withIndex()) {
            val url = map["url"]?.trim()?.trimEnd('/')
            if (url.isNullOrEmpty()) {
                warnings.add("servers[$idx]: missing 'url', skipped")
                continue
            }
            val name = map["name"]?.trim()?.takeIf { it.isNotEmpty() }
                ?: Formatters.inferServerName(url)
            val backend = runCatching { BackendType.fromKey(map["backend"]) }
                .getOrElse {
                    warnings.add("[$name]: unknown backend '${map["backend"]}', using auto")
                    BackendType.AUTO
                }
            val gpuAgent = map["gpu_agent"]?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            val jobsUrl = map["jobs_url"]?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

            if (url.startsWith("http://", ignoreCase = true)) {
                warnings.add("[$name]: uses http:// — strata-android is HTTPS-only (update to https:// via `tailscale serve`)")
            }
            if (gpuAgent != null && gpuAgent.startsWith("http://", ignoreCase = true)) {
                warnings.add("[$name]: gpu_agent uses http:// — update to https:// via `tailscale serve`")
            }
            if (jobsUrl != null && jobsUrl.startsWith("http://", ignoreCase = true)) {
                warnings.add("[$name]: jobs_url uses http:// — update to https:// via `tailscale serve`")
            }
            if (!map["api_key_env"].isNullOrBlank() || !map["api_key_file"].isNullOrBlank()) {
                warnings.add("[$name]: api_key_env/file ignored — enter Bearer token in Settings")
            }
            if (!map["gpu_agent_token_env"].isNullOrBlank()) {
                warnings.add("[$name]: gpu_agent_token_env ignored — enter agent token in Settings")
            }
            if (!map["jobs_token_env"].isNullOrBlank() || !map["jobs_token_file"].isNullOrBlank()) {
                warnings.add("[$name]: jobs_token_env/file ignored — enter jobs-proxy token in Settings")
            }

            servers.add(
                ServerConfig(
                    name = name,
                    url = url,
                    backend = backend,
                    gpuAgentUrl = gpuAgent,
                    jobsUrl = jobsUrl,
                )
            )
        }

        if (servers.isEmpty()) {
            throw IllegalArgumentException("No valid [[servers]] entries found in TOML")
        }

        return TomlImportResult(
            servers = servers,
            intervalSec = intervalSec,
            warnings = warnings,
        )
    }

    private fun stripComment(line: String): String {
        var inSingle = false
        var inDouble = false
        var escaped = false
        for (i in line.indices) {
            val c = line[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inDouble) {
                escaped = true
                continue
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble
            } else if (c == '#' && !inSingle && !inDouble) {
                return line.substring(0, i)
            }
        }
        return line
    }

    private fun unquote(value: String): String {
        if (value.length >= 2) {
            if (value.startsWith('"') && value.endsWith('"')) {
                return value.substring(1, value.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
            }
            if (value.startsWith('\'') && value.endsWith('\'')) {
                return value.substring(1, value.length - 1)
            }
        }
        return value
    }
}
