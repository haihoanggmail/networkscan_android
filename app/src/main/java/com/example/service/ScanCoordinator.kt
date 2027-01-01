package com.example.service

import com.example.protocol.PingHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArrayList

data class BackgroundTaskState(
    val isLanScanning: Boolean = false,
    val isMonitoring: Boolean = false,
    val progress: Int = 0,
    val maxProgress: Int = 100,
    val title: String = "",
    val subtitle: String = ""
) {
    val isAnyActive: Boolean get() = isLanScanning || isMonitoring
}

object ScanCoordinator {
    private val _taskState = MutableStateFlow(BackgroundTaskState())
    val taskState: StateFlow<BackgroundTaskState> = _taskState.asStateFlow()

    private val activeJobs = CopyOnWriteArrayList<Job>()
    private val stopListeners = CopyOnWriteArrayList<() -> Unit>()

    fun registerJob(job: Job) {
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }
    }

    fun registerStopListener(listener: () -> Unit): () -> Unit {
        stopListeners.add(listener)
        return { stopListeners.remove(listener) }
    }

    fun updateLanProgress(title: String, subtitle: String, done: Int, total: Int, active: Boolean) {
        _taskState.update {
            it.copy(
                isLanScanning = active,
                title = title,
                subtitle = subtitle,
                progress = done,
                maxProgress = total.coerceAtLeast(1)
            )
        }
    }

    fun updateMonitorStatus(title: String, subtitle: String, active: Boolean) {
        _taskState.update {
            it.copy(
                isMonitoring = active,
                title = if (it.isLanScanning) it.title else title,
                subtitle = if (it.isLanScanning) it.subtitle else subtitle
            )
        }
    }

    fun stopAll() {
        PingHelper.cancelAllActiveProcesses()
        activeJobs.forEach { it.cancel() }
        activeJobs.clear()
        stopListeners.forEach { runCatching { it.invoke() } }
        _taskState.value = BackgroundTaskState()
    }
}
