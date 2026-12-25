package io.github.aacero.strata

import io.github.aacero.strata.data.network.PrometheusParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrometheusParserTest {
    @Test
    fun parsesCommentsLabelsSciNotationAndSumsSeries() {
        val text = """
            # HELP vllm:num_requests_running Number of running requests
            # TYPE vllm:num_requests_running gauge
            vllm:num_requests_running{model="qwen",engine="0"} 2
            vllm:num_requests_running{model="qwen",engine="1"} 3
            vllm:generation_tokens_total 1.5e3
            llamacpp:gpu_cache NaN
            llamacpp:prompt_tokens_total 420 1700000000
            
            bad line without value
        """.trimIndent()

        val parsed = PrometheusParser.parse(text)
        assertEquals(5.0, parsed["vllm:num_requests_running"]!!, 0.001)
        assertEquals(1500.0, parsed["vllm:generation_tokens_total"]!!, 0.001)
        assertEquals(420.0, parsed["llamacpp:prompt_tokens_total"]!!, 0.001)
        assertFalse(parsed.containsKey("llamacpp:gpu_cache"))
        assertTrue(parsed.size == 3)
    }
}
