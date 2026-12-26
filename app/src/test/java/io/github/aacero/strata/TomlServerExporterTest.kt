package io.github.aacero.strata

import io.github.aacero.strata.data.config.TomlServerExporter
import io.github.aacero.strata.data.config.TomlServerImporter
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.ServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TomlServerExporterTest {
    @Test
    fun roundTripsServersAndOmitsSecrets() {
        val original = listOf(
            ServerConfig(
                name = "alpaca",
                url = "https://alpaca.tail39fd85.ts.net:8441",
                backend = BackendType.LLAMACPP,
                gpuAgentUrl = "https://alpaca.tail39fd85.ts.net:8449",
            ),
            ServerConfig(
                name = "palatka",
                url = "https://palatka.tail39fd85.ts.net:8441",
                backend = BackendType.LLAMACPP,
                gpuAgentUrl = "https://palatka.tail39fd85.ts.net:8449",
                jobsUrl = "https://palatka.tail39fd85.ts.net:8444",
                hasApiKey = true,
                hasJobsToken = true,
            ),
        )

        val toml = TomlServerExporter.export(original, 2.0f)
        assertTrue(toml.contains("interval = 2.0"))
        assertTrue(toml.contains("# api_key_env"))
        assertTrue(toml.contains("jobs_url = \"https://palatka.tail39fd85.ts.net:8444\""))
        assertTrue(toml.contains("# jobs_token_env"))

        val reimported = TomlServerImporter.parse(toml)
        assertEquals(2.0f, reimported.intervalSec)
        assertEquals(2, reimported.servers.size)
        assertEquals("alpaca", reimported.servers[0].name)
        assertEquals("https://palatka.tail39fd85.ts.net:8441", reimported.servers[1].url)
        assertEquals("https://palatka.tail39fd85.ts.net:8444", reimported.servers[1].jobsUrl)
        assertEquals(BackendType.LLAMACPP, reimported.servers[1].backend)
        assertTrue(reimported.warnings.isEmpty())
    }
}
