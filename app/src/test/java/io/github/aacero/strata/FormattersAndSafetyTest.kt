package io.github.aacero.strata

import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersAndSafetyTest {
    @Test
    fun formatsBytesAndCompactInts() {
        val gib = 1024L * 1024 * 1024
        assertEquals("2.5 GiB", Formatters.fmtBytesGib((2.5 * gib).toLong()))
        assertEquals("—", Formatters.fmtBytesGib(null))
        assertEquals("512 MiB", Formatters.fmtMibAuto(512))
        assertEquals("2.0 GiB", Formatters.fmtMibAuto(2048))
        assertEquals("1,234", Formatters.fmtCompactInt(1234))
        assertEquals("12.3K", Formatters.fmtCompactInt(12340))
        assertEquals("1.50M", Formatters.fmtCompactInt(1_500_000))
        assertEquals("512 B", Formatters.fmtBytesShort(512L))
        assertEquals("2.0 KiB", Formatters.fmtBytesShort(2048L))
        assertEquals("1.5 MiB", Formatters.fmtBytesShort(1536L * 1024L))
    }

    @Test
    fun formatsDurationsAndCtx() {
        assertEquals("12.4s", Formatters.fmtDuration(12.4))
        assertEquals("2m 05s", Formatters.fmtDuration(125.0))
        assertEquals("1h 02m", Formatters.fmtDuration(3720.0))
        assertEquals("128K", Formatters.fmtCtx(131_072))
        assertEquals("4,000", Formatters.fmtCtx(4000))
    }

    @Test
    fun enforcesHttpsOnlyValidation() {
        assertNull(Formatters.validateHttpsUrl("https://strix-01.tailnet.ts.net"))
        assertNull(Formatters.validateHttpsUrl("https://strix-01.tailnet.ts.net:8443"))
        val httpErr = Formatters.validateHttpsUrl("http://100.64.0.10:8081")
        assertNotNull(httpErr)
        assertTrue(httpErr!!.contains("tailscale serve"))
        assertNotNull(Formatters.validateHttpsUrl("ftp://example.com"))
        assertNotNull(Formatters.validateHttpsUrl("https://"))
    }

    @Test
    fun infersNamesAndNormalizesBackends() {
        assertEquals("strix-01", Formatters.inferServerName("https://strix-01.my-tailnet.ts.net:8443"))
        assertEquals("local", Formatters.inferServerName("https://127.0.0.1:8081"))
        assertEquals(BackendType.LLAMACPP, BackendType.fromKey("llama-server"))
        assertEquals(BackendType.VLLM, BackendType.fromKey("sglang"))
        assertEquals(BackendType.OLLAMA, BackendType.fromKey("Ollama"))
    }
}
