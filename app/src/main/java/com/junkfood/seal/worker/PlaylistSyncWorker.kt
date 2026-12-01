package com.junkfood.seal.worker

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.junkfood.seal.App
import com.junkfood.seal.MainActivity
import com.junkfood.seal.download.PlaylistVerifier
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PermissionManager
import com.junkfood.seal.util.PreferenceUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PlaylistSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "PlaylistSyncWorker"
        const val WORK_NAME = "playlist_auto_sync_work"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!PermissionManager.canRunDownloadsInBackground(applicationContext)) {
            Log.d(TAG, "Skipping periodic playlist sync: background notification permission not granted")
            return@withContext Result.success()
        }

        val savedLinks = PreferenceUtil.getSavedLinks()
        val playlistLinks = savedLinks.filter {
            it.contains("list=", ignoreCase = true) || it.contains("/playlist", ignoreCase = true)
        }

        if (playlistLinks.isEmpty()) {
            return@withContext Result.success()
        }

        val defaultPrefs = DownloadUtil.DownloadPreferences.createFromPreferences()
        var totalMissingFound = 0

        playlistLinks.forEach { playlistUrl ->
            try {
                val scanResult = PlaylistVerifier.scanPlaylist(
                    playlistUrl = playlistUrl,
                    preferences = defaultPrefs
                ).getOrNull()

                if (scanResult != null) {
                    val missingItems = scanResult.items.filter { it.state == com.junkfood.seal.download.engine.playlist.AuditState.NOT_DOWNLOADED }
                    if (missingItems.isNotEmpty()) {
                        totalMissingFound += missingItems.size
                        Log.d(TAG, "Found ${missingItems.size} missing items in '${scanResult.playlistTitle}'")

                        val intent = Intent(applicationContext, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra("open_playlist_sync_url", playlistUrl)
                        }
                        val pendingIntent = PendingIntent.getActivity(
                            applicationContext,
                            playlistUrl.hashCode(),
                            intent,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )

                        NotificationUtil.notifyPlaylistCompletion(
                            id = playlistUrl.hashCode(),
                            title = applicationContext.getString(
                                com.junkfood.seal.R.string.playlist_sync_notif_title,
                                scanResult.playlistTitle,
                            ),
                            text = applicationContext.getString(
                                com.junkfood.seal.R.string.playlist_sync_notif_text,
                                missingItems.size,
                            ),
                            intent = pendingIntent
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error syncing playlist: $playlistUrl", e)
            }
        }

        Result.success()
    }
}
