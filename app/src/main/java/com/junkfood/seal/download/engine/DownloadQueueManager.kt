package com.junkfood.seal.download.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.MainActivity
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.DownloadOperation
import com.junkfood.seal.download.PlaylistVerifier
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.download.engine.builder.OutputTemplateBuilder
import com.junkfood.seal.download.engine.resilience.FileCollisionResolver
import com.junkfood.seal.download.engine.subtitle.SubtitleManager
import com.junkfood.seal.util.CELLULAR_DOWNLOAD
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NOTIFICATION
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.SocialMediaUrlNormalizer
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * DownloadQueueManager
 *
 * Manages the task lifecycle, queue scheduling, priority ordering, concurrent limits,
 * network connectivity auto-recovery, and state persistence for the download subsystem.
 */
@OptIn(FlowPreview::class)
class DownloadQueueManager(
    private val appContext: Context = context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val TAG = "DownloadQueueManager"

    val taskStateMap: SnapshotStateMap<Task, Task.State> = mutableStateMapOf()

    private val queueMutex = Mutex()
    private val taskStateLock = Any()
    private val backupLock = Any()
    private val backupGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var isBackupRestored = false
    private val retryCountMap = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val priorityTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pausedForWifiTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pausedForBackgroundPermissionTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val forceRedownloadTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val restartedTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val userCanceledTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val quotaConsumedTaskIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    @Volatile
    private var allowMeteredOnce: Boolean = false

    fun hasTasksPausedForBackgroundPermission(): Boolean =
        pausedForBackgroundPermissionTaskIds.isNotEmpty()

    fun isMeteredNetworkBlocked(): Boolean = isBlockedByMeteredNetwork()

    fun allowCellularOnceAndProcessQueue() {
        allowMeteredOnce = true
        val pausedTasks = taskStateMap.entries
            .filter { (_, st) -> (st.downloadState as? Canceled)?.isPaused == true }
            .map { it.key }
        pausedTasks.forEach { restart(it) }
        processQueue()
    }

    private fun isBlockedByMeteredNetwork(): Boolean {
        if (CELLULAR_DOWNLOAD.getBoolean() || allowMeteredOnce) return false
        return try {
            App.connectivityManager.isActiveNetworkMetered
        } catch (_: Exception) {
            false
        }
    }

    private val snapshotFlow =
        snapshotFlow { taskStateMap.toMap() }
            .sample(500)

    init {
        // 1. Network Connectivity Listener (handles both availability & Wi-Fi / Metered transitions)
        try {
            App.connectivityManager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        Log.d(TAG, "Network connection restored. Checking queue...")
                        handleNetworkStateChange()
                    }

                    override fun onCapabilitiesChanged(
                        network: Network,
                        networkCapabilities: android.net.NetworkCapabilities,
                    ) {
                        handleNetworkStateChange()
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Could not register network callback", e)
        }

        // 2. Foreground Service, Live Queue Notification & Async Backup Controller
        // Collect snapshotFlow strictly on Main to satisfy Compose snapshot threading, then persist off-main.
        scope.launch(Dispatchers.Main) {
            snapshotFlow
                .onEach { withContext(Dispatchers.Default) { processQueue() } }
                .collect { taskMap ->
                    val activeEntries = taskMap.entries.filter { isActiveOrQueued(it.value.downloadState) }
                    val hasActive = activeEntries.isNotEmpty()
                    val canRunInBackground =
                        com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(appContext)
                    if (hasActive && canRunInBackground) {
                        App.startService()
                        val currentTitle =
                            activeEntries.firstOrNull { it.value.downloadState is Running }?.value?.viewState?.title
                                ?: activeEntries.firstOrNull()?.value?.viewState?.title
                        val completedCount = taskMap.values.count { it.downloadState is Completed }
                        NotificationUtil.updateServiceNotificationForQueue(
                            activeCount = activeEntries.size,
                            completedCount = completedCount,
                            totalCount = completedCount + activeEntries.size,
                            currentTitle = currentTitle,
                        )
                    } else {
                        if (!hasActive && taskMap.values.none { it.downloadState is Completed || it.downloadState is Error }) {
                            NotificationUtil.cancelNotification(NotificationUtil.SUMMARY_NOTIFICATION_ID)
                        }
                        App.stopServiceIfIdle()
                    }
                    if (!App.isAppInForeground && hasActive && !canRunInBackground) {
                        withContext(Dispatchers.Default) {
                            pauseActiveForMissingBackgroundPermission()
                        }
                    }
                    if (isBackupRestored) {
                        scheduleBackupFlush(taskMap)
                    }
                }
        }

        // 3. Initial State Restoration
        scope.launch(Dispatchers.IO) {
            try {
                restoreQueueFromBackup()
            } finally {
                isBackupRestored = true
            }
        }
    }

    private fun scheduleBackupFlush(sourceMap: Map<Task, Task.State>? = null) {
        val gen = backupGeneration.incrementAndGet()
        val rawSnapshot =
            sourceMap ?: androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                taskStateMap.toMap()
            }
        scope.launch(Dispatchers.IO) {
            val compact = compactBackupEntries(rawSnapshot, maxSize = 300)
            synchronized(backupLock) {
                if (backupGeneration.get() == gen) {
                    PreferenceUtil.encodeTaskListBackup(compact)
                }
            }
        }
    }

    fun flushBackupNow() {
        val gen = backupGeneration.incrementAndGet()
        val snapshot = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            taskStateMap.toMap()
        }
        val compact = compactBackupEntries(snapshot, maxSize = 300)
        synchronized(backupLock) {
            if (backupGeneration.get() == gen) {
                PreferenceUtil.encodeTaskListBackup(compact)
            }
        }
    }

    fun prioritize(task: Task) {
        priorityTaskIds.add(task.id)
        processQueue()
    }

    private fun ensureForegroundServiceStartedIfAllowed() {
        if (com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(appContext)) {
            App.startService()
        }
    }

    fun enqueue(task: Task, state: Task.State? = null) {
        val duplicateEntry =
            taskStateMap.entries.firstOrNull { (existingTask, existingState) ->
                val completedPath = (existingState.downloadState as? Completed)?.filePath
                val existingFileExists =
                    !completedPath.isNullOrBlank() && java.io.File(completedPath).exists()
                shouldSkipDuplicateEnqueue(
                    existingTask = existingTask,
                    existingState = existingState,
                    newTask = task,
                    existingFileExists = existingFileExists,
                )
            }
        if (duplicateEntry != null) {
            val dupState = duplicateEntry.value.downloadState
            Log.d(
                TAG,
                "Skipping duplicate enqueue for ${task.url} (existing=${duplicateEntry.key.id}, state=${dupState::class.simpleName})",
            )
            if (isActiveOrQueued(dupState)) {
                prioritize(duplicateEntry.key)
            }
            return
        }
        userCanceledTaskIds.remove(task.id)
        taskStateMap[task] = state ?: Task.State(
            downloadState = Idle,
            videoInfo = null,
            viewState = Task.ViewState(url = task.url, title = task.url)
        )
        ensureForegroundServiceStartedIfAllowed()
        processQueue()
    }

    fun remove(task: Task): Boolean = removeAll(listOf(task)) > 0

    fun removeAll(tasks: Collection<Task>): Int {
        if (tasks.isEmpty()) return 0
        val targets = tasks.distinct()
        val activeProcessIds = mutableListOf<String>()

        targets.forEach { task ->
            val currentState = taskStateMap[task]?.downloadState
            if (currentState is DownloadState.Cancelable) {
                activeProcessIds.add(currentState.taskId)
                currentState.job.cancel()
            }
            runCatching { NotificationUtil.cancelNotification(task.id.hashCode()) }
        }

        if (activeProcessIds.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                activeProcessIds.forEach { procId ->
                    runCatching { YoutubeDL.destroyProcessById(procId) }
                }
            }
        }

        val removedTasks = mutableListOf<Task>()
        val removeFromMap = {
            targets.forEach { task ->
                if (taskStateMap.remove(task) != null) {
                    removedTasks.add(task)
                }
            }
        }
        runCatching {
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                removeFromMap()
            }
        }.onFailure {
            targets.forEach { task ->
                if (taskStateMap.remove(task) != null && !removedTasks.contains(task)) {
                    removedTasks.add(task)
                }
            }
        }

        if (removedTasks.isNotEmpty()) {
            removedTasks.forEach { task ->
                retryCountMap.remove(task.id)
                priorityTaskIds.remove(task.id)
                pausedForWifiTaskIds.remove(task.id)
                pausedForBackgroundPermissionTaskIds.remove(task.id)
                forceRedownloadTaskIds.remove(task.id)
                restartedTaskIds.remove(task.id)
                userCanceledTaskIds.remove(task.id)
            }
            if (!taskStateMap.hasActiveTasks()) {
                if (taskStateMap.values.none { it.downloadState is Completed || it.downloadState is Error }) {
                    runCatching { NotificationUtil.cancelNotification(NotificationUtil.SUMMARY_NOTIFICATION_ID) }
                }
                App.stopServiceIfIdle()
            }
            scheduleBackupFlush()
        }
        return removedTasks.size
    }

    fun pauseActiveForMissingBackgroundPermission() {
        val activeTasks = taskStateMap.entries
            .filter { (_, st) -> isActiveOrQueued(st.downloadState) }
            .map { it.key }
        if (activeTasks.isEmpty()) {
            App.stopServiceIfIdle()
            return
        }
        Log.w(TAG, "Background permission not granted; pausing ${activeTasks.size} active/queued task(s)")
        activeTasks.forEach { task ->
            val paused = cancel(task, isPaused = true)
            if (paused && taskStateMap[task]?.downloadState is Canceled) {
                pausedForBackgroundPermissionTaskIds.add(task.id)
            }
        }
        App.stopServiceIfIdle()
    }

    fun onAppEnteredForeground() {
        if (!com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(appContext)) return
        val toResume = pausedForBackgroundPermissionTaskIds.toList()
        if (toResume.isEmpty()) {
            processQueue()
            return
        }
        pausedForBackgroundPermissionTaskIds.clear()
        Log.i(TAG, "Background permission granted / foreground resumed; restarting ${toResume.size} paused task(s)")
        toResume.forEach { taskId ->
            taskStateMap.keys.find { it.id == taskId }?.let { restart(it) }
        }
        processQueue()
    }

    fun cancel(task: Task, isPaused: Boolean = false): Boolean {
        val currentEntry = taskStateMap[task] ?: return false
        val currentState = currentEntry.downloadState
        val isForced = task.preferences.forceRedownload || forceRedownloadTaskIds.contains(task.id)

        if (!isPaused) {
            userCanceledTaskIds.add(task.id)
            pausedForBackgroundPermissionTaskIds.remove(task.id)
        } else if (canReconcilePauseToCompleted(currentState, isPaused = true, forceRedownload = isForced)) {
            val completedOnDisk = checkExistingFile(task)
            if (completedOnDisk != null) {
                if (currentState is DownloadState.Cancelable) {
                    runCatching { YoutubeDL.destroyProcessById(currentState.taskId) }
                    currentState.job.cancel()
                }
                pausedForBackgroundPermissionTaskIds.remove(task.id)
                taskStateMap[task] = currentEntry.copy(downloadState = Completed(completedOnDisk))
                NotificationUtil.finishNotification(
                    notificationId = task.id.hashCode(),
                    title = currentEntry.viewState.title,
                    text = appContext.getString(R.string.download_finish_notification),
                    filePath = completedOnDisk,
                )
                if (!taskStateMap.hasActiveTasks()) {
                    App.stopServiceIfIdle()
                }
                scheduleBackupFlush()
                return true
            }
        }

        val res = when (currentState) {
            is DownloadState.Cancelable -> {
                runCatching { YoutubeDL.destroyProcessById(currentState.taskId) }
                currentState.job.cancel()
                val progress = (currentState as? Running)?.progress
                NotificationUtil.cancelNotification(task.id.hashCode())
                NotificationUtil.cancelNotification(NotificationUtil.DEFAULT_NOTIFICATION_ID)

                taskStateMap[task] = currentEntry.copy(
                    downloadState = Canceled(
                        action = currentState.action,
                        progress = progress,
                        isPaused = isPaused
                    )
                )
                true
            }
            Idle -> {
                NotificationUtil.cancelNotification(task.id.hashCode())
                taskStateMap[task] = currentEntry.copy(
                    downloadState = Canceled(action = FetchInfo, isPaused = isPaused)
                )
                true
            }
            ReadyWithInfo -> {
                NotificationUtil.cancelNotification(task.id.hashCode())
                taskStateMap[task] = currentEntry.copy(
                    downloadState = Canceled(action = Download, isPaused = isPaused)
                )
                true
            }
            else -> false
        }

        if (res) {
            if (!taskStateMap.hasActiveTasks()) {
                if (taskStateMap.values.none { it.downloadState is Completed || it.downloadState is Error }) {
                    NotificationUtil.cancelNotification(NotificationUtil.SUMMARY_NOTIFICATION_ID)
                }
                App.stopServiceIfIdle()
            }
            scheduleBackupFlush()
        }
        return res
    }

    fun restart(task: Task) {
        val state = taskStateMap[task] ?: return
        val currentDownloadState = state.downloadState
        if (currentDownloadState is DownloadState.Restartable) {
            userCanceledTaskIds.remove(task.id)
            pausedForBackgroundPermissionTaskIds.remove(task.id)
            retryCountMap.remove(task.id)
            val isForced = task.preferences.forceRedownload || forceRedownloadTaskIds.contains(task.id)
            val canceledProgress = (currentDownloadState as? Canceled)?.progress
            val safeToCheckPartialDisk = canceledProgress == null || canceledProgress >= 0.98f
            if (!isForced && safeToCheckPartialDisk) {
                val existingPath = checkExistingFile(task)
                if (existingPath != null) {
                    Log.d(TAG, "Restart found completed file on disk for ${task.id}: $existingPath")
                    taskStateMap[task] = state.copy(downloadState = Completed(existingPath))
                    scheduleBackupFlush()
                    processQueue()
                    return
                }
            }
            if (safeToCheckPartialDisk) {
                restartedTaskIds.add(task.id)
            } else {
                restartedTaskIds.remove(task.id)
            }
            val nextState = when {
                currentDownloadState.action == Download && state.videoInfo != null -> ReadyWithInfo
                else -> Idle
            }
            taskStateMap[task] = state.copy(downloadState = nextState)
            ensureForegroundServiceStartedIfAllowed()
            processQueue()
        }
    }

    fun redownload(task: Task) {
        val state = taskStateMap[task] ?: return
        val currentDownloadState = state.downloadState
        if (currentDownloadState is DownloadState.Cancelable) {
            runCatching { YoutubeDL.destroyProcessById(currentDownloadState.taskId) }
            currentDownloadState.job.cancel()
        }
        NotificationUtil.cancelNotification(task.id.hashCode())
        userCanceledTaskIds.remove(task.id)
        restartedTaskIds.remove(task.id)
        retryCountMap.remove(task.id)
        forceRedownloadTaskIds.add(task.id)
        taskStateMap[task] = state.copy(info = null, downloadState = Idle)
        ensureForegroundServiceStartedIfAllowed()
        processQueue()
    }

    fun processQueue() {
        scope.launch {
            queueMutex.withLock {
                processQueueInternal()
            }
        }
    }

    /**
     * Responds to network availability / metered-status transitions.
     * Auto-resumes Wi-Fi-paused tasks when an unmetered connection returns, and pauses active
     * tasks if switching onto metered data while cellular downloads are disabled.
     */
    private fun handleNetworkStateChange() {
        scope.launch(Dispatchers.Default) {
            val isMetered =
                runCatching { App.connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
            if (!isMetered) {
                allowMeteredOnce = false
            }
            if (isBlockedByMeteredNetwork()) {
                val activeTasks = taskStateMap.entries
                    .filter { (_, state) ->
                        state.downloadState is Running || state.downloadState is FetchingInfo
                    }
                    .map { it.key }
                if (activeTasks.isNotEmpty()) {
                    Log.w(TAG, "Switched to metered network with cellular disabled; pausing ${activeTasks.size} task(s) until Wi-Fi")
                    activeTasks.forEach { task ->
                        pausedForWifiTaskIds.add(task.id)
                        cancel(task, isPaused = true)
                    }
                    NotificationUtil.notifyWaitingForWifi()
                }
            } else {
                val toResumeIds = pausedForWifiTaskIds.toList()
                pausedForWifiTaskIds.clear()
                if (toResumeIds.isNotEmpty()) {
                    Log.i(TAG, "Unmetered network available; auto-resuming ${toResumeIds.size} Wi-Fi-paused task(s)")
                    NotificationUtil.cancelNotification(NotificationUtil.SUMMARY_NOTIFICATION_ID + 1)
                    toResumeIds.forEach { taskId ->
                        taskStateMap.keys.find { it.id == taskId }?.let { restart(it) }
                    }
                }
                processQueue()
            }
        }
    }

    /**
     * Processes pending tasks, observing concurrency limits, priorities, and playlist sequence.
     */
    private suspend fun processQueueInternal() {
        if (!App.isAppInForeground && !com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(appContext)) {
            val activeTasks = taskStateMap.entries
                .filter { (_, st) -> isActiveOrQueued(st.downloadState) }
                .map { it.key }
            if (activeTasks.isNotEmpty()) {
                Log.w(TAG, "App is in background without permission; pausing ${activeTasks.size} task(s).")
                activeTasks.forEach { task ->
                    if (cancel(task, isPaused = true) && taskStateMap[task]?.downloadState is Canceled) {
                        pausedForBackgroundPermissionTaskIds.add(task.id)
                    }
                }
            }
            App.stopServiceIfIdle()
            return
        }

        if (isBlockedByMeteredNetwork()) {
            val hasPending = taskStateMap.values.any {
                it.downloadState == Idle || it.downloadState == ReadyWithInfo
            }
            if (hasPending) {
                Log.d(TAG, "Pending downloads deferred: cellular downloads disabled on metered network")
                NotificationUtil.notifyWaitingForWifi()
            }
            return
        }
        NotificationUtil.cancelNotification(NotificationUtil.SUMMARY_NOTIFICATION_ID + 1)

        val maxConcurrent =
            com.junkfood.seal.billing.EntitlementRuntimeBridge.clampConcurrency(
                PreferenceUtil.getMaxConcurrentDownloads().coerceAtLeast(1)
            )

        while (taskStateMap.countRunning() < maxConcurrent) {
            // Allow up to 4 concurrent subtitle tasks matching RequestCoordinator's controlled pool
            val runningSubtitleCount = taskStateMap.count { (task, state) ->
                (state.downloadState is Running || state.downloadState is FetchingInfo) &&
                task.preferences.skipDownload && task.preferences.downloadSubtitle
            }
            val maxConcurrentSubtitles = maxConcurrent.coerceAtMost(4)

            val pendingEntry = taskStateMap.entries
                .sortedWith(
                    compareBy<Map.Entry<Task, Task.State>> {
                        if (priorityTaskIds.contains(it.key.id)) 0 else 1
                    }.thenBy {
                        if (it.value.downloadState == ReadyWithInfo) 0 else 1
                    }.thenBy {
                        it.key.timeCreated
                    }.thenBy {
                        (it.key.type as? TypeInfo.Playlist)?.index ?: 0
                    }
                )
                .firstOrNull { (task, state) ->
                    val isPending = state.downloadState == ReadyWithInfo || state.downloadState == Idle
                    val isSubtitle = task.preferences.skipDownload && task.preferences.downloadSubtitle
                    if (isPending) {
                        if (isSubtitle && runningSubtitleCount >= maxConcurrentSubtitles) false else true
                    } else {
                        false
                    }
                } ?: break

            val (task, state) = pendingEntry
            val dispatched = when (state.downloadState) {
                Idle -> {
                    prepareTask(task)
                    true
                }
                ReadyWithInfo -> startDownloadTask(task)
                else -> false
            }
            if (!dispatched) break
        }
    }

    private suspend fun findExistingCompletedFilePath(
        task: Task,
        allowDiskLookupForSingleUrl: Boolean = false,
    ): String? {
        val shouldBypass =
            task.preferences.forceRedownload || forceRedownloadTaskIds.contains(task.id)
        if (shouldBypass) return null

        val isSubOnly = task.preferences.skipDownload && task.preferences.downloadSubtitle
        val dbPath =
            DatabaseUtil.findCompletedFilePathForTask(
                url = task.url,
                createdAtMs = task.timeCreated,
                expectSubtitle = isSubOnly,
            )
        if (dbPath != null) return dbPath

        val hasCompletedEquivalent =
            taskStateMap.entries.any { (other, st) ->
                other.id != task.id &&
                    isEquivalentTask(other, task) &&
                    st.downloadState is Completed
            }
        val shouldCheckDisk =
            allowDiskLookupForSingleUrl ||
                task.type is TypeInfo.Playlist ||
                task.preferences.useDownloadArchive ||
                restartedTaskIds.contains(task.id) ||
                hasCompletedEquivalent
        return if (shouldCheckDisk) checkExistingFile(task) else null
    }

    private suspend fun prepareTask(task: Task) {
        val state = taskStateMap[task] ?: return
        if (state.downloadState != Idle || userCanceledTaskIds.contains(task.id)) return

        val existingPath = findExistingCompletedFilePath(task)
        if (existingPath != null) {
            Log.d(TAG, "File already exists/completed, completing task ${task.id}: $existingPath")
            NotificationUtil.cancelNotification(task.id.hashCode())
            taskStateMap[task] = state.copy(downloadState = Completed(existingPath))
            flushBackupNow()
            processQueue()
            return
        }

        if (task.type is TypeInfo.CustomCommand) {
            executeCustomCommandTask(task)
        } else {
            taskStateMap[task] = state.copy(downloadState = FetchingInfo(taskId = task.id))
            fetchInfoForTask(task)
        }
    }

    private fun fetchInfoForTask(task: Task) {
        val current = taskStateMap[task] ?: return
        val fetchProcessId = "${task.id}_info_${System.nanoTime()}"
        val job = scope.launch(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            com.junkfood.seal.util.UpgradeManager.ensureInitialized(appContext)
            val result = DownloadTaskExecutor.fetchVideoInfo(task, appContext, processId = fetchProcessId)

            result.onSuccess { videoInfo ->
                val current = taskStateMap[task] ?: return@onSuccess
                if (
                    current.downloadState !is FetchingInfo ||
                        !isActive ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onSuccess
                }
                retryCountMap.remove(task.id)
                synchronized(taskStateLock) {
                    taskStateMap[task] = current.copy(
                        info = videoInfo,
                        downloadState = ReadyWithInfo,
                        viewState = Task.ViewState.fromVideoInfo(videoInfo, task.preferences)
                    )
                }
                processQueue()
            }.onFailure { throwable ->
                if (
                    throwable is YoutubeDL.CanceledException ||
                        throwable is CancellationException ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onFailure
                }
                val currentBeforeRetry = taskStateMap[task] ?: return@onFailure
                if (currentBeforeRetry.downloadState !is FetchingInfo || !isActive) return@onFailure

                val isRateLimited = SubtitleManager.isRateLimitOrBotError(throwable)
                val retries = (retryCountMap[task.id] ?: 0) + 1
                retryCountMap[task.id] = retries

                if (retries <= 2) {
                    val backoffDelay = SubtitleManager.getRetryBackoffDelayMs(retries, isRateLimited)
                    Log.w(TAG, "Task ${task.id} info fetch failed ($retries/2). Retrying after ${backoffDelay}ms...")
                    delay(backoffDelay)
                    val current = taskStateMap[task]
                    if (
                        current != null &&
                            current.downloadState is FetchingInfo &&
                            isActive &&
                            !userCanceledTaskIds.contains(task.id)
                    ) {
                        taskStateMap[task] = current.copy(downloadState = Idle)
                        processQueue()
                    }
                    return@onFailure
                }

                // Safe fallback for playlist items if all retries failed
                if (task.type is TypeInfo.Playlist && task.url.isNotBlank()) {
                    val current = taskStateMap[task] ?: return@onFailure
                    if (
                        current.downloadState !is FetchingInfo ||
                            !isActive ||
                            userCanceledTaskIds.contains(task.id)
                    ) {
                        return@onFailure
                    }
                    val playlistType = task.type as TypeInfo.Playlist
                    val cleanTitle = current.viewState.title
                        .removePrefix("[Subtitle] ").ifBlank { "Track_${playlistType.index}" }
                    val fallbackId = FileCollisionResolver.extractVideoId(task.url, fallbackId = task.id)
                    val fallbackInfo = VideoInfo(
                        id = fallbackId,
                        title = cleanTitle,
                        webpageUrl = task.url,
                        originalUrl = task.url,
                        uploader = playlistType.playlistTitle,
                        extractor = "Youtube",
                        extractorKey = "Youtube"
                    )
                    taskStateMap[task] = current.copy(
                        info = fallbackInfo,
                        downloadState = ReadyWithInfo
                    )
                    retryCountMap.remove(task.id)
                    processQueue()
                    return@onFailure
                }

                retryCountMap.remove(task.id)
                val current = taskStateMap[task] ?: return@onFailure
                if (
                    current.downloadState !is FetchingInfo ||
                        !isActive ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onFailure
                }
                taskStateMap[task] = current.copy(
                    downloadState = Error(throwable = throwable, action = FetchInfo)
                )
                flushBackupNow()
                NotificationUtil.notifyError(
                    title = current.viewState.title,
                    textId = R.string.download_error_professional,
                    notificationId = task.id.hashCode(),
                    report = throwable.stackTraceToString(),
                    taskId = task.id
                )

                // Cooldown and proceed to next task in queue
                val cooldown = SubtitleManager.getAntiBanDelayMs(isRateLimited)
                delay(cooldown)
                processQueue()
            }
        }

        taskStateMap[task] = current.copy(
            downloadState = FetchingInfo(job = job, taskId = fetchProcessId)
        )
        job.start()
    }

    private suspend fun startDownloadTask(task: Task): Boolean {
        val state = taskStateMap[task] ?: return true
        if (state.downloadState != ReadyWithInfo || userCanceledTaskIds.contains(task.id)) return true
        if (state.videoInfo == null) {
            taskStateMap[task] = state.copy(downloadState = Idle)
            prepareTask(task)
            return true
        }

        val isForcedRedownload = task.preferences.forceRedownload || forceRedownloadTaskIds.contains(task.id)
        val existingPath = findExistingCompletedFilePath(task)
        if (existingPath != null) {
            Log.d(TAG, "File already exists/completed, completing task ${task.id}: $existingPath")
            restartedTaskIds.remove(task.id)
            NotificationUtil.cancelNotification(task.id.hashCode())
            taskStateMap[task] = state.copy(downloadState = Completed(existingPath))
            scheduleBackupFlush()
            processQueue()
            return true
        }

        // Enforce daily tier quota once per task ID (retries never double-count)
        if (!quotaConsumedTaskIds.contains(task.id)) {
            val isSubOnly = task.preferences.skipDownload && task.preferences.downloadSubtitle
            val resource =
                when {
                    isSubOnly -> com.junkfood.seal.billing.QuotaResource.SUBTITLE
                    task.type is TypeInfo.Playlist -> com.junkfood.seal.billing.QuotaResource.PLAYLIST_ITEM
                    else -> com.junkfood.seal.billing.QuotaResource.DOWNLOAD
                }
            when (
                val decision =
                    com.junkfood.seal.billing.EntitlementRuntimeBridge.tryConsumeQuota(resource)
            ) {
                is com.junkfood.seal.billing.DailyQuotaEngine.QuotaDecision.Allowed -> {
                    quotaConsumedTaskIds.add(task.id)
                }
                is com.junkfood.seal.billing.DailyQuotaEngine.QuotaDecision.Exceeded -> {
                    val msg =
                        appContext.getString(
                            R.string.pro_daily_quota_exceeded,
                            decision.used,
                            decision.limit,
                        )
                    com.junkfood.seal.util.ToastUtil.makeToast(msg)
                    taskStateMap[task] =
                        state.copy(
                            downloadState =
                                Canceled(action = Download, progress = null, isPaused = true)
                        )
                    flushBackupNow()
                    return false
                }
                is com.junkfood.seal.billing.DailyQuotaEngine.QuotaDecision.ClockTampered -> {
                    com.junkfood.seal.util.ToastUtil.makeToast(
                        appContext.getString(R.string.pro_clock_tamper_msg)
                    )
                    taskStateMap[task] =
                        state.copy(
                            downloadState =
                                Canceled(action = Download, progress = null, isPaused = true)
                        )
                    flushBackupNow()
                    return false
                }
            }
        }

        val effectiveTask = if (isForcedRedownload && !task.preferences.forceRedownload) {
            task.copy(preferences = task.preferences.copy(forceRedownload = true))
        } else {
            task
        }

        val executionProcessId = "${task.id}_dl_${System.nanoTime()}"
        val job = scope.launch(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            com.junkfood.seal.util.UpgradeManager.ensureInitialized(appContext)
            val result = DownloadTaskExecutor.executeDownload(
                task = effectiveTask,
                videoInfo = state.videoInfo!!, // guarded: null check is on line 351
                onProgressUpdate = { progress, progressText ->
                    val current = taskStateMap[task] ?: return@executeDownload
                    if (current.downloadState is Running && !userCanceledTaskIds.contains(task.id)) {
                        synchronized(taskStateLock) {
                            taskStateMap[task] = current.copy(
                                downloadState = (current.downloadState as Running).copy(
                                    progress = progress,
                                    progressText = progressText
                                )
                            )
                        }
                        NotificationUtil.notifyProgress(
                            notificationId = task.id.hashCode(),
                            progress = (progress * 100).toInt(),
                            text = progressText,
                            title = current.viewState.title,
                            taskId = task.id
                        )
                    }
                },
                appContext = appContext,
                processId = executionProcessId,
            )

            result.onSuccess { pathList ->
                val currentBeforeWrite = taskStateMap[task] ?: return@onSuccess
                if (
                    currentBeforeWrite.downloadState !is Running ||
                        !isActive ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onSuccess
                }

                forceRedownloadTaskIds.remove(task.id)
                restartedTaskIds.remove(task.id)
                retryCountMap.remove(task.id)
                val primaryPath = pathList.firstOrNull()
                val updatedViewState =
                    if (primaryPath != null) {
                        val actualLen = java.io.File(primaryPath).length().toDouble()
                        if (actualLen > 0) {
                            currentBeforeWrite.viewState.copy(fileSizeApproxBytes = actualLen.toLong())
                        } else {
                            currentBeforeWrite.viewState
                        }
                    } else {
                        currentBeforeWrite.viewState
                    }

                val current = taskStateMap[task] ?: return@onSuccess
                if (current.downloadState !is Running) return@onSuccess
                taskStateMap[task] = current.copy(
                    downloadState = Completed(primaryPath),
                    viewState = updatedViewState,
                )

                runCatching {
                    DatabaseUtil.insertDownloadOperationSuspend(
                        DownloadOperation(
                            url = task.url,
                            title = updatedViewState.title,
                            status = "Completed",
                            timestamp = System.currentTimeMillis(),
                            filePath = primaryPath,
                            playlistIndex = (task.type as? TypeInfo.Playlist)?.index
                        )
                    )
                }.onFailure {
                    Log.e(TAG, "Failed to insert download operation: ${it.message}")
                }
                flushBackupNow()

                val notifId = task.id.hashCode()
                val notifText = appContext.getString(
                    if (pathList.isEmpty()) R.string.status_completed else R.string.download_finish_notification
                )
                val openIntent = FileUtil.createIntentForOpeningFile(primaryPath)
                val notifPendingIntent = if (openIntent != null) {
                    PendingIntent.getActivity(appContext, notifId, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                } else {
                    val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    PendingIntent.getActivity(appContext, notifId, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                }

                NotificationUtil.finishNotification(
                    notificationId = notifId,
                    title = current.viewState.title,
                    text = notifText,
                    filePath = primaryPath,
                    intent = notifPendingIntent
                )

                checkPlaylistCompletion(task)

                processQueue()
            }.onFailure { throwable ->
                if (
                    throwable is YoutubeDL.CanceledException ||
                        throwable is CancellationException ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onFailure
                }
                val currentBeforeRetry = taskStateMap[task] ?: return@onFailure
                if (currentBeforeRetry.downloadState !is Running || !isActive) return@onFailure

                val isNoSubs = throwable is com.junkfood.seal.download.engine.subtitle.model.SubtitleFailure.NoSubtitles ||
                        throwable.message?.contains("No subtitle", ignoreCase = true) == true
                val isRateLimited = SubtitleManager.isRateLimitOrBotError(throwable)
                val retries = (retryCountMap[task.id] ?: 0) + 1
                retryCountMap[task.id] = retries

                if (task.preferences.skipDownload && task.preferences.downloadSubtitle && isNoSubs) {
                    Log.w(TAG, "No subtitles available for task ${task.id}, marking as skipped.")
                    forceRedownloadTaskIds.remove(task.id)
                    restartedTaskIds.remove(task.id)
                    NotificationUtil.cancelNotification(task.id.hashCode())
                    val current = taskStateMap[task]
                    if (current != null && current.downloadState is Running && !userCanceledTaskIds.contains(task.id)) {
                        taskStateMap[task] = current.copy(
                            downloadState = Completed(null),
                            viewState = current.viewState.copy(title = "[No Subs] ${current.viewState.title}")
                        )
                        flushBackupNow()
                        checkPlaylistCompletion(task)
                        processQueue()
                    }
                    return@onFailure
                }

                // 2 internal retries with backoff delay
                if (retries <= 2 && (throwable !is IllegalStateException || throwable.message?.contains("FFmpeg", ignoreCase = true) != true)) {
                    val backoffDelay = SubtitleManager.getRetryBackoffDelayMs(retries, isRateLimited)
                    Log.w(TAG, "Task ${task.id} download failed ($retries/2). Retrying after ${backoffDelay}ms: ${throwable.message}")
                    delay(backoffDelay)

                    val current = taskStateMap[task]
                    if (
                        current != null &&
                            current.downloadState is Running &&
                            isActive &&
                            !userCanceledTaskIds.contains(task.id)
                    ) {
                        taskStateMap[task] = current.copy(downloadState = ReadyWithInfo)
                        processQueue()
                    }
                    return@onFailure
                }

                // If this is a playlist item, attempt fallback task if available
                if (task.type is TypeInfo.Playlist && !(task.type as TypeInfo.Playlist).isFallback) {
                    val latest = taskStateMap[task] ?: return@onFailure
                    if (
                        latest.downloadState !is Running ||
                            !isActive ||
                            userCanceledTaskIds.contains(task.id)
                    ) {
                        return@onFailure
                    }
                    val playlistType = task.type as TypeInfo.Playlist
                    val fallbackUrl = latest.viewState.url.ifEmpty { task.url }
                    val fallbackTask = task.copy(
                        url = fallbackUrl,
                        type = playlistType.copy(isFallback = true),
                        preferences = task.preferences.copy(
                            downloadPlaylist = false,
                            forceRedownload = isForcedRedownload
                        )
                    )
                    val oldState = taskStateMap.remove(task)
                    if (oldState != null && oldState.videoInfo != null) {
                        if (isForcedRedownload) forceRedownloadTaskIds.add(fallbackTask.id)
                        forceRedownloadTaskIds.remove(task.id)
                        restartedTaskIds.remove(task.id)
                        retryCountMap.remove(task.id)
                        retryCountMap.remove(fallbackTask.id)
                        synchronized(taskStateLock) {
                            taskStateMap[fallbackTask] = oldState.copy(downloadState = ReadyWithInfo)
                        }
                        processQueue()
                        return@onFailure
                    }
                }

                // Permanent failure for this item: Mark as Error and gracefully advance to the next item
                retryCountMap.remove(task.id)
                forceRedownloadTaskIds.remove(task.id)
                restartedTaskIds.remove(task.id)
                val current = taskStateMap[task] ?: return@onFailure
                if (current.downloadState !is Running || userCanceledTaskIds.contains(task.id)) return@onFailure
                taskStateMap[task] = current.copy(
                    downloadState = Error(throwable = throwable, action = Download)
                )
                flushBackupNow()

                DatabaseUtil.insertDownloadOperation(
                    DownloadOperation(
                        url = task.url,
                        title = current.viewState.title,
                        status = "Error",
                        errorMessage = throwable.message,
                        timestamp = System.currentTimeMillis(),
                        playlistIndex = (task.type as? TypeInfo.Playlist)?.index
                    )
                )

                NotificationUtil.notifyError(
                    title = current.viewState.title,
                    textId = R.string.download_error_professional,
                    notificationId = task.id.hashCode(),
                    report = throwable.stackTraceToString(),
                    taskId = task.id
                )

                checkPlaylistCompletion(task)

                // Anti-ban cooling-off delay before processing the next item in the playlist
                val cooldownDelay = SubtitleManager.getAntiBanDelayMs(isRateLimited)
                Log.d(TAG, "Item ${task.id} failed after retries. Applying anti-ban cooldown (${cooldownDelay}ms) before next item...")
                delay(cooldownDelay)

                processQueue()
            }
        }

        taskStateMap[task] = state.copy(
            downloadState = Running(job = job, taskId = executionProcessId)
        )
        job.start()
        return true
    }

    private fun executeCustomCommandTask(task: Task) {
        val template = (task.type as? TypeInfo.CustomCommand)?.template ?: return
        val state = taskStateMap[task] ?: return
        val isForcedRedownload = task.preferences.forceRedownload || forceRedownloadTaskIds.contains(task.id)
        val effectiveTask = if (isForcedRedownload && !task.preferences.forceRedownload) {
            task.copy(preferences = task.preferences.copy(forceRedownload = true))
        } else {
            task
        }

        val job = scope.launch(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            com.junkfood.seal.util.UpgradeManager.ensureInitialized(appContext)
            val result = DownloadTaskExecutor.executeCustomCommand(
                task = effectiveTask,
                template = template,
                onProgressUpdate = { progress, progressText ->
                    val current = taskStateMap[task] ?: return@executeCustomCommand
                    if (current.downloadState is Running && !userCanceledTaskIds.contains(task.id)) {
                        taskStateMap[task] = current.copy(
                            downloadState = (current.downloadState as Running).copy(
                                progress = progress,
                                progressText = progressText
                            )
                        )
                        NotificationUtil.makeNotificationForCustomCommand(
                            notificationId = task.id.hashCode(),
                            taskId = task.id,
                            progress = (progress * 100).toInt(),
                            templateName = template.name,
                            taskUrl = task.url,
                            text = progressText
                        )
                    }
                },
                appContext = appContext
            )

            result.onSuccess {
                forceRedownloadTaskIds.remove(task.id)
                val current = taskStateMap[task] ?: return@onSuccess
                if (current.downloadState !is Running || !isActive || userCanceledTaskIds.contains(task.id)) return@onSuccess
                taskStateMap[task] = current.copy(downloadState = Completed(null))
                flushBackupNow()
                NotificationUtil.finishNotification(
                    notificationId = task.id.hashCode(),
                    title = current.viewState.title,
                    text = appContext.getString(R.string.status_completed),
                    filePath = null
                )
                processQueue()
            }.onFailure { throwable ->
                if (
                    throwable is YoutubeDL.CanceledException ||
                        throwable is CancellationException ||
                        userCanceledTaskIds.contains(task.id)
                ) {
                    return@onFailure
                }
                forceRedownloadTaskIds.remove(task.id)
                val current = taskStateMap[task] ?: return@onFailure
                if (current.downloadState !is Running || !isActive) return@onFailure
                taskStateMap[task] = current.copy(
                    downloadState = Error(throwable = throwable, action = Download)
                )
                flushBackupNow()
                NotificationUtil.notifyError(
                    title = current.viewState.title,
                    textId = R.string.download_error_professional,
                    notificationId = task.id.hashCode(),
                    report = throwable.stackTraceToString(),
                    taskId = task.id
                )
                processQueue()
            }
        }

        taskStateMap[task] = state.copy(
            downloadState = Running(job = job, taskId = task.id)
        )
        job.start()
    }

    private fun checkPlaylistCompletion(completedTask: Task) {
        val playlistType = completedTask.type as? TypeInfo.Playlist ?: return
        val playlistUrl = playlistType.playlistUrl
        if (playlistUrl.isEmpty()) return

        val playlistTasks = taskStateMap.keys.filter {
            val type = it.type as? TypeInfo.Playlist ?: return@filter false
            type.playlistUrl == playlistUrl
        }
        if (playlistTasks.isEmpty()) return

        val allFinished = playlistTasks.all { task ->
            val state = taskStateMap[task]?.downloadState
            state is Completed || state is Error || state is Canceled
        }

        if (allFinished) {
            val verificationItems = playlistTasks.mapNotNull { task ->
                val type = task.type as? TypeInfo.Playlist ?: return@mapNotNull null
                val viewState = taskStateMap[task]?.viewState
                com.junkfood.seal.download.engine.playlist.PlaylistAuditItem(
                    index = type.index,
                    title = viewState?.title ?: task.url,
                    url = viewState?.url ?: task.url,
                    playlistUrl = type.playlistUrl,
                    playlistTitle = type.playlistTitle,
                    preferences = task.preferences
                )
            }.sortedBy { it.index }

            if (verificationItems.isNotEmpty()) {
                scope.launch(Dispatchers.IO) {
                    PlaylistVerifier.verifyAndRetryPlaylist(verificationItems)
                }
            }
        }
    }

    private suspend fun restoreQueueFromBackup() {
        val rawBackup = PreferenceUtil.decodeTaskListBackup()
        var reconciledAny = false
        val taskList = mutableMapOf<Task, Task.State>()

        for ((task, state) in rawBackup) {
            val previousState = state.downloadState
            val isInterrupted =
                previousState is FetchingInfo ||
                    previousState == Idle ||
                    previousState is Running ||
                    previousState == ReadyWithInfo

            if (!isInterrupted) {
                taskList[task] = state
                continue
            }

            val allowSingleUrlDiskLookup =
                previousState !is Running || previousState.progress >= 0.98f
            val completedPath =
                findExistingCompletedFilePath(task, allowDiskLookupForSingleUrl = allowSingleUrlDiskLookup)
            val resolvedState = reconcileInterruptedDownloadState(previousState, completedPath)
            if (resolvedState != previousState) {
                reconciledAny = true
            }
            taskList[task] = state.copy(downloadState = resolvedState)
        }

        queueMutex.withLock {
            taskList.forEach { (task, state) ->
                val alreadyExists =
                    taskStateMap.entries.any { (existingTask, existingState) ->
                        existingTask.id == task.id ||
                            (
                                isEquivalentTask(existingTask, task) &&
                                    (isActiveOrQueued(existingState.downloadState) || existingState.downloadState is Completed)
                                )
                    }
                if (!alreadyExists) {
                    taskStateMap[task] = state
                }
            }
        }
        if (reconciledAny) {
            flushBackupNow()
        }
    }

    private fun Map<Task, Task.State>.countRunning(): Int {
        return count { (_, state) ->
            state.downloadState is Running || state.downloadState is FetchingInfo
        }
    }

    /**
     * Returns true if there are any tasks that are currently active or waiting to be processed.
     * Used to decide whether the foreground service should be alive.
     * Includes Running, FetchingInfo, Idle (waiting to fetch), and ReadyWithInfo (waiting to download).
     */
    private fun Map<Task, Task.State>.hasActiveTasks(): Boolean {
        return any { (_, state) ->
            when (state.downloadState) {
                is Running, is FetchingInfo, Idle, ReadyWithInfo -> true
                else -> false
            }
        }
    }

    private fun Map<Task, Task.State>.trimTaskHistory(maxSize: Int = 300): Map<Task, Task.State> {
        return compactBackupEntries(this, maxSize)
    }

    private fun Task.State.copy(
        info: VideoInfo? = this.videoInfo,
        downloadState: DownloadState = this.downloadState,
        viewState: Task.ViewState = this.viewState,
    ): Task.State = Task.State(
        downloadState = downloadState,
        videoInfo = info,
        viewState = viewState,
    )

    fun checkExistingFile(task: Task): String? {
        val preferences = task.preferences
        val isSubtitleOnly = preferences.skipDownload && preferences.downloadSubtitle
        val playlistType = task.type as? TypeInfo.Playlist
        val playlistIndex = playlistType?.index ?: 0
        val rawPlaylistTitle = playlistType?.playlistTitle.orEmpty()
            .ifEmpty { preferences.newTitle }
            .removePrefix("[Subtitles] ")
            .removePrefix("[Subtitle] ")
            .trim()
        val cleanPlaylistName = FileUtil.cleanFileName(rawPlaylistTitle).trim()

        val baseDir = OutputTemplateBuilder.resolveBaseDirectory(preferences, preferences.extractAudio && !isSubtitleOnly)
        val state = taskStateMap[task]

        val candidateDirs = mutableListOf<File>()
        val customCmdDir = preferences.commandDirectory.trim()
        val defaultVideoDir =
            runCatching { com.junkfood.seal.util.VIDEO_DIRECTORY.getString().trim() }
                .getOrDefault("")
                .ifBlank { App.videoDownloadDir }
        val isGenericRootCmdDir =
            customCmdDir.equals(App.videoDownloadDir.trim(), ignoreCase = true) ||
                customCmdDir.equals(defaultVideoDir, ignoreCase = true)
        if (customCmdDir.isNotBlank() && !isGenericRootCmdDir) {
            candidateDirs.add(File(customCmdDir))
        } else {
            if (cleanPlaylistName.isNotEmpty() && cleanPlaylistName != "Playlist") {
                if (isSubtitleOnly) {
                    candidateDirs.add(File(baseDir, "[Subtitles] $cleanPlaylistName"))
                    candidateDirs.add(File(baseDir, "[Subtitle] $cleanPlaylistName"))
                }
                candidateDirs.add(File(baseDir, cleanPlaylistName))
            }
            val extractorKey = state?.videoInfo?.extractorKey?.takeIf { it.isNotBlank() }
            if (preferences.subdirectoryExtractor && extractorKey != null) {
                candidateDirs.add(File(baseDir, FileUtil.cleanFileName(extractorKey)))
            }
            candidateDirs.add(File(baseDir))
        }

        val rawUrl = task.url.ifEmpty { state?.viewState?.url.orEmpty() }
        val extractedId = FileCollisionResolver.extractVideoId(rawUrl, fallbackId = state?.videoInfo?.id.orEmpty()).trim()

        // Clean raw title: strip [Subtitle], [Subtitles], leading numbers/index formats like "001 - ", "#1 ", etc.
        val rawTitle = state?.viewState?.title.orEmpty()
            .removePrefix("[Subtitle] ")
            .removePrefix("[Subtitles] ")
            .replace(Regex("^#?\\d+([-\\s_:]+)?"), "")
            .trim()
        val isUrlTitle = rawTitle.startsWith("http://", ignoreCase = true) || rawTitle.startsWith("https://", ignoreCase = true)
        val cleanTitleStr = if (!isUrlTitle && rawTitle.isNotEmpty()) FileUtil.cleanFileName(rawTitle).trim() else ""

        val minSize = if (isSubtitleOnly) 50L else 1024L

        val isGenericId = extractedId.isBlank() ||
                extractedId.length < 6 ||
                extractedId.startsWith("item_", ignoreCase = true) ||
                extractedId.equals("watch", ignoreCase = true) ||
                extractedId.equals("playlist", ignoreCase = true) ||
                extractedId.equals("video", ignoreCase = true) ||
                extractedId.equals("embed", ignoreCase = true)

        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory) continue

            val files = dir.listFiles()?.filter { file ->
                val name = file.name
                file.isFile &&
                !name.endsWith(".part", ignoreCase = true) &&
                !name.endsWith(".ytdl", ignoreCase = true) &&
                !name.endsWith(".tmp", ignoreCase = true) &&
                !name.endsWith(".temp", ignoreCase = true) &&
                !isIntermediateStreamFileName(name) &&
                file.length() > minSize
            } ?: emptyList()

            for (file in files) {
                val fileName = file.name
                val lowerName = fileName.lowercase(Locale.ROOT)
                val isSubFile = lowerName.endsWith(".srt") ||
                        lowerName.endsWith(".vtt") ||
                        lowerName.endsWith(".ass") ||
                        lowerName.endsWith(".lrc")
                val isAudioExt = lowerName.endsWith(".mp3") ||
                        lowerName.endsWith(".m4a") ||
                        lowerName.endsWith(".opus") ||
                        lowerName.endsWith(".ogg") ||
                        lowerName.endsWith(".flac") ||
                        lowerName.endsWith(".wav") ||
                        lowerName.endsWith(".aac")
                val isVideoExt = lowerName.endsWith(".mp4") ||
                        lowerName.endsWith(".mkv") ||
                        lowerName.endsWith(".webm") ||
                        lowerName.endsWith(".mov") ||
                        lowerName.endsWith(".avi") ||
                        lowerName.endsWith(".flv") ||
                        lowerName.endsWith(".3gp") ||
                        lowerName.endsWith(".ts")
                val isAudioTask = !isSubtitleOnly && preferences.extractAudio

                if (isSubtitleOnly && !isSubFile) continue
                if (!isSubtitleOnly && isSubFile) continue
                if (isSubtitleOnly && preferences.subtitleLanguage.isNotBlank() && !preferences.subtitleLanguage.equals("all", ignoreCase = true)) {
                    val fileLangTag = com.junkfood.seal.download.engine.subtitle.download.SubtitleDownloader
                        .extractLanguageTagFromFileName(fileName)
                    if (fileLangTag != null && !com.junkfood.seal.download.engine.subtitle.discovery.LanguageMatcher
                            .matchesAnyLanguageTag(fileLangTag, preferences.subtitleLanguage)
                    ) {
                        continue
                    }
                }
                if (isAudioTask && !isAudioExt) continue
                if (!isSubtitleOnly && !isAudioTask && !isVideoExt) continue

                // 1. Exact Video ID match (minimum 6 chars, non-generic)
                if (!isGenericId && (fileName.contains("[$extractedId]") || fileName.contains("-$extractedId") || fileName.contains("_$extractedId"))) {
                    return file.absolutePath
                }

                // 2. Playlist item matching: check exact index prefix ONLY inside dedicated playlist folder
                // and verify the file does not belong to another video ID or completely unrelated title.
                val isDedicatedPlaylistDir =
                    cleanPlaylistName.isNotEmpty() &&
                        cleanPlaylistName != "Playlist" &&
                        !dir.absolutePath.equals(File(baseDir).absolutePath, ignoreCase = true)
                if (playlistIndex > 0 && isDedicatedPlaylistDir) {
                    val idxPrefix3 = String.format(Locale.ROOT, "%03d - ", playlistIndex)
                    val idxPrefix2 = String.format(Locale.ROOT, "%02d - ", playlistIndex)
                    val idxPrefix1 = String.format(Locale.ROOT, "%d - ", playlistIndex)
                    val hasMatchingIndexPrefix = fileName.startsWith(idxPrefix3) || fileName.startsWith(idxPrefix2) || fileName.startsWith(idxPrefix1)

                    if (hasMatchingIndexPrefix) {
                        val fileEmbeddedId = Regex("""\[([a-zA-Z0-9_-]{6,})]""").find(fileName)?.groupValues?.get(1)
                        val idConflicts = !isGenericId && !fileEmbeddedId.isNullOrBlank() && !fileEmbeddedId.equals(extractedId, ignoreCase = true)
                        if (!idConflicts) {
                            return file.absolutePath
                        }
                    }
                }

                // 3. Full title match (works whether playlist numbering is on or off, without loose substring collision)
                if (cleanTitleStr.length >= 6) {
                    val cleanFileStr = FileUtil.cleanFileName(fileName.substringBeforeLast('.')).trim()
                    if (cleanFileStr.equals(cleanTitleStr, ignoreCase = true) ||
                        (cleanTitleStr.length >= 12 && cleanFileStr.startsWith(cleanTitleStr, ignoreCase = true)) ||
                        (cleanFileStr.length >= 12 && cleanTitleStr.startsWith(cleanFileStr, ignoreCase = true))) {
                        return file.absolutePath
                    }
                }
            }
        }

        return null
    }

    companion object {
        private val INTERMEDIATE_STREAM_FILE_REGEX =
            Regex("""\.(?:f\d{2,5}|temp)\.[^.]+$""", RegexOption.IGNORE_CASE)

        internal fun compactBackupEntries(
            entriesMap: Map<Task, Task.State>,
            maxSize: Int = 300,
        ): Map<Task, Task.State> {
            return entriesMap.entries
                .sortedWith(
                    compareByDescending<Map.Entry<Task, Task.State>> {
                        isActiveOrQueued(it.value.downloadState)
                    }.thenByDescending {
                        it.key.timeCreated
                    }
                )
                .take(maxSize.coerceAtLeast(0))
                .associate { (task, state) ->
                    // Strip raw VideoInfo JSON blobs on terminal/paused tasks (ViewState retains all UI info).
                    val keepVideoInfo =
                        state.downloadState == ReadyWithInfo ||
                            state.downloadState is Running ||
                            state.downloadState is FetchingInfo
                    val compactState =
                        if (!keepVideoInfo && state.videoInfo != null) {
                            state.copy(videoInfo = null)
                        } else {
                            state
                        }
                    task to compactState
                }
        }

        internal fun isIntermediateStreamFileName(fileName: String): Boolean =
            INTERMEDIATE_STREAM_FILE_REGEX.containsMatchIn(fileName)

        internal fun isActiveOrQueued(state: DownloadState): Boolean =
            state == Idle ||
                state == ReadyWithInfo ||
                state is FetchingInfo ||
                state is Running

        internal fun shouldSkipDuplicateEnqueue(
            existingTask: Task,
            existingState: Task.State,
            newTask: Task,
            existingFileExists: Boolean,
        ): Boolean {
            if (!isEquivalentTask(existingTask, newTask)) return false
            val downloadState = existingState.downloadState
            if (isActiveOrQueued(downloadState)) return true
            return downloadState is Completed &&
                !newTask.preferences.forceRedownload &&
                existingFileExists
        }

        internal fun canReconcilePauseToCompleted(
            state: DownloadState,
            isPaused: Boolean,
            forceRedownload: Boolean,
        ): Boolean {
            if (!isPaused || forceRedownload) return false
            return state is Running && state.progress >= 0.98f
        }

        internal fun isEquivalentTask(a: Task, b: Task): Boolean {
            if (SocialMediaUrlNormalizer.normalizeUrl(a.url) != SocialMediaUrlNormalizer.normalizeUrl(b.url)) {
                return false
            }
            val sameType =
                when {
                    a.type is TypeInfo.URL && b.type is TypeInfo.URL -> true
                    a.type is TypeInfo.Playlist && b.type is TypeInfo.Playlist -> {
                        a.type.index == b.type.index &&
                            a.type.playlistTitle == b.type.playlistTitle &&
                            SocialMediaUrlNormalizer.normalizeUrl(a.type.playlistUrl) ==
                            SocialMediaUrlNormalizer.normalizeUrl(b.type.playlistUrl)
                    }
                    a.type is TypeInfo.CustomCommand && b.type is TypeInfo.CustomCommand -> {
                        a.type.template.id == b.type.template.id
                    }
                    else -> false
                }
            if (!sameType) return false

            return a.preferences.skipDownload == b.preferences.skipDownload &&
                a.preferences.downloadSubtitle == b.preferences.downloadSubtitle &&
                a.preferences.extractAudio == b.preferences.extractAudio &&
                a.preferences.formatIdString == b.preferences.formatIdString &&
                a.preferences.videoResolution == b.preferences.videoResolution &&
                a.preferences.videoFormat == b.preferences.videoFormat &&
                a.preferences.audioQuality == b.preferences.audioQuality &&
                a.preferences.audioFormat == b.preferences.audioFormat &&
                a.preferences.convertAudio == b.preferences.convertAudio &&
                a.preferences.audioConvertFormat == b.preferences.audioConvertFormat
        }

        internal fun reconcileInterruptedDownloadState(
            previousState: DownloadState,
            completedFilePath: String?,
        ): DownloadState {
            val isInterrupted =
                previousState is FetchingInfo ||
                    previousState == Idle ||
                    previousState is Running ||
                    previousState == ReadyWithInfo
            if (!isInterrupted) return previousState

            if (!completedFilePath.isNullOrBlank()) {
                return Completed(completedFilePath)
            }

            return when (previousState) {
                is FetchingInfo, Idle -> Canceled(action = FetchInfo, isPaused = true)
                is Running -> Canceled(action = Download, progress = previousState.progress, isPaused = true)
                ReadyWithInfo -> Canceled(action = Download, progress = null, isPaused = true)
                else -> previousState
            }
        }
    }
}
