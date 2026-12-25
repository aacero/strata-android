package io.github.aacero.strata.alerts

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.aacero.strata.data.config.ServerRepository
import io.github.aacero.strata.data.config.WidgetSummary
import io.github.aacero.strata.data.network.FleetPoller
import io.github.aacero.strata.widget.StrataFleetWidget
import java.util.concurrent.TimeUnit

class AlertMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = ServerRepository(applicationContext)
        val settings = repo.getSettings()
        if (settings.demoMode || settings.servers.isEmpty()) {
            return Result.success()
        }

        val tokens = settings.servers.associate { cfg ->
            cfg.id to (repo.getApiKey(cfg.id) to repo.getGpuAgentToken(cfg.id))
        }
        val snapshots = runCatching {
            FleetPoller(settings.servers, tokens).pollAll()
        }.getOrElse {
            return Result.retry()
        }

        // Keep home-screen widget fresh whenever a background alert poll runs
        repo.saveWidgetSummary(WidgetSummary.fromSnapshots(snapshots, demoMode = false))
        runCatching { StrataFleetWidget().updateAll(applicationContext) }

        if (!settings.alertsEnabled) return Result.success()

        AlertNotifier.ensureChannel(applicationContext)
        snapshots.forEachIndexed { idx, snap ->
            val (wasOffline, wasThermal) = repo.getAlertFlags(snap.serverId)
            val eval = AlertEvaluator.evaluate(
                snap = snap,
                wasOffline = wasOffline,
                wasThermal = wasThermal,
                thermalThresholdC = settings.thermalThresholdC,
            )
            repo.setAlertFlags(snap.serverId, eval.newOffline, eval.newThermal)
            eval.messages.forEachIndexed { msgIdx, (title, body) ->
                AlertNotifier.notify(applicationContext, 1000 + idx * 10 + msgIdx, title, body)
            }
        }
        return Result.success()
    }
}

object AlertScheduler {
    private const val WORK_NAME = "strata_alert_monitor"

    fun sync(context: Context, enabled: Boolean, intervalMinutes: Int) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<AlertMonitorWorker>(
            intervalMinutes.toLong().coerceAtLeast(15L),
            TimeUnit.MINUTES,
        )
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req,
        )
    }
}
