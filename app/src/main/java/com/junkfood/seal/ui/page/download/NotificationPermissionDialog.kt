package com.junkfood.seal.ui.page.download

import android.Manifest
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.util.NOTIFICATION
import com.junkfood.seal.util.PermissionManager
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.ToastUtil

@Composable
@Preview
fun NotificationPermissionDialog(
    isPermanentlyDenied: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onDismissRequest: () -> Unit = {},
    onPermissionGranted: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(imageVector = Icons.Outlined.NotificationsActive, contentDescription = null)
        },
        text = {
            Text(
                text = if (isPermanentlyDenied) stringResource(id = R.string.notif_perm_permanently_denied)
                else stringResource(id = R.string.enable_notifications_desc)
            )
        },
        title = { Text(text = stringResource(id = R.string.enable_notifications)) },
        confirmButton = {
            Button(onClick = {
                if (isPermanentlyDenied) onOpenSettings() else onPermissionGranted()
            }) {
                Text(text = stringResource(id = if (isPermanentlyDenied) R.string.open_settings else R.string.okay))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismissRequest) {
                Text(text = stringResource(id = R.string.disable))
            }
        },
    )
}

class DownloadPermissionGate(
    val runWithPermissions: (requireBackground: Boolean, onGrantedOrForegroundAllowed: () -> Unit) -> Unit,
    val requestNotificationPermission: () -> Unit,
)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun rememberDownloadPermissionGate(
    onBackgroundPermissionGranted: () -> Unit = {},
    onBackgroundDenied: () -> Unit = {},
): DownloadPermissionGate {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showNotificationDialog by remember { mutableStateOf(false) }
    var promptDismissedThisSession by rememberSaveable { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingRequiresBackground by remember { mutableStateOf(false) }
    var awaitingSettingsReturn by remember { mutableStateOf(false) }

    val storagePermission =
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            rememberPermissionState(permission = Manifest.permission.WRITE_EXTERNAL_STORAGE) { granted ->
                val action = pendingAction
                pendingAction = null
                if (granted) {
                    action?.invoke()
                } else {
                    ToastUtil.makeToast(R.string.permission_denied)
                    onBackgroundDenied()
                }
            }
        } else null

    val notificationPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            rememberPermissionState(permission = Manifest.permission.POST_NOTIFICATIONS) { granted ->
                showNotificationDialog = false
                val action = pendingAction
                val requiresBg = pendingRequiresBackground
                pendingAction = null
                pendingRequiresBackground = false
                if (granted) {
                    NOTIFICATION.updateBoolean(true)
                    App.updatePlaylistSyncSchedule()
                    onBackgroundPermissionGranted()
                    action?.invoke()
                } else {
                    NOTIFICATION.updateBoolean(false)
                    promptDismissedThisSession = true
                    ToastUtil.makeToast(R.string.permission_denied)
                    if (requiresBg) {
                        ToastUtil.makeToast(R.string.quick_download_requires_perm)
                        onBackgroundDenied()
                    } else {
                        action?.invoke()
                    }
                }
            }
        } else null

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val systemAllowed = PermissionManager.areSystemNotificationsAllowed(context)
                if (systemAllowed) {
                    if (!NOTIFICATION.getBoolean(true) && awaitingSettingsReturn) {
                        NOTIFICATION.updateBoolean(true)
                    }
                    if (NOTIFICATION.getBoolean(true)) {
                        App.updatePlaylistSyncSchedule()
                        onBackgroundPermissionGranted()
                    }
                    if (awaitingSettingsReturn) {
                        awaitingSettingsReturn = false
                        val action = pendingAction
                        pendingAction = null
                        pendingRequiresBackground = false
                        action?.invoke()
                    }
                } else if (awaitingSettingsReturn && pendingRequiresBackground) {
                    awaitingSettingsReturn = false
                    pendingAction = null
                    pendingRequiresBackground = false
                    ToastUtil.makeToast(R.string.quick_download_requires_perm)
                    onBackgroundDenied()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showNotificationDialog) {
        val isPermanentlyDenied =
            notificationPermission?.status?.let {
                it is PermissionStatus.Denied && !it.shouldShowRationale
            } == true || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

        NotificationPermissionDialog(
            isPermanentlyDenied = isPermanentlyDenied,
            onOpenSettings = {
                awaitingSettingsReturn = true
                showNotificationDialog = false
                PermissionManager.openNotificationSettings(context)
            },
            onDismissRequest = {
                showNotificationDialog = false
                promptDismissedThisSession = true
                NOTIFICATION.updateBoolean(false)
                val action = pendingAction
                val requiresBg = pendingRequiresBackground
                pendingAction = null
                pendingRequiresBackground = false
                if (requiresBg) {
                    ToastUtil.makeToast(R.string.quick_download_requires_perm)
                    onBackgroundDenied()
                } else {
                    action?.invoke()
                }
            },
            onPermissionGranted = {
                showNotificationDialog = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission?.launchPermissionRequest()
                } else {
                    awaitingSettingsReturn = true
                    PermissionManager.openNotificationSettings(context)
                }
            },
        )
    }

    return remember(storagePermission, notificationPermission) {
        DownloadPermissionGate(
            runWithPermissions = { requireBackground, onAllowed ->
                val needsStorage =
                    Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
                        storagePermission?.status?.isGranted == false
                if (needsStorage) {
                    pendingAction = {
                        if (!PermissionManager.areSystemNotificationsAllowed(context) &&
                            (requireBackground || !promptDismissedThisSession)
                        ) {
                            pendingAction = onAllowed
                            pendingRequiresBackground = requireBackground
                            showNotificationDialog = true
                        } else {
                            onAllowed()
                        }
                    }
                    storagePermission?.launchPermissionRequest()
                } else if (!PermissionManager.canRunDownloadsInBackground(context) &&
                    (requireBackground || (!PermissionManager.areSystemNotificationsAllowed(context) && !promptDismissedThisSession))
                ) {
                    pendingAction = onAllowed
                    pendingRequiresBackground = requireBackground
                    showNotificationDialog = true
                } else {
                    onAllowed()
                }
            },
            requestNotificationPermission = {
                if (PermissionManager.areSystemNotificationsAllowed(context)) {
                    NOTIFICATION.updateBoolean(true)
                    App.updatePlaylistSyncSchedule()
                    onBackgroundPermissionGranted()
                } else {
                    showNotificationDialog = true
                }
            },
        )
    }
}
