package io.github.aacero.strata

import io.github.aacero.strata.alerts.AlertEvaluator
import io.github.aacero.strata.data.model.BackendType
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.SysfsGpuInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEvaluatorTest {
    private fun snap(connected: Boolean, tempC: Double? = null) = StrataSnapshot(
        serverId = "s1",
        url = "https://alpaca.tail39fd85.ts.net:8441",
        serverName = "alpaca",
        backend = BackendType.LLAMACPP,
        connected = connected,
        error = if (!connected) "timeout" else null,
        engine = mapOf("model" to "Qwen3-Test"),
        sysfsGpu = tempC?.let { SysfsGpuInfo(tempC = it) },
    )

    @Test
    fun alertsOnlyOnOfflineAndRecoveryTransitions() {
        val e1 = AlertEvaluator.evaluate(snap(connected = false), wasOffline = false, wasThermal = false, thermalThresholdC = 82)
        assertTrue(e1.newOffline)
        assertEquals(1, e1.messages.size)
        assertTrue(e1.messages[0].first.contains("offline"))

        // Still offline -> no duplicate alert
        val e2 = AlertEvaluator.evaluate(snap(connected = false), wasOffline = true, wasThermal = false, thermalThresholdC = 82)
        assertTrue(e2.newOffline)
        assertTrue(e2.messages.isEmpty())

        // Back online -> recovery alert
        val e3 = AlertEvaluator.evaluate(snap(connected = true), wasOffline = true, wasThermal = false, thermalThresholdC = 82)
        assertFalse(e3.newOffline)
        assertEquals(1, e3.messages.size)
        assertTrue(e3.messages[0].first.contains("recovered"))
    }

    @Test
    fun appliesThermalHysteresis() {
        val hot = AlertEvaluator.evaluate(snap(connected = true, tempC = 84.0), wasOffline = false, wasThermal = false, thermalThresholdC = 82)
        assertTrue(hot.newThermal)
        assertTrue(hot.messages[0].first.contains("thermal"))

        // Slightly below threshold (80°C >= 82 - 3) -> stays active, no cooldown alert yet
        val warm = AlertEvaluator.evaluate(snap(connected = true, tempC = 80.0), wasOffline = false, wasThermal = true, thermalThresholdC = 82)
        assertTrue(warm.newThermal)
        assertTrue(warm.messages.isEmpty())

        // Cooled well below hysteresis band -> clears & notifies
        val cool = AlertEvaluator.evaluate(snap(connected = true, tempC = 76.0), wasOffline = false, wasThermal = true, thermalThresholdC = 82)
        assertFalse(cool.newThermal)
        assertTrue(cool.messages[0].first.contains("cooled"))
    }
}
