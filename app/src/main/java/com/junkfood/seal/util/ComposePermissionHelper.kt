package com.junkfood.seal.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

sealed interface CompatPermissionStatus {
    data object Granted : CompatPermissionStatus
    data class Denied(val shouldShowRationale: Boolean) : CompatPermissionStatus
}

val CompatPermissionStatus.isGranted: Boolean
    get() = this is CompatPermissionStatus.Granted

@Stable
class CompatPermissionState(
    val permission: String,
    initialStatus: CompatPermissionStatus,
    private val launchRequest: () -> Unit,
    internal val refreshStatus: () -> Unit,
) {
    var status by mutableStateOf(initialStatus)
        internal set

    fun launchPermissionRequest() {
        launchRequest()
    }
}

private tailrec fun Context.findActivityOrNull(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivityOrNull()
        else -> null
    }

private fun resolvePermissionStatus(context: Context, permission: String): CompatPermissionStatus {
    val granted =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    if (granted) return CompatPermissionStatus.Granted
    val rationale =
        context.findActivityOrNull()?.let { activity ->
            ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        } ?: false
    return CompatPermissionStatus.Denied(shouldShowRationale = rationale)
}

/**
 * Native Compose ActivityResult permission holder replacing deprecated accompanist-permissions.
 */
@Composable
fun rememberCompatPermissionState(
    permission: String,
    onPermissionResult: (Boolean) -> Unit = {},
): CompatPermissionState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCallback by rememberUpdatedState(onPermissionResult)

    val stateHolder = remember { mutableStateOf<CompatPermissionState?>(null) }

    val launcher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            stateHolder.value?.refreshStatus()
            latestCallback(granted)
        }

    val permissionState =
        remember(permission, context) {
            CompatPermissionState(
                permission = permission,
                initialStatus = resolvePermissionStatus(context, permission),
                launchRequest = {
                    runCatching { launcher.launch(permission) }
                        .onFailure {
                            it.printStackTrace()
                            latestCallback(false)
                        }
                },
                refreshStatus = {
                    stateHolder.value?.status = resolvePermissionStatus(context, permission)
                },
            ).also { stateHolder.value = it }
        }

    DisposableEffect(lifecycleOwner, permissionState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionState.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return permissionState
}
