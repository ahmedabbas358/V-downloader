package com.junkfood.seal

import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.getSystemService
import com.google.android.material.color.DynamicColors
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.DownloaderV2Impl
import com.junkfood.seal.ui.page.download.HomePageViewModel
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.settings.directory.Directory
import com.junkfood.seal.ui.page.settings.network.CookiesViewModel
import com.junkfood.seal.ui.page.videolist.VideoListViewModel
import com.junkfood.seal.util.AUDIO_DIRECTORY
import com.junkfood.seal.util.COMMAND_DIRECTORY
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.FileUtil.createEmptyFile
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.junkfood.seal.util.FileUtil.getExternalDownloadDirectory
import com.junkfood.seal.util.FileUtil.getExternalPrivateDownloadDirectory
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.SDCARD_URI
import com.junkfood.seal.util.UpdateUtil
import com.junkfood.seal.util.UpgradeManager
import com.junkfood.seal.util.VIDEO_DIRECTORY
import com.junkfood.seal.util.YT_DLP_VERSION
import com.junkfood.seal.util.YT_DLP_UPDATE_TIME
import com.junkfood.seal.util.PreferenceUtil.getLong
import com.junkfood.seal.util.AUTO_PLAYLIST_SYNC
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.worker.PlaylistSyncWorker
import com.junkfood.seal.worker.YtDlpUpdateWorker
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import com.tencent.mmkv.MMKV
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class App : Application() {
    private val crashHandlerTriggered = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun resolveCurrentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()?.let { return it }
        }
        return runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
        }.getOrDefault(packageName)
    }

    override fun onCreate() {
        super.onCreate()
        context = applicationContext
        packageInfo =
            packageManager.run {
                if (Build.VERSION.SDK_INT >= 33)
                    getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                else getPackageInfo(packageName, 0)
            }
        applicationScope = CoroutineScope(SupervisorJob())

        // Keep :crash UI isolated from MMKV/Koin/Room/WorkManager in the dying main process.
        if (resolveCurrentProcessName().endsWith(":crash")) {
            return
        }

        MMKV.initialize(this)

        val koinApp = startKoin {
            androidLogger()
            androidContext(this@App)
            modules(
                module {
                    single<DownloaderV2> { DownloaderV2Impl(androidContext()) }
                    single { EntitlementRepository(androidContext()) }
                    viewModel { DownloadDialogViewModel(downloader = get()) }
                    viewModel { HomePageViewModel(downloaderV2 = get()) }
                    viewModel { CookiesViewModel() }
                    viewModel { VideoListViewModel() }
                }
            )
        }

        koinApp.koin.get<EntitlementRepository>().initialize()

        DynamicColors.applyToActivitiesIfAvailable(this)

        clipboard = getSystemService()!!
        connectivityManager = getSystemService()!!

        applicationScope.launch((Dispatchers.IO)) {
            try {
                UpgradeManager.ensureNativeEnvironment(this@App)
                UpgradeManager.checkAndRunMigrations(this@App)
                com.junkfood.seal.util.DatabaseUtil.initDatabase()
                DownloadUtil.getCookiesContentFromDatabase().getOrNull()?.let {
                    FileUtil.writeContentToFile(it, getCookiesFile())
                }
                if (!isPlayStoreBuild()) {
                    UpdateUtil.deleteOutdatedApk()

                    // Keep yt-dlp binary up-to-date in non-Play builds (Play delivers updates via Store)
                    runCatching {
                        val lastUpdateTime = YT_DLP_UPDATE_TIME.getLong(0L)
                        val twelveHours = 12 * 3600 * 1000L
                        if (System.currentTimeMillis() - lastUpdateTime > twelveHours) {
                            UpdateUtil.updateYtDlp()
                        }
                    }
                }
            } catch (th: Throwable) {
                withContext(Dispatchers.Main) { startCrashReportActivity(th) }
            }
        }

        videoDownloadDir = VIDEO_DIRECTORY.getString(getExternalDownloadDirectory().absolutePath)

        audioDownloadDir = AUDIO_DIRECTORY.getString(File(videoDownloadDir, "Audio").absolutePath)
        if (!PreferenceUtil.containsKey(COMMAND_DIRECTORY)) {
            COMMAND_DIRECTORY.updateString(videoDownloadDir)
        }
        if (Build.VERSION.SDK_INT >= 26) NotificationUtil.createNotificationChannel()

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            if (crashHandlerTriggered.compareAndSet(false, true)) {
                val launched = startCrashReportActivity(e)
                if (launched) {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }
            previousHandler?.uncaughtException(thread, e)
        }

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
                override fun onActivityStarted(activity: android.app.Activity) {
                    val wasInBackground = activeStartedActivities == 0
                    activeStartedActivities++
                    isAppInForeground = true
                    if (wasInBackground) {
                        org.koin.core.context.GlobalContext.getOrNull()
                            ?.getOrNull<DownloaderV2>()
                            ?.onAppEnteredForeground()
                    }
                }
                override fun onActivityResumed(activity: android.app.Activity) = Unit
                override fun onActivityPaused(activity: android.app.Activity) = Unit
                override fun onActivityStopped(activity: android.app.Activity) {
                    activeStartedActivities = (activeStartedActivities - 1).coerceAtLeast(0)
                    if (activeStartedActivities == 0 && !activity.isChangingConfigurations) {
                        isAppInForeground = false
                        if (!com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(applicationContext)) {
                            org.koin.core.context.GlobalContext.getOrNull()
                                ?.getOrNull<DownloaderV2>()
                                ?.pauseActiveForMissingBackgroundPermission()
                            CustomCommandRunner.cancelForBackgroundRestriction()
                            stopService()
                        }
                    }
                }
                override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
                override fun onActivityDestroyed(activity: android.app.Activity) = Unit
            }
        )

        setupWorkManager()
        refreshAppShortcuts(this)
    }

    private fun setupWorkManager() {
        val workManager = WorkManager.getInstance(this)
        if (!isPlayStoreBuild()) {
            val updateRequest = PeriodicWorkRequestBuilder<YtDlpUpdateWorker>(1, TimeUnit.DAYS)
                .build()
            workManager.enqueueUniquePeriodicWork(
                "YtDlpUpdateWork",
                ExistingPeriodicWorkPolicy.KEEP,
                updateRequest
            )
        } else {
            workManager.cancelUniqueWork("YtDlpUpdateWork")
        }
        updatePlaylistSyncSchedule(AUTO_PLAYLIST_SYNC.getBoolean())
    }

    private fun startCrashReportActivity(th: Throwable): Boolean {
        th.printStackTrace()
        return runCatching {
            val header = runCatching { getVersionReport() }
                .getOrDefault("App crash report\n")
            val report = (header + "\n" + th.stackTraceToString()).take(120_000)
            startActivity(
                Intent(this, CrashReportActivity::class.java)
                    .setAction("$packageName.error_report")
                    .apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        putExtra("error_report", report)
                    }
            )
            true
        }.getOrElse { launchError ->
            launchError.printStackTrace()
            false
        }
    }

    companion object {
        lateinit var clipboard: ClipboardManager
        lateinit var videoDownloadDir: String
        lateinit var audioDownloadDir: String
        lateinit var applicationScope: CoroutineScope
        lateinit var connectivityManager: ConnectivityManager
        lateinit var packageInfo: PackageInfo

        // Thread-safe service state tracking.
        // isServiceRunning is set to true only after onServiceConnected fires.
        @Volatile var isServiceRunning = false

        // True while any Activity is in the started (visible) foreground state.
        @Volatile var isAppInForeground = false

        private var activeStartedActivities = 0

        // Prevents duplicate concurrent calls to startForegroundService.
        @Volatile internal var isStartingService = false

        private val mainHandler = Handler(Looper.getMainLooper())

        private val connection =
            object : ServiceConnection {
                override fun onServiceConnected(className: ComponentName, service: IBinder) {
                    isServiceRunning = true
                    isStartingService = false
                    Log.d("App", "DownloadService connected.")
                }

                override fun onServiceDisconnected(arg0: ComponentName) {
                    // System killed the service unexpectedly; allow restart on next demand.
                    isServiceRunning = false
                    isStartingService = false
                    Log.w("App", "DownloadService disconnected unexpectedly.")
                }
            }

        /**
         * Starts the foreground download service.
         *
         * IMPORTANT: startForegroundService() MUST be called from the main thread on
         * Android 8+ (API 26+), and Android 16 (API 36) enforces this even more strictly.
         * Calling it from a background coroutine/thread causes
         * ForegroundServiceDidNotStartInTimeException.
         *
         * This method is safe to call from any thread — it posts to the main looper.
         */
        fun setLanguageContext(activityContext: Context) {
            // Keep App.context anchored to applicationContext to avoid leaking Activities.
            if (!::context.isInitialized) {
                context = activityContext.applicationContext
            }
        }

        fun stopServiceIfIdle() {
            val downloader =
                org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<DownloaderV2>()
            val v2Active =
                downloader?.getTaskStateMap()?.values?.any {
                    it.downloadState is com.junkfood.seal.download.Task.DownloadState.Running ||
                        it.downloadState is com.junkfood.seal.download.Task.DownloadState.FetchingInfo ||
                        it.downloadState is com.junkfood.seal.download.Task.DownloadState.Idle ||
                        it.downloadState is com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
                } == true
            val customActive =
                CustomCommandRunner.downloaderState.value !is CustomCommandRunner.State.Idle ||
                    CustomCommandRunner.processCount.value > 0
            if (!v2Active && !customActive) {
                stopService()
            }
        }

        fun startService() {
            if (!com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(context)) {
                stopServiceIfIdle()
                return
            }
            if (isServiceRunning || isStartingService) return
            isStartingService = true
            val startAndBind = {
                if (isServiceRunning) {
                    isStartingService = false
                } else {
                    val intent = Intent(context.applicationContext, DownloadService::class.java)
                    var started = false
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            context.applicationContext.startForegroundService(intent)
                        } else {
                            context.applicationContext.startService(intent)
                        }
                        started = true
                    } catch (e: Exception) {
                        isStartingService = false
                        Log.e("App", "Failed to startForegroundService: ${e.message}", e)
                    }
                    if (started) {
                        try {
                            context.applicationContext.bindService(
                                intent,
                                connection,
                                Context.BIND_AUTO_CREATE,
                            )
                        } catch (e: Exception) {
                            isStartingService = false
                            Log.e("App", "Failed to bindService: ${e.message}", e)
                        }
                    }
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                startAndBind()
            } else {
                // Dispatch to the main thread when invoked from a worker coroutine.
                mainHandler.post { startAndBind() }
            }
        }

        fun stopService() {
            mainHandler.post {
                try {
                    isServiceRunning = false
                    isStartingService = false
                    runCatching { context.applicationContext.unbindService(connection) }
                    val intent = Intent(context.applicationContext, DownloadService::class.java)
                    context.applicationContext.stopService(intent)
                } catch (e: Exception) {
                    Log.e("App", "stopService error: ${e.message}", e)
                }
            }
        }

        val privateDownloadDir: String
            get() =
                getExternalPrivateDownloadDirectory().run {
                    createEmptyFile(".nomedia")
                    absolutePath
                }

        fun updateDownloadDir(uri: Uri, directoryType: Directory) {
            runCatching {
                context.contentResolver?.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            when (directoryType) {
                Directory.AUDIO -> {
                    val path = FileUtil.getRealPath(uri)
                    audioDownloadDir = path
                    PreferenceUtil.encodeString(AUDIO_DIRECTORY, path)
                }

                Directory.VIDEO -> {
                    val path = FileUtil.getRealPath(uri)
                    videoDownloadDir = path
                    PreferenceUtil.encodeString(VIDEO_DIRECTORY, path)
                }

                Directory.CUSTOM_COMMAND -> {
                    val path = FileUtil.getRealPath(uri)
                    PreferenceUtil.encodeString(COMMAND_DIRECTORY, path)
                }

                Directory.SDCARD -> {
                    context.contentResolver?.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                    PreferenceUtil.encodeString(SDCARD_URI, uri.toString())
                }
            }
        }

        fun getVersionReport(): String {
            val versionName = packageInfo.versionName
            val page = packageInfo
            val versionCode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    packageInfo.longVersionCode
                } else {
                    packageInfo.versionCode.toLong()
                }
            val release =
                if (Build.VERSION.SDK_INT >= 30) {
                    Build.VERSION.RELEASE_OR_CODENAME
                } else {
                    Build.VERSION.RELEASE
                }
            return StringBuilder()
                .append("App: ${context.getString(R.string.app_name)}\n")
                .append("App version: $versionName ($versionCode)\n")
                .append("Device information: Android $release (API ${Build.VERSION.SDK_INT})\n")
                .append("Supported ABIs: ${Build.SUPPORTED_ABIS.contentToString()}\n")
                .append(
                    "Yt-dlp version: ${runCatching { YT_DLP_VERSION.getString() }.getOrDefault("")}\n"
                )
                .toString()
        }

        fun isFDroidBuild(): Boolean = BuildConfig.FLAVOR == "fdroid"

        fun isPlayStoreBuild(): Boolean = BuildConfig.FLAVOR == "play"

        fun isDebugBuild(): Boolean = BuildConfig.DEBUG

        /**
         * Enables or cancels periodic background playlist monitoring on unmetered Wi-Fi.
         */
        fun updatePlaylistSyncSchedule(enabled: Boolean = AUTO_PLAYLIST_SYNC.getBoolean()) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (enabled && com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(context)) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val syncRequest = PeriodicWorkRequestBuilder<PlaylistSyncWorker>(12, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork(
                    PlaylistSyncWorker.WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    syncRequest,
                )
            } else {
                wm.cancelUniqueWork(PlaylistSyncWorker.WORK_NAME)
            }
        }

        /**
         * Publishes localized dynamic launcher shortcuts on supported Android launchers.
         */
        fun refreshAppShortcuts(appContext: Context = context) {
            runCatching {
                val quickDownloadIntent = Intent(appContext, QuickDownloadActivity::class.java).apply {
                    action = "com.junkfood.seal.action.QUICK_DOWNLOAD"
                }
                val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                }
                val quickShortcut = ShortcutInfoCompat.Builder(appContext, "dynamic_quick_download")
                    .setShortLabel(appContext.getString(R.string.quick_download_short_label))
                    .setLongLabel(appContext.getString(R.string.quick_download_long_label))
                    .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_download))
                    .setIntent(quickDownloadIntent)
                    .build()
                val mainShortcut = ShortcutInfoCompat.Builder(appContext, "dynamic_open_queue")
                    .setShortLabel(appContext.getString(R.string.download_queue))
                    .setLongLabel(appContext.getString(R.string.download_queue))
                    .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_download))
                    .setIntent(openAppIntent)
                    .build()
                ShortcutManagerCompat.setDynamicShortcuts(
                    appContext,
                    listOf(quickShortcut, mainShortcut),
                )
            }
        }

        @SuppressLint("StaticFieldLeak") lateinit var context: Context
    }
}
