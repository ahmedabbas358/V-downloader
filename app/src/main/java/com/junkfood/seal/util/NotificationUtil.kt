package com.junkfood.seal.util

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.NotificationActionReceiver
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_CANCEL_TASK
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_ERROR_REPORT
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_KEY
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_OPEN_FILE
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_PAUSE_TASK
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_RETRY_TASK
import com.junkfood.seal.NotificationActionReceiver.Companion.ACTION_SHARE_FILE
import com.junkfood.seal.NotificationActionReceiver.Companion.ERROR_REPORT_KEY
import com.junkfood.seal.NotificationActionReceiver.Companion.FILE_PATH_KEY
import com.junkfood.seal.NotificationActionReceiver.Companion.NOTIFICATION_ID_KEY
import com.junkfood.seal.NotificationActionReceiver.Companion.TASK_ID_KEY
import com.junkfood.seal.R
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val TAG = "NotificationUtil"
private const val PROGRESS_MIN_INTERVAL_MS = 400L

internal fun shouldDispatchProgressUpdate(
    previousProgress: Int?,
    previousTimestampMs: Long?,
    newProgress: Int,
    nowMs: Long,
): Boolean {
    if (previousProgress == null || previousTimestampMs == null) return true
    if (newProgress <= 0 && previousProgress > 0) return true
    if (newProgress >= 95 && previousProgress < 95) return true
    if (abs(newProgress - previousProgress) >= 2) return true
    return (nowMs - previousTimestampMs) >= PROGRESS_MIN_INTERVAL_MS
}

@SuppressLint("StaticFieldLeak")
object NotificationUtil {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private const val PROGRESS_MAX = 100
    private const val PROGRESS_INITIAL = 0
    private const val CHANNEL_ID = "download_notification"
    private const val SERVICE_CHANNEL_ID = "download_service"
    private const val NOTIFICATION_GROUP_ID = "seal.download.notification"
    
    const val SERVICE_NOTIFICATION_ID = 123
    const val DEFAULT_NOTIFICATION_ID = 100
    const val SUMMARY_NOTIFICATION_ID = 101

    private const val COLOR_PROGRESS = 0xFF2E7D32.toInt() // Deep Green/Teal accent
    private const val COLOR_SUCCESS = 0xFF1B5E20.toInt()  // Success Green
    private const val COLOR_ERROR = 0xFFC62828.toInt()    // Error Red

    private lateinit var serviceNotification: Notification
    private val lastProgressDispatchMap = ConcurrentHashMap<Int, Pair<Int, Long>>()

    fun canPostNotifications(): Boolean =
        NOTIFICATION.getBoolean() && PermissionManager.areSystemNotificationsAllowed(context)

    private val commandNotificationBuilder =
        NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_seal)

    @RequiresApi(Build.VERSION_CODES.O)
    fun createNotificationChannel() {
        val name = context.getString(R.string.channel_name)
        val descriptionText = context.getString(R.string.channel_description)
        val importance = NotificationManager.IMPORTANCE_LOW
        val channelGroup =
            NotificationChannelGroup(NOTIFICATION_GROUP_ID, context.getString(R.string.download))
        val channel =
            NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                group = NOTIFICATION_GROUP_ID
            }
        val serviceChannel =
            NotificationChannel(SERVICE_CHANNEL_ID, name, importance).apply {
                description = context.getString(R.string.service_title)
                group = NOTIFICATION_GROUP_ID
            }
        notificationManager.createNotificationChannelGroup(channelGroup)
        notificationManager.createNotificationChannel(channel)
        notificationManager.createNotificationChannel(serviceChannel)
    }

    private val mainActivityPendingIntent: PendingIntent by lazy {
        val launchIntent = Intent(context, com.junkfood.seal.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildActionPendingIntent(
        requestCodeSalt: Int,
        notificationId: Int,
        action: Int,
        taskId: String? = null,
        filePath: String? = null,
        report: String? = null,
    ): PendingIntent {
        val intent = Intent(context.applicationContext, NotificationActionReceiver::class.java).apply {
            putExtra(ACTION_KEY, action)
            putExtra(NOTIFICATION_ID_KEY, notificationId)
            taskId?.let { putExtra(TASK_ID_KEY, it) }
            filePath?.let { putExtra(FILE_PATH_KEY, it) }
            report?.let { putExtra(ERROR_REPORT_KEY, it) }
        }
        val requestCode = (notificationId * 31) + requestCodeSalt
        return PendingIntent.getBroadcast(
            context.applicationContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun notifyProgress(
        title: String,
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        progress: Int = PROGRESS_INITIAL,
        taskId: String? = null,
        text: String? = null,
    ) {
        if (!canPostNotifications()) return
        val normalizedProgress = if (progress <= 0) PROGRESS_INITIAL else progress.coerceIn(1, PROGRESS_MAX)
        val nowMs = System.currentTimeMillis()
        val previous = lastProgressDispatchMap[notificationId]
        if (!shouldDispatchProgressUpdate(previous?.first, previous?.second, normalizedProgress, nowMs)) {
            return
        }
        lastProgressDispatchMap[notificationId] = normalizedProgress to nowMs

        val cancelPendingIntent =
            taskId?.let {
                buildActionPendingIntent(
                    requestCodeSalt = 1,
                    notificationId = notificationId,
                    action = ACTION_CANCEL_TASK,
                    taskId = it,
                )
            }
        val pausePendingIntent =
            taskId?.let {
                buildActionPendingIntent(
                    requestCodeSalt = 2,
                    notificationId = notificationId,
                    action = ACTION_PAUSE_TASK,
                    taskId = it,
                )
            }

        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_PROGRESS)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentIntent(mainActivityPendingIntent)
            .setProgress(PROGRESS_MAX, normalizedProgress, progress <= 0)
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setGroup("DOWNLOADS_GROUP")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .run {
                pausePendingIntent?.let {
                    addAction(android.R.drawable.ic_media_pause, context.getString(R.string.pause), it)
                }
                cancelPendingIntent?.let {
                    addAction(R.drawable.outline_cancel_24, context.getString(R.string.cancel), it)
                }
                val notification = build()
                notificationManager.notify(notificationId, notification)
                postGroupSummaryNotification()
            }
    }

    fun notifyPaused(
        title: String,
        notificationId: Int,
        taskId: String,
        statusText: String = context.getString(R.string.notif_paused_text),
    ) {
        lastProgressDispatchMap.remove(notificationId)
        if (!canPostNotifications()) return
        val resumePendingIntent =
            buildActionPendingIntent(
                requestCodeSalt = 3,
                notificationId = notificationId,
                action = ACTION_RETRY_TASK,
                taskId = taskId,
            )
        val cancelPendingIntent =
            buildActionPendingIntent(
                requestCodeSalt = 1,
                notificationId = notificationId,
                action = ACTION_CANCEL_TASK,
                taskId = taskId,
            )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_PROGRESS)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentText(statusText)
            .setContentIntent(mainActivityPendingIntent)
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setGroup("DOWNLOADS_GROUP")
            .addAction(R.drawable.outline_restart_alt_24, context.getString(R.string.notif_action_resume), resumePendingIntent)
            .addAction(R.drawable.outline_cancel_24, context.getString(R.string.cancel), cancelPendingIntent)
            .build()
        notificationManager.notify(notificationId, notification)
        postGroupSummaryNotification()
    }

    fun notifyWaitingForWifi() {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_PROGRESS)
            .setContentTitle(context.getString(R.string.notif_waiting_wifi))
            .setContentText(context.getString(R.string.notif_waiting_wifi_desc))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_waiting_wifi_desc)))
            .setContentIntent(mainActivityPendingIntent)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setGroup("DOWNLOADS_GROUP")
            .build()
        notificationManager.notify(SUMMARY_NOTIFICATION_ID + 1, notification)
    }

    fun finishNotification(
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        title: String? = null,
        text: String? = null,
        filePath: String? = null,
        intent: PendingIntent? = null,
    ) {
        Log.d(TAG, "finishNotification id: $notificationId, file: $filePath")
        lastProgressDispatchMap.remove(notificationId)
        if (!canPostNotifications()) {
            notificationManager.cancel(notificationId)
            return
        }

        val builder =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_seal)
                .setColor(COLOR_SUCCESS)
                .setSubText(context.getString(R.string.app_name))
                .setContentText(text ?: context.getString(R.string.notif_download_success))
                .setContentIntent(intent ?: mainActivityPendingIntent)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        title?.let { builder.setContentTitle(it) }
        builder.setGroup("DOWNLOADS_GROUP")

        if (!filePath.isNullOrBlank()) {
            FileUtil.createIntentForOpeningFile(filePath)?.let { openIntent ->
                val openPendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId * 31 + 4,
                    openIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.addAction(R.drawable.outline_open_in_new_24, context.getString(R.string.notif_action_open), openPendingIntent)
            }
            FileUtil.createIntentForSharingFile(filePath)?.let { shareIntent ->
                val chooser = Intent.createChooser(shareIntent, context.getString(R.string.share)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val sharePendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId * 31 + 5,
                    chooser,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.addAction(R.drawable.outline_share_24, context.getString(R.string.notif_action_share), sharePendingIntent)
            }
        }

        notificationManager.notify(notificationId, builder.build())
        postGroupSummaryNotification()
    }

    private fun postGroupSummaryNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && canPostNotifications()) {
            val summaryNotification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(context.getString(R.string.app_name))
                .setSmallIcon(R.drawable.ic_stat_seal)
                .setColor(COLOR_PROGRESS)
                .setGroup("DOWNLOADS_GROUP")
                .setGroupSummary(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build()
            notificationManager.notify(SUMMARY_NOTIFICATION_ID, summaryNotification)
        }
    }

    fun finishNotificationForCustomCommands(
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        title: String? = null,
        text: String? = null,
    ) {
        lastProgressDispatchMap.remove(notificationId)
        if (!canPostNotifications()) {
            notificationManager.cancel(notificationId)
            return
        }
        val builder =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_seal)
                .setColor(COLOR_SUCCESS)
                .setContentText(text)
                .setProgress(0, 0, false)
                .setAutoCancel(true)
                .setOngoing(false)
                .setOnlyAlertOnce(false)
                .setStyle(null)
        title?.let { builder.setContentTitle(title) }

        notificationManager.notify(notificationId, builder.build())
    }

    fun notifyPlaylistCompletion(
        id: Int = DEFAULT_NOTIFICATION_ID,
        title: String,
        text: String,
        intent: PendingIntent? = null,
    ) {
        if (!canPostNotifications()) return
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_PROGRESS)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(intent ?: mainActivityPendingIntent)
            .setAutoCancel(true)
            .setOngoing(false)
            .setGroup("DOWNLOADS_GROUP")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        notificationManager.notify(id, builder.build())
        postGroupSummaryNotification()
    }

    fun makeServiceNotification(intent: PendingIntent, text: String? = null): Notification {
        val exitIntent = Intent(context, NotificationActionReceiver::class.java)
            .putExtra(NotificationActionReceiver.ACTION_KEY, NotificationActionReceiver.ACTION_EXIT_APP)
            .putExtra(NotificationActionReceiver.NOTIFICATION_ID_KEY, SERVICE_NOTIFICATION_ID)

        val exitPendingIntent = PendingIntent.getBroadcast(
            context,
            1001,
            exitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        serviceNotification =
            NotificationCompat.Builder(context, SERVICE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_seal)
                .setColor(COLOR_PROGRESS)
                .setContentTitle(context.getString(R.string.service_title))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(intent)
                .addAction(R.drawable.outline_cancel_24, context.getString(R.string.exit), exitPendingIntent)
                .setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        return serviceNotification
    }

    fun makeMinimalServiceNotification(ctx: Context = context): Notification {
        return NotificationCompat.Builder(ctx, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setContentTitle(ctx.getString(R.string.service_title))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun updateServiceNotificationForPlaylist(index: Int, itemCount: Int) {
        if (!canPostNotifications() || !::serviceNotification.isInitialized) return
        serviceNotification =
            NotificationCompat.Builder(context, serviceNotification)
                .setContentTitle(context.getString(R.string.service_title) + " ($index/$itemCount)")
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        notificationManager.notify(SERVICE_NOTIFICATION_ID, serviceNotification)
    }

    fun updateServiceNotificationForQueue(
        activeCount: Int,
        completedCount: Int,
        totalCount: Int,
        currentTitle: String? = null,
    ) {
        if (!canPostNotifications() || (!com.junkfood.seal.App.isServiceRunning && !com.junkfood.seal.App.isStartingService)) {
            return
        }
        val baseNotification =
            if (::serviceNotification.isInitialized) serviceNotification
            else makeServiceNotification(mainActivityPendingIntent)
        val baseTitle = context.getString(R.string.service_title)
        val title =
            if (totalCount > 1) {
                "$baseTitle ($completedCount/$totalCount)"
            } else {
                baseTitle
            }
        serviceNotification =
            NotificationCompat.Builder(context, baseNotification)
                .setContentTitle(title)
                .setContentText(currentTitle?.takeIf { it.isNotBlank() })
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        notificationManager.notify(SERVICE_NOTIFICATION_ID, serviceNotification)
    }

    fun cancelNotification(notificationId: Int) {
        lastProgressDispatchMap.remove(notificationId)
        notificationManager.cancel(notificationId)
    }

    fun notifyError(
        title: String,
        textId: Int = R.string.download_error_professional,
        notificationId: Int,
        report: String,
        taskId: String? = null,
    ) {
        lastProgressDispatchMap.remove(notificationId)
        if (!canPostNotifications()) {
            notificationManager.cancel(notificationId)
            return
        }

        val reportPendingIntent = buildActionPendingIntent(
            requestCodeSalt = 6,
            notificationId = notificationId,
            action = ACTION_ERROR_REPORT,
            report = report,
        )

        val appIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val appPendingIntent = appIntent?.let {
            PendingIntent.getActivity(
                context,
                (notificationId * 31) + 7,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_ERROR)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentText(context.getString(textId))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(textId)))
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(appPendingIntent)
            .setGroup("DOWNLOADS_GROUP")

        if (!taskId.isNullOrBlank()) {
            val retryPendingIntent = buildActionPendingIntent(
                requestCodeSalt = 3,
                notificationId = notificationId,
                action = ACTION_RETRY_TASK,
                taskId = taskId,
            )
            builder.addAction(
                R.drawable.outline_restart_alt_24,
                context.getString(R.string.notif_action_retry),
                retryPendingIntent
            )
        }

        builder.addAction(
            R.drawable.outline_content_copy_24,
            context.getString(R.string.notif_action_report),
            reportPendingIntent,
        )

        notificationManager.notify(notificationId, builder.build())
        postGroupSummaryNotification()
    }

    fun makeNotificationForCustomCommand(
        notificationId: Int,
        taskId: String,
        progress: Int,
        text: String? = null,
        templateName: String,
        taskUrl: String,
    ) {
        if (!canPostNotifications()) return
        val normalizedProgress = if (progress <= 0) PROGRESS_INITIAL else progress.coerceIn(1, PROGRESS_MAX)
        val nowMs = System.currentTimeMillis()
        val previous = lastProgressDispatchMap[notificationId]
        if (!shouldDispatchProgressUpdate(previous?.first, previous?.second, normalizedProgress, nowMs)) {
            return
        }
        lastProgressDispatchMap[notificationId] = normalizedProgress to nowMs

        val pendingIntent = buildActionPendingIntent(
            requestCodeSalt = 1,
            notificationId = notificationId,
            action = ACTION_CANCEL_TASK,
            taskId = taskId,
        )

        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_seal)
            .setColor(COLOR_PROGRESS)
            .setContentTitle(
                "[${templateName}_${taskUrl}] " +
                    context.getString(R.string.execute_command_notification)
            )
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(PROGRESS_MAX, normalizedProgress, progress <= 0)
            .addAction(
                R.drawable.outline_cancel_24,
                context.getString(R.string.cancel),
                pendingIntent,
            )
            .run { notificationManager.notify(notificationId, build()) }
    }

    fun cancelAllNotifications() {
        lastProgressDispatchMap.clear()
        notificationManager.cancelAll()
    }

    fun areNotificationsEnabled(): Boolean = PermissionManager.areSystemNotificationsAllowed(context)
}
