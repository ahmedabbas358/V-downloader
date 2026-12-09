package com.junkfood.seal.ui.page.settings.about

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.UpdateDisabled
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.UrlAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.packageInfo
import com.junkfood.seal.R
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.ConfirmButton
import com.junkfood.seal.ui.component.PreferenceItem
import com.junkfood.seal.ui.component.PreferenceSwitchWithDivider
import com.junkfood.seal.util.AUTO_UPDATE
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.ToastUtil

private const val releaseURL = "https://github.com/ahmedabbas358/V-downloader/releases"
private const val repoUrl = "https://github.com/ahmedabbas358/V-downloader"
private const val developerGithubUrl = "https://github.com/ahmedabbas358"
private const val developerLinkedInUrl = "https://linkedin.com/in/ahmed-abbas-049141248"
const val YtdlpRepository = "https://github.com/yt-dlp/yt-dlp"
private const val TAG = "AboutPage"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutPage(
    onNavigateBack: () -> Unit,
    onNavigateToCreditsPage: () -> Unit,
    onNavigateToUpdatePage: () -> Unit,
) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
            rememberTopAppBarState(),
            canScroll = { true },
        )
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    //    val configuration = LocalConfiguration.current
    //    val screenDensity = configuration.densityDpi / 160f
    //    val screenHeight = (configuration.screenHeightDp.toFloat() * screenDensity).roundToInt()
    //    val screenWidth = (configuration.screenWidthDp.toFloat() * screenDensity).roundToInt()
    var isAutoUpdateEnabled by remember { mutableStateOf(PreferenceUtil.isAutoUpdateEnabled()) }

    val info = App.getVersionReport()
    val versionName = packageInfo.versionName
    val supportDeviceId = remember {
        org.koin.core.context.GlobalContext.getOrNull()
            ?.getOrNull<EntitlementRepository>()
            ?.supportDeviceId
            .orEmpty()
    }

    //        infoBuilder.append("App version: $versionName ($versionCode)\n")
    //            .append("Device information: Android $release (API ${Build.VERSION.SDK_INT})\n")
    //            .append("Supported ABIs: ${Build.SUPPORTED_ABIS.contentToString()}\n")
    //            .append("\nScreen resolution: $screenHeight x $screenWidth")
    //            .append("Yt-dlp Version:
    // ${YoutubeDL.version(context.applicationContext)}").toString()

    val uriHandler = LocalUriHandler.current
    fun openUrl(url: String) {
        uriHandler.openUri(url)
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = { Text(modifier = Modifier, text = stringResource(id = R.string.about)) },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = { BackButton { onNavigateBack() } },
                scrollBehavior = scrollBehavior,
            )
        },
        content = {
            LazyColumn(modifier = Modifier.padding(it)) {

                item {
                    PreferenceItem(
                        title = stringResource(R.string.readme),
                        description = stringResource(R.string.readme_desc),
                        icon = Icons.Outlined.Description,
                    ) {
                        openUrl(repoUrl)
                    }
                }
                if (!App.isPlayStoreBuild()) {
                    item {
                        PreferenceItem(
                            title = stringResource(R.string.release),
                            description = stringResource(R.string.release_desc),
                            icon = Icons.Outlined.NewReleases,
                        ) {
                            openUrl(releaseURL)
                        }
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(id = R.string.credits),
                        description = stringResource(id = R.string.credits_desc),
                        icon = Icons.Outlined.AutoAwesome,
                    ) {
                        onNavigateToCreditsPage()
                    }
                }
                if (!App.isPlayStoreBuild()) {
                    item {
                        PreferenceSwitchWithDivider(
                            title = stringResource(R.string.auto_update),
                            description = stringResource(R.string.check_for_updates_desc),
                            icon =
                                if (isAutoUpdateEnabled) Icons.Outlined.Update
                                else Icons.Outlined.UpdateDisabled,
                            isChecked = isAutoUpdateEnabled,
                            isSwitchEnabled = !App.isFDroidBuild(),
                            onClick = onNavigateToUpdatePage,
                            onChecked = {
                                isAutoUpdateEnabled = !isAutoUpdateEnabled
                                PreferenceUtil.updateValue(AUTO_UPDATE, isAutoUpdateEnabled)
                            },
                        )
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.version),
                        description = versionName,
                        icon = Icons.Outlined.Info,
                    ) {
                        clipboardManager.setText(AnnotatedString(info))
                        ToastUtil.makeToast(R.string.info_copied)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.package_name),
                        description = context.packageName,
                    ) {
                        clipboardManager.setText(AnnotatedString(context.packageName))
                        ToastUtil.makeToast(R.string.info_copied)
                    }
                }
                if (supportDeviceId.isNotBlank()) {
                    item {
                        PreferenceItem(
                            title = stringResource(R.string.support_device_id),
                            description = supportDeviceId,
                        ) {
                            clipboardManager.setText(AnnotatedString(supportDeviceId))
                            ToastUtil.makeToast(R.string.support_device_id_copied)
                        }
                    }
                }

                // Developer Profile Section
                item {
                    androidx.compose.foundation.layout.Spacer(
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    androidx.compose.material3.HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.developer),
                        description = stringResource(R.string.developer_name_desc),
                        icon = Icons.Outlined.Person,
                    ) {
                        openUrl(developerGithubUrl)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.linkedin),
                        description = stringResource(R.string.linkedin_desc),
                        icon = Icons.Outlined.Work,
                    ) {
                        openUrl(developerLinkedInUrl)
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalTextApi::class)
@Composable
@Preview
fun AutoUpdateUnavailableDialog(onDismissRequest: () -> Unit = {}) {
    val uriHandler = LocalUriHandler.current
    val hapticFeedback = LocalHapticFeedback.current
    val isPlayBuild = App.isPlayStoreBuild()
    val hyperLinkText = stringResource(id = R.string.switch_to_github_builds)
    val text = if (isPlayBuild) {
        stringResource(id = R.string.play_update_disabled_msg)
    } else {
        stringResource(id = R.string.auto_update_disabled_msg, "F-Droid", hyperLinkText)
    }

    val annotatedString = buildAnnotatedString {
        append(text)
        if (!isPlayBuild) {
            val startIndex = text.indexOf(hyperLinkText)
            if (startIndex >= 0) {
                val endIndex = startIndex + hyperLinkText.length
                addUrlAnnotation(
                    UrlAnnotation("https://github.com/ahmedabbas358/V-downloader/releases/latest"),
                    start = startIndex,
                    end = endIndex,
                )
                addStyle(
                    SpanStyle(
                        color = MaterialTheme.colorScheme.tertiary,
                        textDecoration = TextDecoration.Underline,
                    ),
                    start = startIndex,
                    end = endIndex,
                )
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ConfirmButton(stringResource(id = R.string.got_it)) { onDismissRequest() }
        },
        icon = { Icon(Icons.Outlined.UpdateDisabled, null) },
        title = {
            Text(
                text = stringResource(id = R.string.feature_unavailable),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            ClickableText(
                text = annotatedString,
                onClick = { index ->
                    annotatedString.getUrlAnnotations(index, index).firstOrNull()?.let {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        uriHandler.openUri(it.item.url)
                    }
                },
                style =
                    MaterialTheme.typography.bodyMedium.copy(
                        MaterialTheme.colorScheme.onSurfaceVariant
                    ),
            )
        },
    )
}
