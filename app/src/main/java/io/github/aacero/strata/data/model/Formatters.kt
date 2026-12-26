package io.github.aacero.strata.data.model

import java.net.URI
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object Formatters {
    private val clockFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }

    fun fmtBytesGib(numBytes: Number?, decimals: Int = 1): String {
        if (numBytes == null) return "—"
        val gib = numBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.${decimals}f GiB", gib)
    }

    fun fmtMibAuto(mib: Number?): String {
        if (mib == null) return "—"
        val v = mib.toDouble()
        return if (v >= 1024.0) {
            String.format(Locale.US, "%.1f GiB", v / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MiB", v)
        }
    }

    fun fmtBytesShort(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MiB", bytes.toDouble() / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KiB", bytes.toDouble() / 1024.0)
        else -> "$bytes B"
    }

    fun fmtCompactInt(n: Number?): String {
        if (n == null) return "—"
        val v = n.toDouble()
        return when {
            abs(v) >= 1_000_000 -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
            abs(v) >= 10_000 -> String.format(Locale.US, "%.1fK", v / 1_000.0)
            else -> NumberFormat.getIntegerInstance(Locale.US).format(v.roundToLong())
        }
    }

    fun fmtInt(n: Number?): String {
        if (n == null) return "—"
        return NumberFormat.getIntegerInstance(Locale.US).format(n.toLong())
    }

    fun fmtClock(ts: Double?): String {
        if (ts == null || ts <= 0.0) return "—"
        return clockFormat.get()!!.format(Date((ts * 1000.0).toLong()))
    }

    fun fmtDuration(seconds: Double?): String {
        if (seconds == null) return "—"
        val s = seconds.coerceAtLeast(0.0)
        if (s < 60.0) return String.format(Locale.US, "%.1fs", s)
        val total = s.toLong()
        val m = total / 60
        val rem = total % 60
        if (m < 60) return String.format(Locale.US, "%dm %02ds", m, rem)
        val h = m / 60
        val mr = m % 60
        if (h < 24) return String.format(Locale.US, "%dh %02dm", h, mr)
        val d = h / 24
        val hr = h % 24
        return "${d}d ${hr}h"
    }

    fun fmtAge(ts: Double?, now: Double): String {
        if (ts == null || ts <= 0.0) return "—"
        val diff = (now - ts).coerceAtLeast(0.0)
        return when {
            diff < 60.0 -> "${diff.toInt()}s"
            diff < 3600.0 -> "${(diff / 60.0).toInt()}m"
            diff < 86400.0 -> String.format(Locale.US, "%.1fh", diff / 3600.0)
            else -> String.format(Locale.US, "%.1fd", diff / 86400.0)
        }
    }

    fun fmtCtx(ctx: Int?): String {
        if (ctx == null || ctx <= 0) return "—"
        return if (ctx % 1024 == 0) "${ctx / 1024}K" else fmtInt(ctx)
    }

    fun inferServerName(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        val host = uri?.host ?: url
        if (host == "127.0.0.1" || host == "localhost" || host == "::1") {
            val port = uri?.port ?: -1
            return if (port > 0 && port != 8081) "local:$port" else "local"
        }
        if (host.endsWith(".ts.net", ignoreCase = true)) {
            return host.substringBefore('.').ifBlank { host }
        }
        return host
    }

    fun gpuSourceShort(src: String): String = when (src) {
        "sysfs" -> "sysfs"
        "gpu-agent" -> "agent"
        "strata" -> "api"
        "nvidia-smi" -> "nv-smi"
        "host" -> "host"
        else -> src
    }

    fun gpuSourceLabel(src: String): String = when (src) {
        "sysfs" -> "local sysfs"
        "gpu-agent" -> "gpu-agent"
        "strata" -> "strata api"
        "nvidia-smi" -> "nvidia-smi"
        "host" -> "host /proc"
        "api" -> "engine api"
        else -> src
    }

    fun validateHttpsUrl(raw: String, label: String = "URL"): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "$label is required"
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return "Invalid $label syntax"
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http") {
            return "$label must use https:// (use `tailscale serve --bg --https=443 http://127.0.0.1:8081`)"
        }
        if (scheme != "https") {
            return "$label must start with https://"
        }
        if (uri.host.isNullOrBlank()) {
            return "$label is missing a hostname"
        }
        return null
    }
}
