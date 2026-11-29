package com.junkfood.seal

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.SettingsProvider
import com.junkfood.seal.ui.page.AppEntry
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.matchUrlFromSharedText
import com.junkfood.seal.util.setLanguage
import kotlinx.coroutines.runBlocking
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.KoinContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class MainActivity : AppCompatActivity() {
    private val dialogViewModel: DownloadDialogViewModel by viewModel()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT < 33) {
            runBlocking { setLanguage(PreferenceUtil.getLocaleFromPreference()) }
        }
        enableEdgeToEdge()


        App.setLanguageContext(this)
        intent.getStringExtra("open_playlist_sync_url")?.let { syncUrl ->
            intent.removeExtra("open_playlist_sync_url")
            dialogViewModel.openPlaylistSync(syncUrl)
        }
        intent.getStringExtra(EXTRA_COOKIE_URL)?.let { cookieUrl ->
            intent.removeExtra(EXTRA_COOKIE_URL)
            dialogViewModel.openCookieProfile(cookieUrl)
        }
        intent.getSharedURL()?.let { url ->
            if (url.isNotEmpty()) {
                val forceRedownload = intent.getBooleanExtra("force_redownload", false)
                if (forceRedownload) intent.removeExtra("force_redownload")
                dialogViewModel.postAction(
                    DownloadDialogViewModel.Action.ShowSheet(
                        urlList = listOf(url),
                        forceRedownload = forceRedownload,
                    )
                )
            } else if (intent.action == Intent.ACTION_SEND) {
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.invalid_url_skipped),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        setContent {
            KoinContext {
                val windowSizeClass = calculateWindowSizeClass(this)
                SettingsProvider(windowWidthSizeClass = windowSizeClass.widthSizeClass) {
                    SealTheme(
                        darkTheme = LocalDarkTheme.current.isDarkTheme(),
                        isHighContrastModeEnabled = LocalDarkTheme.current.isHighContrastModeEnabled,
                    ) {
                        AppEntry(dialogViewModel = dialogViewModel)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("open_playlist_sync_url")?.let { syncUrl ->
            intent.removeExtra("open_playlist_sync_url")
            dialogViewModel.openPlaylistSync(syncUrl)
        }
        intent.getStringExtra(EXTRA_COOKIE_URL)?.let { cookieUrl ->
            intent.removeExtra(EXTRA_COOKIE_URL)
            dialogViewModel.openCookieProfile(cookieUrl)
        }
        val url = intent.getSharedURL()
        if (!url.isNullOrBlank()) {
            val forceRedownload = intent.getBooleanExtra("force_redownload", false)
            if (forceRedownload) intent.removeExtra("force_redownload")
            dialogViewModel.postAction(
                DownloadDialogViewModel.Action.ShowSheet(
                    urlList = listOf(url),
                    forceRedownload = forceRedownload,
                )
            )
        } else if (intent.action == Intent.ACTION_SEND && url != null) {
            android.widget.Toast.makeText(
                this,
                getString(R.string.invalid_url_skipped),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            App.stopServiceIfIdle()
        }
    }

    private fun Intent.getSharedURL(): String? {
        val intent = this

        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.dataString.also { intent.data = null }
            }

            Intent.ACTION_SEND -> {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedContent ->
                    intent.removeExtra(Intent.EXTRA_TEXT)
                    matchUrlFromSharedText(sharedContent).also { matchedUrl ->
                        if (sharedUrlCached != matchedUrl) {
                            sharedUrlCached = matchedUrl
                        }
                    }
                }
            }

            else -> {
                null
            }
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private var sharedUrlCached = ""
        const val ACTION_OPEN_COOKIE_PROFILE = "com.junkfood.seal.action.OPEN_COOKIE_PROFILE"
        const val EXTRA_COOKIE_URL = "open_cookie_profile_url"
    }
}
