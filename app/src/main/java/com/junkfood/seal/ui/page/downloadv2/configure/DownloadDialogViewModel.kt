package com.junkfood.seal.ui.page.downloadv2.configure

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.TaskFactory
import com.junkfood.seal.util.CONFIGURE
import com.junkfood.seal.util.CUSTOM_COMMAND
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FORMAT_SELECTION
import com.junkfood.seal.util.PlaylistResult
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "DownloadDialogViewModel"

class DownloadDialogViewModel(private val downloader: DownloaderV2) : ViewModel() {

    sealed interface SelectionState {
        data object Idle : SelectionState
        data class PlaylistSelection(
            val result: PlaylistResult,
            val preferences: DownloadUtil.DownloadPreferences =
                DownloadUtil.DownloadPreferences.createFromPreferences(),
            val initialDownloadType: com.junkfood.seal.util.DownloadType? = null,
        ) : SelectionState
        data class FormatSelection(
            val info: VideoInfo,
            val playlistTasks: List<TaskFactory.TaskWithState>? = null,
            val audioOnly: Boolean = false,
            val isSubtitleOnly: Boolean = false,
            val preferences: DownloadUtil.DownloadPreferences =
                DownloadUtil.DownloadPreferences.createFromPreferences(),
        ) : SelectionState
    }

    sealed interface SheetState {
        data object InputUrl : SheetState
        data class Configure(
            val urlList: List<String>,
            val forceRedownload: Boolean = false,
        ) : SheetState
        data class Loading(val taskKey: String, val job: Job) : SheetState
        data class Error(val action: Action, val throwable: Throwable) : SheetState
    }

    sealed interface SheetValue {
        data object Expanded : SheetValue
        data object Hidden : SheetValue
    }

    sealed interface Action {
        data object HideSheet : Action
        data class ShowSheet(
            val urlList: List<String>? = null,
            val forceRedownload: Boolean = false,
            val bypassConfigure: Boolean = false,
        ) : Action
        data class ProceedWithURLs(
            val urlList: List<String>,
            val forceRedownload: Boolean = false,
            val bypassConfigure: Boolean = false,
        ) : Action
        data object Reset : Action
        data class FetchPlaylist(
            val url: String,
            val preferences: DownloadUtil.DownloadPreferences,
            val downloadType: com.junkfood.seal.util.DownloadType? = null,
        ) : Action
        data class FetchFormats(
            val url: String,
            val audioOnly: Boolean,
            val preferences: DownloadUtil.DownloadPreferences,
            val playlistTasks: List<TaskFactory.TaskWithState> = emptyList(),
        ) : Action
        data class DownloadWithPreset(
            val urlList: List<String>,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action
        data class RunCommand(
            val url: String,
            val template: CommandTemplate,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action
        data class FetchPlaylistSubtitleFormats(
            val firstVideoUrl: String,
            val playlistTasks: List<TaskFactory.TaskWithState>,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action
        data object Cancel : Action
    }

    private val mSelectionStateFlow = MutableStateFlow<SelectionState>(SelectionState.Idle)
    private val mSheetStateFlow = MutableStateFlow<SheetState>(SheetState.InputUrl)
    private val mSheetValueFlow = MutableStateFlow<SheetValue>(SheetValue.Hidden)
    private val mPendingPlaylistSyncUrl = MutableStateFlow<String?>(null)
    private val mPendingCookieProfileUrl = MutableStateFlow<String?>(null)

    val selectionStateFlow = mSelectionStateFlow.asStateFlow()
    val sheetStateFlow = mSheetStateFlow.asStateFlow()
    val sheetValueFlow = mSheetValueFlow.asStateFlow()
    val pendingPlaylistSyncUrl = mPendingPlaylistSyncUrl.asStateFlow()
    val pendingCookieProfileUrl = mPendingCookieProfileUrl.asStateFlow()

    fun openPlaylistSync(url: String) {
        if (url.isNotBlank()) {
            mPendingPlaylistSyncUrl.value = url
        }
    }

    fun consumePlaylistSyncUrl() {
        mPendingPlaylistSyncUrl.value = null
    }

    fun openCookieProfile(url: String) {
        if (url.isNotBlank()) {
            mPendingCookieProfileUrl.value = url
        }
    }

    fun consumeCookieProfileUrl() {
        mPendingCookieProfileUrl.value = null
    }

    // تتبع العمليات الجارية لمنع التكرار وللتنظيف الآمن
    private val activeJobs = mutableMapOf<String, Job>()
    private var pendingForceRedownload: Boolean = false
    private var pendingBypassConfigure: Boolean = false

    fun postAction(action: Action) {
        when (action) {
            is Action.ProceedWithURLs -> proceedWithUrls(action)
            is Action.FetchFormats -> fetchFormat(action)
            is Action.FetchPlaylist -> fetchPlaylist(action)
            is Action.FetchPlaylistSubtitleFormats -> fetchPlaylistSubtitleFormats(action)
            is Action.DownloadWithPreset -> downloadWithPreset(action.urlList, action.preferences)
            is Action.RunCommand -> runCommand(action.url, action.template, action.preferences)
            Action.HideSheet -> hideDialog()
            is Action.ShowSheet -> showDialog(action)
            Action.Cancel -> cancel()
            Action.Reset -> reset()
        }
    }

    // ——— URL helpers ———

    private fun sanitizeUrls(urlList: List<String>, notifyIfTruncated: Boolean = false): List<String> {
        val allValid =
            urlList
                .flatMap {
                    val extracted = com.junkfood.seal.util.SocialMediaUrlNormalizer.extractAndNormalizeUrls(it)
                    if (extracted.isNotEmpty()) extracted else listOf(com.junkfood.seal.util.SocialMediaUrlNormalizer.normalizeUrl(it.trim()))
                }
                .filter { isValidUrl(it) }
                .distinct()
        if (notifyIfTruncated && allValid.size > MAX_URLS_PER_BATCH) {
            com.junkfood.seal.util.ToastUtil.makeToast(
                com.junkfood.seal.App.context.getString(
                    com.junkfood.seal.R.string.batch_links_limit_warning,
                    MAX_URLS_PER_BATCH,
                )
            )
        }
        return allValid.take(MAX_URLS_PER_BATCH)
    }

    private fun isValidUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)

    // ——— Actions ———

    private fun proceedWithUrls(action: Action.ProceedWithURLs) {
        val validUrls = sanitizeUrls(action.urlList, notifyIfTruncated = true)
        if (validUrls.isEmpty()) {
            com.junkfood.seal.util.ToastUtil.makeToast(com.junkfood.seal.R.string.url_validation_error)
            return
        }
        val forceRedownload = action.forceRedownload || pendingForceRedownload
        val bypassConfigure = action.bypassConfigure || pendingBypassConfigure
        pendingForceRedownload = false
        pendingBypassConfigure = false
        if (!CONFIGURE.getBoolean() && !bypassConfigure) {
            dispatchDirectDownload(validUrls, forceRedownload)
            return
        }
        mSheetStateFlow.update {
            SheetState.Configure(validUrls, forceRedownload = forceRedownload)
        }
    }

    private fun dispatchDirectDownload(validUrls: List<String>, forceRedownload: Boolean) {
        val basePreferences = DownloadUtil.DownloadPreferences.createFromPreferences()
        val preferences =
            if (forceRedownload) basePreferences.copy(forceRedownload = true) else basePreferences
        if (CUSTOM_COMMAND.getBoolean()) {
            val template = PreferenceUtil.getTemplate()
            validUrls.forEach { url -> runCommand(url, template, preferences) }
            hideDialog()
        } else if (
            FORMAT_SELECTION.getBoolean() &&
                validUrls.size == 1 &&
                !preferences.downloadPlaylist
        ) {
            fetchFormat(
                Action.FetchFormats(
                    url = validUrls.first(),
                    audioOnly = preferences.extractAudio,
                    preferences = preferences,
                )
            )
        } else {
            downloadWithPreset(validUrls, preferences)
            hideDialog()
        }
    }

    private fun fetchPlaylist(action: Action.FetchPlaylist) {
        val (url, preferences) = action
        val taskKey = "FetchPlaylist_$url"

        // حماية من تكرار الطلبات
        if (activeJobs.containsKey(taskKey)) return

        val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                com.junkfood.seal.util.UpgradeManager.ensureInitialized(com.junkfood.seal.App.context)
                DownloadUtil.getPlaylistOrVideoInfo(
                    playlistURL = url,
                    downloadPreferences = preferences,
                    taskKey = taskKey,
                ).onSuccess { info ->
                    if (!isActive) return@onSuccess
                    when (info) {
                        is PlaylistResult -> {
                            if (preferences.downloadPlaylist && !info.entries.isNullOrEmpty()) {
                                mSelectionStateFlow.update {
                                    SelectionState.PlaylistSelection(
                                        result = info,
                                        preferences = preferences,
                                        initialDownloadType = action.downloadType,
                                    )
                                }
                                withContext(Dispatchers.Main) { dismissSheet() }
                            } else {
                                // Default to the first video in the playlist if user didn't request a playlist
                                val rawEntryUrl = info.entries?.firstOrNull()?.url
                                val entryId = info.entries?.firstOrNull()?.id
                                val firstVideoUrl = when {
                                    rawEntryUrl?.startsWith("http://", ignoreCase = true) == true || rawEntryUrl?.startsWith("https://", ignoreCase = true) == true -> rawEntryUrl
                                    rawEntryUrl?.startsWith("watch?v=", ignoreCase = true) == true -> "https://www.youtube.com/$rawEntryUrl"
                                    !entryId.isNullOrEmpty() -> "https://www.youtube.com/watch?v=$entryId"
                                    else -> url
                                }
                                val isAudioOnly = preferences.extractAudio
                                val isSubOnly = preferences.skipDownload && preferences.downloadSubtitle

                                DownloadUtil.fetchVideoInfoFromUrl(
                                    url = firstVideoUrl,
                                    taskKey = taskKey,
                                    preferences = preferences,
                                ).onSuccess { firstVideoInfo ->
                                    if (!isActive) return@onSuccess
                                    mSelectionStateFlow.update {
                                        SelectionState.FormatSelection(
                                            info = firstVideoInfo,
                                            audioOnly = isAudioOnly,
                                            isSubtitleOnly = isSubOnly,
                                            preferences = preferences,
                                        )
                                    }
                                    withContext(Dispatchers.Main) { dismissSheet() }
                                }.onFailure { th ->
                                    if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                                        return@onFailure
                                    }
                                    mSheetStateFlow.update {
                                        SheetState.Error(action = action, throwable = th)
                                    }
                                }
                            }
                        }
                        is VideoInfo -> {
                            val isAudioOnly = preferences.extractAudio
                            val isSubOnly = preferences.skipDownload && preferences.downloadSubtitle

                            mSelectionStateFlow.update {
                                SelectionState.FormatSelection(
                                    info = info,
                                    audioOnly = isAudioOnly,
                                    isSubtitleOnly = isSubOnly,
                                    preferences = preferences,
                                )
                            }
                            withContext(Dispatchers.Main) { dismissSheet() }
                        }
                    }
                }.onFailure { th ->
                    if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                        return@onFailure
                    }
                    mSheetStateFlow.update {
                        SheetState.Error(action = action, throwable = th)
                    }
                }
            } catch (th: Throwable) {
                if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                    return@launch
                }
                mSheetStateFlow.update {
                    SheetState.Error(action = action, throwable = th)
                }
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    activeJobs.remove(taskKey)
                }
            }
        }

        activeJobs[taskKey] = job
        mSheetValueFlow.update { SheetValue.Expanded }
        mSheetStateFlow.update { SheetState.Loading(taskKey = taskKey, job = job) }
        job.start()
    }

    private fun fetchFormat(action: Action.FetchFormats) {
        val url = action.url
        val preferences = action.preferences

        val taskKey = "fetch_format_$url"
        if (activeJobs.containsKey(taskKey)) return

        val isAudioOnly = action.audioOnly || preferences.extractAudio
        val isSubOnly = preferences.skipDownload && preferences.downloadSubtitle

        val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                com.junkfood.seal.util.UpgradeManager.ensureInitialized(com.junkfood.seal.App.context)
                DownloadUtil.fetchVideoInfoFromUrl(
                    url = url,
                    taskKey = taskKey,
                    preferences = preferences,
                )
                    .onSuccess { info ->
                        if (!isActive) return@onSuccess
                        mSelectionStateFlow.update {
                            SelectionState.FormatSelection(
                                info = info,
                                playlistTasks = action.playlistTasks.ifEmpty { null },
                                audioOnly = isAudioOnly,
                                isSubtitleOnly = isSubOnly,
                                preferences = preferences,
                            )
                        }
                        withContext(Dispatchers.Main) { dismissSheet() }
                    }
                    .onFailure { th ->
                        if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                            return@onFailure
                        }
                        mSheetStateFlow.update {
                            SheetState.Error(action = action, throwable = th)
                        }
                    }
            } catch (th: Throwable) {
                if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                    return@launch
                }
                mSheetStateFlow.update {
                    SheetState.Error(action = action, throwable = th)
                }
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    activeJobs.remove(taskKey)
                }
            }
        }
        activeJobs[taskKey] = job
        mSheetValueFlow.update { SheetValue.Expanded }
        mSheetStateFlow.update { SheetState.Loading(taskKey = taskKey, job = job) }
        job.start()
    }

    private fun fetchPlaylistSubtitleFormats(action: Action.FetchPlaylistSubtitleFormats) {
        val url = action.firstVideoUrl
        val preferences = action.preferences
        val playlistTasks = action.playlistTasks

        val taskKey = "fetch_playlist_subtitles_$url"
        if (activeJobs.containsKey(taskKey)) return

        val isPlaylistUrl = url.contains("list=", ignoreCase = true) || preferences.downloadPlaylist

        val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                com.junkfood.seal.util.UpgradeManager.ensureInitialized(com.junkfood.seal.App.context)
                val effectiveTasks = if (playlistTasks.isEmpty() && isPlaylistUrl) {
                    val playlistInfoRes = DownloadUtil.getPlaylistOrVideoInfo(url, preferences, taskKey = taskKey)
                    val playlistResult = playlistInfoRes.getOrNull()
                    if (playlistResult is PlaylistResult && !playlistResult.entries.isNullOrEmpty()) {
                        val indices = playlistResult.entries.indices.map { it + 1 }
                        TaskFactory.createWithPlaylistResult(
                            playlistUrl = url,
                            indexList = indices,
                            playlistResult = playlistResult,
                            preferences = preferences
                        )
                    } else {
                        playlistTasks
                    }
                } else {
                    playlistTasks
                }

                if (!isActive) return@launch

                val fetchUrl = effectiveTasks.firstOrNull()?.task?.url?.takeIf { it.isNotBlank() } ?: url
                val isDirectWatchUrl = fetchUrl.contains("watch?v=", ignoreCase = true) ||
                        fetchUrl.contains("youtu.be/", ignoreCase = true) ||
                        fetchUrl.contains("/shorts/", ignoreCase = true)
                val fetchIndex = if (!isDirectWatchUrl && (fetchUrl.contains("list=", ignoreCase = true) || fetchUrl.contains("/playlist", ignoreCase = true))) 1 else null

                DownloadUtil.fetchVideoInfoFromUrl(
                    url = fetchUrl,
                    playlistIndex = fetchIndex,
                    taskKey = taskKey,
                    preferences = preferences,
                )
                    .onSuccess { info ->
                        if (!isActive) return@onSuccess
                        mSelectionStateFlow.update {
                            SelectionState.FormatSelection(
                                info = info,
                                playlistTasks = effectiveTasks.ifEmpty { null },
                                audioOnly = preferences.extractAudio,
                                isSubtitleOnly = preferences.skipDownload && preferences.downloadSubtitle,
                                preferences = preferences,
                            )
                        }
                        withContext(Dispatchers.Main) { dismissSheet() }
                    }
                    .onFailure { th ->
                        if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                            return@onFailure
                        }
                        Log.e(TAG, "fetchPlaylistSubtitleFormats failed", th)
                        mSheetStateFlow.update {
                            SheetState.Error(action = action, throwable = th)
                        }
                    }
            } catch (th: Throwable) {
                if (!isActive || th is kotlinx.coroutines.CancellationException || th is YoutubeDL.CanceledException) {
                    return@launch
                }
                Log.e(TAG, "fetchPlaylistSubtitleFormats exception", th)
                mSheetStateFlow.update {
                    SheetState.Error(action = action, throwable = th)
                }
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    activeJobs.remove(taskKey)
                }
            }
        }
        activeJobs[taskKey] = job
        mSheetValueFlow.update { SheetValue.Expanded }
        mSheetStateFlow.update { SheetState.Loading(taskKey = taskKey, job = job) }
        job.start()
    }

    private fun downloadWithPreset(
        urlList: List<String>,
        preferences: DownloadUtil.DownloadPreferences,
    ) {
        val validUrls = sanitizeUrls(urlList).filter { isValidUrl(it) }
        validUrls.forEach { url ->
            val isPlaylistUrl = preferences.downloadPlaylist || ((url.contains("list=", ignoreCase = true) || url.contains("/playlist", ignoreCase = true)) && !url.contains("watch?v=", ignoreCase = true) && !url.contains("youtu.be/", ignoreCase = true))
            if (isPlaylistUrl) {
                val taskKey = "FetchAndDownload_$url"
                if (activeJobs.containsKey(taskKey)) return@forEach

                val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                    try {
                        com.junkfood.seal.util.UpgradeManager.ensureInitialized(com.junkfood.seal.App.context)
                        DownloadUtil.getPlaylistOrVideoInfo(url, preferences, taskKey = taskKey)
                            .onSuccess { info ->
                                if (!isActive) return@onSuccess
                                if (info is PlaylistResult && !info.entries.isNullOrEmpty()) {
                                    val indices = info.entries.indices.map { it + 1 }
                                    val tasks = TaskFactory.createWithPlaylistResult(
                                        playlistUrl = url,
                                        indexList = indices,
                                        playlistResult = info,
                                        preferences = preferences
                                    )
                                    tasks.forEach { taskWithState ->
                                        downloader.enqueue(taskWithState)
                                    }
                                } else {
                                    downloader.enqueue(Task(url = url, preferences = preferences))
                                }
                            }
                            .onFailure {
                                if (!isActive) return@onFailure
                                downloader.enqueue(Task(url = url, preferences = preferences))
                            }
                    } catch (e: Exception) {
                        if (!isActive || e is kotlinx.coroutines.CancellationException || e is YoutubeDL.CanceledException) {
                            return@launch
                        }
                        downloader.enqueue(Task(url = url, preferences = preferences))
                    } finally {
                        withContext(Dispatchers.Main + NonCancellable) {
                            activeJobs.remove(taskKey)
                        }
                    }
                }
                activeJobs[taskKey] = job
                job.start()
            } else {
                downloader.enqueue(Task(url = url, preferences = preferences))
            }
        }
        dismissSheet()
    }

    private fun runCommand(
        url: String,
        template: CommandTemplate,
        preferences: DownloadUtil.DownloadPreferences,
    ) {
        if (!isValidUrl(url)) return

        val task = Task(
            url = url,
            type = Task.TypeInfo.CustomCommand(template = template),
            preferences = preferences,
        )
        downloader.enqueue(task)
        dismissSheet()
    }

    // ——— Sheet control ———

    /** إخفاء الورقة مع إلغاء أي عملية تحميل جارية (للاستخدام مع زر الرجوع/الإلغاء) */
    private fun hideDialog() {
        val currentState = mSheetStateFlow.value
        if (currentState is SheetState.Loading) {
            cancelLoading(currentState)
        }
        dismissSheet()
    }

    /** إخفاء الورقة وإعادة تعيين الحالة دون إلغاء Jobs (للاستخدام بعد اكتمال العملية) */
    private fun dismissSheet() {
        mSheetValueFlow.update { SheetValue.Hidden }
        mSheetStateFlow.update { SheetState.InputUrl }
    }

    private fun showDialog(action: Action.ShowSheet) {
        val validUrls =
            action.urlList?.let { sanitizeUrls(it, notifyIfTruncated = true) }.orEmpty()
        if (validUrls.isNotEmpty()) {
            pendingForceRedownload = false
            pendingBypassConfigure = false
            if (!CONFIGURE.getBoolean() && !action.bypassConfigure && !action.forceRedownload) {
                dispatchDirectDownload(validUrls, forceRedownload = false)
                return
            }
            mSheetStateFlow.update {
                SheetState.Configure(validUrls, forceRedownload = action.forceRedownload)
            }
        } else {
            pendingForceRedownload = action.forceRedownload
            pendingBypassConfigure = action.bypassConfigure
            mSheetStateFlow.update { SheetState.InputUrl }
        }
        mSheetValueFlow.update { SheetValue.Expanded }
    }

    private fun cancel(): Boolean {
        val state = mSheetStateFlow.value
        return if (state is SheetState.Loading) {
            cancelLoading(state)
        } else {
            false
        }
    }

    private fun cancelLoading(state: SheetState.Loading): Boolean {
        val destroyed = try {
            YoutubeDL.destroyProcessById(id = state.taskKey)
        } catch (_: Exception) {
            false
        }
        state.job.cancel()
        activeJobs.remove(state.taskKey)
        // إعادة تعيين الحالة فوراً لتجنب بقاء Loading معلقة
        mSheetStateFlow.update { SheetState.InputUrl }
        return destroyed
    }

    private fun reset() {
        // إلغاء جميع العمليات الجارية
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()

        // إعادة تعيين كل الحالات
        mSelectionStateFlow.update { SelectionState.Idle }
        mSheetStateFlow.update { SheetState.InputUrl }
        mSheetValueFlow.update { SheetValue.Hidden }
    }

    // Retrieves the current Config pre-populated with current global download settings.
    fun getConfigForTask(taskId: Int): Config {
        return Config(
            subtitleLanguage = com.junkfood.seal.util.SUBTITLE_LANGUAGE.getString(),
            downloadPath = com.junkfood.seal.App.videoDownloadDir,
        )
    }

    // Applies edited Config changes and persists them globally.
    fun applyEditorChanges(taskId: Int, newConfig: Config) {
        val current = Config()
        Config.updatePreferences(newValue = newConfig, oldValue = current)
        val trimmedPath = newConfig.downloadPath?.trim()
        if (!trimmedPath.isNullOrEmpty() && trimmedPath != com.junkfood.seal.App.videoDownloadDir) {
            val isPlayRestricted =
                com.junkfood.seal.App.isPlayStoreBuild() &&
                    android.os.Build.VERSION.SDK_INT >= 30
            if (!isPlayRestricted || com.junkfood.seal.util.FileUtil.isDirectPathWritable(trimmedPath)) {
                com.junkfood.seal.App.videoDownloadDir = trimmedPath
                com.junkfood.seal.util.VIDEO_DIRECTORY.updateString(trimmedPath)
            } else {
                com.junkfood.seal.util.ToastUtil.makeToast(com.junkfood.seal.R.string.invalid_input)
            }
        }
    }

    // ——— Lifecycle ———

    override fun onCleared() {
        super.onCleared()
        activeJobs.values.forEach { job ->
            try {
                job.cancel()
            } catch (_: Exception) {
                // تجاهل أي خطأ أثناء الإلغاء
            }
        }
        activeJobs.clear()
    }

    private companion object {
        const val MAX_URLS_PER_BATCH = 50
    }
}
