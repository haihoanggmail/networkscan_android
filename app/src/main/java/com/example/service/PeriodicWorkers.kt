package com.example.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.core.AppLogger
import com.example.core.NetworkUtils
import com.example.engine.AlertService
import com.example.engine.AlertStrings
import com.example.engine.OuiUpdater
import com.example.engine.PeriodicMonitorState
import com.example.engine.StorageRepository
import com.example.engine.WifiScannerRepository
import com.example.protocol.PingGroup
import com.example.protocol.PingHelper
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

enum class PeriodicDecision {
    SKIP_NOT_WIFI,
    SKIP_WRONG_NETWORK,
    NO_CHANGE_ONLINE,
    STILL_OFFLINE_COOLDOWN,
    ALERT_OFFLINE,
    ALERT_RECOVERED
}

data class PeriodicEvalOutput(
    val decision: PeriodicDecision,
    val nextState: PeriodicMonitorState
)

object PeriodicMonitorEvaluator {
    const val DEFAULT_ALERT_COOLDOWN_MS = 60L * 60L * 1000L // 60 minutes

    fun evaluate(
        isWifi: Boolean,
        currentGatewayIp: String,
        currentSsid: String,
        anchorGatewayIp: String,
        anchorSsid: String,
        isReachable: Boolean,
        prevState: PeriodicMonitorState,
        nowMillis: Long,
        cooldownMs: Long = DEFAULT_ALERT_COOLDOWN_MS
    ): PeriodicEvalOutput {
        if (!isWifi || currentGatewayIp.isBlank()) {
            return PeriodicEvalOutput(PeriodicDecision.SKIP_NOT_WIFI, prevState)
        }
        val anchorGw = anchorGatewayIp.trim()
        if (anchorGw.isNotEmpty() && currentGatewayIp.trim() != anchorGw) {
            return PeriodicEvalOutput(PeriodicDecision.SKIP_WRONG_NETWORK, prevState)
        }
        val anchorNet = anchorSsid.trim()
        val curNet = currentSsid.trim()
        if (anchorNet.isNotEmpty() && curNet.isNotEmpty() && !curNet.startsWith("(") && !curNet.equals(anchorNet, ignoreCase = true)) {
            return PeriodicEvalOutput(PeriodicDecision.SKIP_WRONG_NETWORK, prevState)
        }

        return if (!isReachable) {
            val cooldownElapsed = prevState.lastAlertMillis <= 0L || (nowMillis - prevState.lastAlertMillis) >= cooldownMs
            if (!prevState.wasOffline || cooldownElapsed) {
                PeriodicEvalOutput(
                    PeriodicDecision.ALERT_OFFLINE,
                    PeriodicMonitorState(wasOffline = true, lastAlertMillis = nowMillis)
                )
            } else {
                PeriodicEvalOutput(PeriodicDecision.STILL_OFFLINE_COOLDOWN, prevState)
            }
        } else {
            if (prevState.wasOffline) {
                PeriodicEvalOutput(
                    PeriodicDecision.ALERT_RECOVERED,
                    prevState.copy(wasOffline = false)
                )
            } else {
                PeriodicEvalOutput(PeriodicDecision.NO_CHANGE_ONLINE, prevState)
            }
        }
    }
}

class PeriodicMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val repo = StorageRepository(applicationContext)
        val settings = repo.loadSettings()
        if (!settings.periodicMonitorEnabled) return Result.success()

        val net = NetworkUtils.detectLocalNetwork(applicationContext)
        if (!net.isWifi || net.gatewayIp.isBlank()) return Result.success()

        val wifiSnap = runCatching { WifiScannerRepository.readSnapshot(applicationContext, triggerScan = false) }.getOrNull()
        val currentSsid = wifiSnap?.ssid.orEmpty()

        // Pre-flight network match before generating pings
        if (settings.periodicAnchorGatewayIp.isNotBlank() && net.gatewayIp != settings.periodicAnchorGatewayIp) {
            return Result.success()
        }
        if (settings.periodicAnchorSsid.isNotBlank() && currentSsid.isNotBlank() &&
            !currentSsid.startsWith("(") && !currentSsid.equals(settings.periodicAnchorSsid, ignoreCase = true)
        ) {
            return Result.success()
        }

        val target = net.gatewayIp
        var reachable = PingHelper.ping(target, 900, PingGroup.MONITOR).isAlive
        if (!reachable) {
            delay(400)
            reachable = PingHelper.ping(target, 900, PingGroup.MONITOR).isAlive
        }

        val prevState = repo.loadPeriodicMonitorState()
        val now = System.currentTimeMillis()
        val eval = PeriodicMonitorEvaluator.evaluate(
            isWifi = net.isWifi,
            currentGatewayIp = target,
            currentSsid = currentSsid,
            anchorGatewayIp = settings.periodicAnchorGatewayIp,
            anchorSsid = settings.periodicAnchorSsid,
            isReachable = reachable,
            prevState = prevState,
            nowMillis = now
        )

        if (eval.nextState != prevState) {
            repo.savePeriodicMonitorState(eval.nextState)
        }

        if (eval.decision == PeriodicDecision.ALERT_OFFLINE && settings.alertOnOffline) {
            val title = applicationContext.getString(R.string.notif_gateway_offline_title, target)
            val body = applicationContext.getString(R.string.notif_gateway_offline_body, target)
            LocalNotifier.notifyAlert(applicationContext, "periodic_offline_$target", title, body, isCritical = true)
            val alertStrings = AlertStrings.fromContext(applicationContext)
            if (settings.slackEnabled) AlertService.sendSlack(settings.slackBotToken, settings.slackChannelId, "$title: $body", alertStrings)
            if (settings.telegramEnabled) AlertService.sendTelegram(settings.telegramBotToken, settings.telegramChatId, "$title: $body", alertStrings)
            if (settings.webhookEnabled) AlertService.sendWebhook(settings.webhookUrl, "$title: $body", alertStrings)
            AppLogger.info("WORKER", "Periodic gateway check offline target=$target")
        } else if (eval.decision == PeriodicDecision.ALERT_RECOVERED && settings.alertOnOffline) {
            val title = applicationContext.getString(R.string.notif_gateway_recovered_title, target)
            val body = applicationContext.getString(R.string.notif_gateway_recovered_body, target)
            LocalNotifier.notifyAlert(applicationContext, "periodic_recovered_$target", title, body, isCritical = false)
            AppLogger.info("WORKER", "Periodic gateway recovered target=$target")
        }
        return Result.success()
    }
}

class PeriodicOuiUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val repo = StorageRepository(applicationContext)
        val settings = repo.loadSettings()
        if (!settings.ouiAutoUpdateEnabled) return Result.success()
        val outcome = OuiUpdater.updateAll(applicationContext, existingCustomSha256 = settings.ouiSha256, allowMetered = false)
        if (outcome.customSha256.isNotBlank() && outcome.customSha256 != settings.ouiSha256) {
            repo.saveSettings(settings.copy(ouiSha256 = outcome.customSha256))
        }
        AppLogger.info("OUI_WORKER", "Completed periodic OUI check total=${outcome.totalEntries} changed=${outcome.updated}")
        return Result.success()
    }
}

object WorkScheduler {
    private const val MONITOR_WORK_NAME = "hachihi_periodic_monitor"
    private const val OUI_WORK_NAME = "hachihi_periodic_oui_update"

    fun syncPeriodicMonitor(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(MONITOR_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<PeriodicMonitorWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(MONITOR_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun syncPeriodicOuiUpdate(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(OUI_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()
        val req = PeriodicWorkRequestBuilder<PeriodicOuiUpdateWorker>(7, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(OUI_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
