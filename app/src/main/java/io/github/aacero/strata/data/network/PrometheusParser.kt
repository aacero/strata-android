package io.github.aacero.strata.data.network

/**
 * Parses Prometheus text exposition format into `{metric_name: sum_value}`.
 * Mirrors `parse_prometheus_metrics` in strata-tui's `client.py`.
 */
object PrometheusParser {
    private val lineRegex = Regex(
        """^([a-zA-Z_:][a-zA-Z0-9_:]*)(?:\{[^}]*\})?\s+([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?|[+-]?[Ii]nf|[Nn]a[Nn])(?:\s+\d+)?$"""
    )

    fun parse(text: String): Map<String, Double> {
        val metrics = LinkedHashMap<String, Double>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val name = match.groupValues[1]
            val valStr = match.groupValues[2]
            val value = when (valStr.lowercase()) {
                "inf", "+inf" -> Double.POSITIVE_INFINITY
                "-inf" -> Double.NEGATIVE_INFINITY
                "nan" -> continue
                else -> valStr.toDoubleOrNull() ?: continue
            }
            if (value.isNaN()) continue
            metrics[name] = (metrics[name] ?: 0.0) + value
        }
        return metrics
    }
}
