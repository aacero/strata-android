package io.github.aacero.strata.data.config

import io.github.aacero.strata.data.model.ServerConfig
import java.util.Locale

/**
 * Serializes configured servers and polling interval to a TOML string compatible
 * with both `strata-android` and desktop `strata-tui` (`~/.config/strata-tui/servers.toml`).
 *
 * Bearer tokens live in Android Keystore and are intentionally excluded from exports.
 */
object TomlServerExporter {
    fun export(servers: List<ServerConfig>, intervalSec: Float): String = buildString {
        appendLine("# Exported from strata-android")
        appendLine("# Note: Bearer tokens are stored encrypted in Android Keystore and omitted here.")
        appendLine(String.format(Locale.US, "interval = %.1f", intervalSec))
        for (srv in servers) {
            appendLine()
            appendLine("[[servers]]")
            appendLine("name = ${quote(srv.name)}")
            appendLine("url = ${quote(srv.url)}")
            appendLine("backend = ${quote(srv.backend.key)}")
            srv.gpuAgentUrl?.takeIf { it.isNotBlank() }?.let {
                appendLine("gpu_agent = ${quote(it)}")
            }
            srv.jobsUrl?.takeIf { it.isNotBlank() }?.let {
                appendLine("jobs_url = ${quote(it)}")
            }
            if (srv.hasApiKey) {
                appendLine("# api_key_env = \"INFERENCE_API_KEY\"  # configure token in-app or via env/file")
            }
            if (srv.hasGpuAgentToken) {
                appendLine("# gpu_agent_token_env = \"GPU_TOKEN\"  # configure token in-app or via env/file")
            }
            if (srv.hasJobsToken) {
                appendLine("# jobs_token_env = \"STRATA_JOBS_TOKEN\"  # configure token in-app or via env/file")
            }
        }
    }

    private fun quote(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return "\"$escaped\""
    }
}
