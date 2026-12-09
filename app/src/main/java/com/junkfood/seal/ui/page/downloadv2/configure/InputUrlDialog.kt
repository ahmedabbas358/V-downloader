package com.junkfood.seal.ui.page.downloadv2.configure

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.material3.LocalTextStyle
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.cinematicGlassChip
import com.junkfood.seal.ui.component.ClearButton
import com.junkfood.seal.ui.component.FilledButtonWithIcon
import com.junkfood.seal.ui.component.OutlinedButtonWithIcon
import com.junkfood.seal.ui.component.OutlinedDismissButton
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.theme.ErrorTonalPalettes
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.ToastUtil
import com.junkfood.seal.util.findURLsFromString

@Composable
fun InputUrlPage(
    modifier: Modifier = Modifier,
    config: Config,
    onConfigUpdate: (Config) -> Unit,
    onActionPost: (Action) -> Unit,
) {
    val orderedSaved = remember(config.savedLinks) {
        PreferenceUtil.getOrderedSavedLinks()
            .ifEmpty { config.savedLinks.toList() }
    }
    val savedLinks = remember(orderedSaved) {
        mutableStateListOf<String>().apply { addAll(orderedSaved) }
    }

    InputUrlPageImpl(
        modifier = modifier,
        savedLinks = savedLinks,
        onSaveLink = { link ->
            val extracted = findURLsFromString(link).firstOrNull()
            if (extracted != null && !savedLinks.contains(extracted)) {
                savedLinks.add(0, extracted)
                PreferenceUtil.updateSavedLinks(savedLinks)
                onConfigUpdate(config.copy(savedLinks = savedLinks.toSet()))
            }
        },
        onRemoveSavedLink = { link ->
            if (savedLinks.remove(link)) {
                PreferenceUtil.updateSavedLinks(savedLinks)
                onConfigUpdate(config.copy(savedLinks = savedLinks.toSet()))
            }
        },
        onActionPost = onActionPost,
    )
}

@Preview
@Composable
private fun InputUrlPreview() {
    val urlList = remember {
        mutableStateListOf<String>().apply { repeat(20) { add("https://www.example$it.com/") } }
    }
    InputUrlPageImpl(
        savedLinks = urlList,
        onSaveLink = { urlList.add(it) },
        onRemoveSavedLink = { urlList.remove(it) },
    ) {}
}

@Composable
private fun InputUrlPageImpl(
    modifier: Modifier = Modifier,
    savedLinks: List<String> = emptyList(),
    onSaveLink: (String) -> Unit = {},
    onRemoveSavedLink: (String) -> Unit = {},
    onActionPost: (Action) -> Unit,
) {

    var url by remember { mutableStateOf("") }
    var isUrlError by remember { mutableStateOf(false) }
    var showSavedUrlDialog by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val extractedValidUrls by remember {
        derivedStateOf { findURLsFromString(url) }
    }
    val clipboardCandidate by remember {
        derivedStateOf {
            val raw = clipboardManager.getText()?.text?.trim().orEmpty()
            if (raw.isBlank()) null
            else {
                val found =
                    com.junkfood.seal.util.SocialMediaUrlNormalizer.extractAndNormalizeUrls(
                            raw,
                            firstMatchOnly = true,
                        )
                        .firstOrNull() ?: findURLsFromString(raw, firstMatchOnly = true).firstOrNull()
                if (
                    found != null &&
                        com.junkfood.seal.util.SocialMediaUrlNormalizer.isSmartBannerCandidate(
                            url = found,
                            sourceTextLength = raw.length,
                        )
                ) {
                    found
                } else {
                    null
                }
            }
        }
    }
    val detectedSourceLabel by remember {
        derivedStateOf {
            val first = extractedValidUrls.firstOrNull() ?: return@derivedStateOf null
            val host =
                runCatching { java.net.URI(first).host?.removePrefix("www.")?.removePrefix("m.") }
                    .getOrNull()
                    ?.lowercase()
                    .orEmpty()
            val platform =
                when {
                    host.contains("youtube") || host.contains("youtu.be") -> "YouTube"
                    host.contains("instagram") -> "Instagram"
                    host.contains("tiktok") -> "TikTok"
                    host.contains("facebook") || host.contains("fb.watch") -> "Facebook"
                    host.contains("twitter") || host == "x.com" -> "X"
                    host.contains("reddit") -> "Reddit"
                    host.contains("soundcloud") -> "SoundCloud"
                    host.contains("twitch") -> "Twitch"
                    host.isNotBlank() -> host
                    else -> null
                }
            val kind =
                when {
                    first.contains("/playlist", ignoreCase = true) ||
                        (first.contains("list=", ignoreCase = true) &&
                            !first.contains("watch?v=", ignoreCase = true)) -> "Playlist"
                    first.contains("/shorts/", ignoreCase = true) -> "Shorts"
                    first.contains("/reel/", ignoreCase = true) -> "Reel"
                    else -> null
                }
            listOfNotNull(platform, kind).joinToString(" · ").takeIf { it.isNotBlank() }
        }
    }

    val submitInput: () -> Unit = {
        val urls = findURLsFromString(url)
        if (urls.isNotEmpty()) {
            onActionPost(Action.ProceedWithURLs(urls))
        } else {
            isUrlError = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        Header(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            title = stringResource(R.string.new_task),
            icon = Icons.Outlined.Add,
        )

        OutlinedTextField(
            value = url,
            onValueChange = {
                url = it
                isUrlError = false
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .padding(horizontal = 32.dp),
            shape = RoundedCornerShape(16.dp),
            label = { Text(stringResource(R.string.video_url)) },
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submitInput() }),
            isError = isUrlError,
            supportingText = if (isUrlError) {
                { Text(stringResource(R.string.url_validation_error)) }
            } else if (extractedValidUrls.size > 1) {
                { Text(stringResource(R.string.batch_links_count, extractedValidUrls.size)) }
            } else null,
            maxLines = 5,
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val clipText = clipboardManager.getText()?.text
                        val urls = clipText?.let {
                            com.junkfood.seal.util.SocialMediaUrlNormalizer.extractAndNormalizeUrls(it)
                                .ifEmpty { findURLsFromString(it) }
                        }.orEmpty()
                        if (urls.isNotEmpty()) {
                            url = urls.joinToString("\n")
                            isUrlError = false
                        } else {
                            ToastUtil.makeToast(R.string.clipboard_empty_or_invalid)
                        }
                    }) {
                        Icon(
                            Icons.Outlined.ContentPaste,
                            contentDescription = stringResource(R.string.paste),
                        )
                    }
                    if (url.isNotEmpty()) {
                        ClearButton {
                            url = ""
                            isUrlError = false
                        }
                    }
                }
            },
        )

        if (detectedSourceLabel != null) {
            Row(
                modifier =
                    Modifier.padding(horizontal = 32.dp, vertical = 6.dp)
                        .cinematicGlassChip(cornerRadius = 50.dp, selected = true)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(15.dp),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                Text(
                    text = detectedSourceLabel.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                )
            }
        }

        LazyRow(
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 32.dp),
        ) {
            val clipUrl = clipboardCandidate
            if (url.isBlank() && clipUrl != null) {
                item(key = "paste_detected") {
                    SuggestionChip(
                        modifier = Modifier.animateItem(),
                        onClick = {
                            url = clipUrl
                            isUrlError = false
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.paste_detected_link),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(SuggestionChipDefaults.IconSize),
                            )
                        },
                    )
                }
            }
            val primaryValidUrl = extractedValidUrls.firstOrNull()
            if (primaryValidUrl != null && !savedLinks.contains(primaryValidUrl)) {
                item(key = "add_saved_url") {
                    SuggestionChip(
                        modifier = Modifier.animateItem(),
                        onClick = { onSaveLink(primaryValidUrl) },
                        label = {
                            Text(
                                stringResource(
                                    R.string.add_to,
                                    stringResource(R.string.saved_urls),
                                )
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.AddLink,
                                contentDescription = null,
                                modifier = Modifier.size(SuggestionChipDefaults.IconSize),
                            )
                        },
                    )
                }
            }
            if (savedLinks.isNotEmpty()) {
                item(key = "open_saved_urls") {
                    SuggestionChip(
                        modifier = Modifier.animateItem(),
                        onClick = { showSavedUrlDialog = true },
                        label = {
                            Text("${stringResource(R.string.saved_urls)} (${savedLinks.size})")
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = null,
                                modifier = Modifier.size(SuggestionChipDefaults.IconSize),
                            )
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = 24.dp)
                .padding(horizontal = 32.dp)
                .padding(bottom = 32.dp)
        ) {
            OutlinedButtonWithIcon(
                modifier = Modifier.padding(horizontal = 12.dp),
                onClick = { onActionPost(Action.HideSheet) },
                icon = Icons.Outlined.Cancel,
                text = stringResource(R.string.cancel),
            )
            FilledButtonWithIcon(
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                text = stringResource(R.string.proceed),
                enabled = url.isNotBlank(),
                onClick = submitInput,
            )
        }
    }

    if (showSavedUrlDialog) {
        SavedUrlDialogImpl(
            urls = savedLinks,
            onRemoveLink = onRemoveSavedLink,
            onActionPost = onActionPost,
            onDismissRequest = { showSavedUrlDialog = false },
        )
    }
}

@Composable
private fun DialogCheckBoxItemVariant(
    modifier: Modifier = Modifier,
    text: String,
    checked: Boolean,
    onValueChange: (Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = true,
                onValueChange = onValueChange,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(
            modifier = Modifier.clearAndSetSemantics {},
            checked = checked,
            onCheckedChange = onValueChange,
            interactionSource = interactionSource,
        )
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DialogSingleChoiceItemVariant(
    modifier: Modifier = Modifier,
    text: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = true,
                onClick = onSelect,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            modifier = Modifier.clearAndSetSemantics {},
            interactionSource = interactionSource,
        )
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SavedURLsDialog(modifier: Modifier = Modifier) {}

@Preview
@Composable
private fun SavedUrlPreview() {
    val urls = remember {
        mutableStateListOf<String>().apply { repeat(10) { add("https://www.example$it.com/") } }
    }
    SavedUrlDialogImpl(
        urls = urls,
        onActionPost = {},
        onRemoveLink = { urls.remove(it) }
    ) {}
}

@Composable
private fun SavedUrlDialogImpl(
    modifier: Modifier = Modifier,
    urls: List<String>,
    onRemoveLink: (String) -> Unit,
    onActionPost: (Action) -> Unit,
    onDismissRequest: () -> Unit,
) {
    LaunchedEffect(urls.isEmpty()) {
        if (urls.isEmpty()) {
            onDismissRequest()
        }
    }

    var selectedUrl: String? by remember { mutableStateOf(null) }
    LaunchedEffect(urls) {
        if (selectedUrl != null && selectedUrl !in urls) {
            selectedUrl = null
        }
    }
    val hapticFeedback = LocalHapticFeedback.current

    SealDialog(
        modifier = modifier,
        icon = { Icon(Icons.Outlined.Link, contentDescription = null) },
        title = { Text(stringResource(R.string.saved_urls)) },
        onDismissRequest = onDismissRequest,
        dismissButton = { OutlinedDismissButton(onClick = onDismissRequest) },
        confirmButton = {
            FilledButtonWithIcon(
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                text = stringResource(R.string.proceed),
                enabled = selectedUrl != null,
            ) {
                selectedUrl?.let { url ->
                    onDismissRequest()
                    onActionPost(Action.ProceedWithURLs(listOf(url)))
                }
            }
        },
        text = {
            Box(modifier = Modifier.animateContentSize()) {
                HorizontalDivider(Modifier.align(Alignment.TopCenter).zIndex(1f))
                HorizontalDivider(Modifier.align(Alignment.BottomCenter).zIndex(1f))

                LazyColumn(modifier = Modifier.heightIn(max = 600.dp)) {
                    itemsIndexed(
                        items = urls,
                        key = { _, url -> url }
                    ) { _, url ->
                        val dismissState = rememberSwipeToDismissBoxState()
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                onRemoveLink(url)
                                dismissState.reset()
                            }
                        }
                        val containerColor by animateColorAsState(
                            when (dismissState.targetValue) {
                                SwipeToDismissBoxValue.EndToStart ->
                                    ErrorTonalPalettes.accent1(80.0)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        )
                        val contentColor by animateColorAsState(
                            when (dismissState.targetValue) {
                                SwipeToDismissBoxValue.Settled ->
                                    MaterialTheme.colorScheme.onSurface
                                else -> ErrorTonalPalettes.accent1(10.0)
                            }
                        )
                        SwipeToDismissBox(
                            modifier = Modifier.animateItem(),
                            state = dismissState,
                            enableDismissFromEndToStart = true,
                            enableDismissFromStartToEnd = false,
                            backgroundContent = {
                                Box(Modifier.fillMaxSize().background(containerColor)) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        null,
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(end = 16.dp)
                                            .size(28.dp),
                                        tint = contentColor,
                                    )
                                }
                            },
                        ) {
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        DialogSingleChoiceItemVariant(
                                            text = url,
                                            selected = selectedUrl == url,
                                            onSelect = { selectedUrl = url },
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                            onRemoveLink(url)
                                        },
                                        modifier = Modifier.padding(end = 4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
