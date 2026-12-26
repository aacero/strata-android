package io.github.aacero.strata

import io.github.aacero.strata.data.config.TomlServerImporter
import io.github.aacero.strata.data.model.BackendType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TomlServerImporterTest {
    @Test
    fun parsesServersExampleTomlAndEmitsWarnings() {
        val sample = """
            # Example config
            interval = 2.0

            [[servers]]
            name = "strix-01"
            url = "https://strix-01.tailnet.ts.net/"
            backend = "strata" # inline comment
            gpu_agent = "https://strix-01.tailnet.ts.net:8443"
            api_key_env = "INFERENCE_API_KEY"

            [[servers]]
            name = "legacy-http"
            url = "http://100.64.0.11:8081"
            backend = "llama.cpp"
            jobs_url = "http://100.64.0.11:8082"
            jobs_token_env = "STRATA_JOBS_TOKEN"
        """.trimIndent()

        val result = TomlServerImporter.parse(sample)
        assertEquals(2.0f, result.intervalSec)
        assertEquals(2, result.servers.size)

        val s1 = result.servers[0]
        assertEquals("strix-01", s1.name)
        assertEquals("https://strix-01.tailnet.ts.net", s1.url)
        assertEquals(BackendType.STRATA, s1.backend)
        assertEquals("https://strix-01.tailnet.ts.net:8443", s1.gpuAgentUrl)

        val s2 = result.servers[1]
        assertEquals(BackendType.LLAMACPP, s2.backend)
        assertEquals("http://100.64.0.11:8082", s2.jobsUrl)

        assertTrue(result.warnings.any { it.contains("api_key_env") })
        assertTrue(result.warnings.any { it.contains("HTTPS-only") })
        assertTrue(result.warnings.any { it.contains("jobs_url uses http://") })
        assertTrue(result.warnings.any { it.contains("jobs_token_env") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyToml() {
        TomlServerImporter.parse("interval = 1.0\n")
    }
}
