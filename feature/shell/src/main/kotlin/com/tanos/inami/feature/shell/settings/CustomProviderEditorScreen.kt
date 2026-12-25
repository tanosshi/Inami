package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderHttpMethod
import com.tanos.inami.model.CustomProviderResponseFormat
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders
import java.util.UUID
import kotlinx.coroutines.delay

private data class ProviderPreset(
    val name: String,
    val category: CustomProviderCategory,
    val url: String,
    val rootPath: String,
    val mappings: Map<String, String>,
    val responseFormat: CustomProviderResponseFormat = CustomProviderResponseFormat.JSON,
    val mappingAttributes: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
)

private val providerPresets = listOf(
    ProviderPreset(
        "LRCLIB lyrics",
        CustomProviderCategory.LYRICS,
        "https://lrclib.net/api/search?track_name={song}&artist_name={artist}",
        "0",
        mapOf(CustomProviderFields.VALUE to "syncedLyrics"),
    ),
    ProviderPreset(
        "iTunes covers",
        CustomProviderCategory.COVERS,
        "https://itunes.apple.com/search?term={artist}%20{song}&entity=song&limit=1",
        "results.0",
        mapOf(CustomProviderFields.VALUE to "artworkUrl100"),
    ),
    ProviderPreset(
        "Deezer artist covers",
        CustomProviderCategory.ARTIST_COVERS,
        "https://api.deezer.com/search/artist?q={artist}&limit=1",
        "data.0",
        mapOf(CustomProviderFields.VALUE to "picture_xl"),
    ),
    ProviderPreset(
        "iTunes tags",
        CustomProviderCategory.TAGS,
        "https://itunes.apple.com/search?term={artist}%20{song}&entity=song&limit=1",
        "results.0",
        mapOf(
            CustomProviderFields.TITLE to "trackName",
            CustomProviderFields.ARTIST to "artistName",
            CustomProviderFields.ALBUM to "collectionName",
            CustomProviderFields.RELEASE_DATE to "releaseDate",
            CustomProviderFields.GENRES to "primaryGenreName",
        ),
    ),
    ProviderPreset(
        "Last.fm comments",
        CustomProviderCategory.COMMENTS,
        "https://www.last.fm/music/{artist}/_/{song}/+shoutbox?sort=popular",
        "li.shout-list-item",
        mapOf(
            CustomProviderFields.COMMENT_USER to ".link-block-target",
            CustomProviderFields.COMMENT_TEXT to ".shout-body p",
            CustomProviderFields.COMMENT_PROFILE to "img",
            CustomProviderFields.COMMENT_DATE to "time",
        ),
        responseFormat = CustomProviderResponseFormat.HTML,
        mappingAttributes = mapOf(
            CustomProviderFields.COMMENT_USER to "text",
            CustomProviderFields.COMMENT_TEXT to "text",
            CustomProviderFields.COMMENT_PROFILE to "src",
            CustomProviderFields.COMMENT_DATE to "datetime",
        ),
        headers = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://www.last.fm/",
        ),
    ),
)

/** Play: only an open lyrics API and a neutral example, never a template for a service Inami doesn't ship. */
private val playProviderPresets = listOf(
    providerPresets.first(),
    ProviderPreset(
        "Example JSON API",
        CustomProviderCategory.TAGS,
        "https://example.com/api/song?title={song}&artist={artist}",
        "song",
        mapOf(CustomProviderFields.GENRES to "genres"),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomProviderEditorScreen(
    testState: CustomProviderTestState,
    onTest: (CustomMetadataProvider) -> Unit,
    onResetTest: () -> Unit,
    onSave: (CustomMetadataProvider) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var name by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf(CustomProviderCategory.LYRICS.name) }
    var responseFormatName by rememberSaveable { mutableStateOf(CustomProviderResponseFormat.JSON.name) }
    var url by rememberSaveable { mutableStateOf("") }
    var methodName by rememberSaveable { mutableStateOf(CustomProviderHttpMethod.GET.name) }
    var body by rememberSaveable { mutableStateOf("") }
    var headersText by rememberSaveable { mutableStateOf("") }
    var rootPath by rememberSaveable { mutableStateOf("") }
    var mappings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var mappingAttributes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var presetMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var validationMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var testDialogResult by remember { mutableStateOf<CustomProviderTestState?>(null) }
    var lastVerifiedProvider by remember { mutableStateOf<CustomMetadataProvider?>(null) }
    // The play build ships no templates for other services and reminds the user that what they add is on them.
    val onYourOwn = LocalProviders.current.channel == DistributionChannel.PLAY
    val presets = if (onYourOwn) playProviderPresets else providerPresets
    var onYourOwnAccepted by rememberSaveable { mutableStateOf(!onYourOwn) }

    val category = CustomProviderCategory.valueOf(categoryName)
    val responseFormat = CustomProviderResponseFormat.valueOf(responseFormatName)
    val method = CustomProviderHttpMethod.valueOf(methodName)
    val testSucceeded = testState is CustomProviderTestState.Success
    val testContainerColor by animateColorAsState(
        if (testSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        label = "test button container",
    )
    val testContentColor by animateColorAsState(
        if (testSucceeded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        label = "test button content",
    )
    val testBorderColor by animateColorAsState(
        if (testSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        label = "test button border",
    )
    val provider = CustomMetadataProvider(
        id = remember { UUID.randomUUID().toString() },
        name = name.trim(),
        category = category,
        urlTemplate = url.trim(),
        method = method,
        responseFormat = responseFormat,
        requestBodyTemplate = body,
        headers = parseHeaders(headersText),
        rootPath = rootPath.trim(),
        mappings = mappings.mapValues { it.value.trim() }.filterValues { it.isNotBlank() },
        mappingAttributes = mappingAttributes.mapValues { it.value.trim() }.filterValues { it.isNotBlank() },
    )

    if (!onYourOwnAccepted) {
        AlertDialog(
            onDismissRequest = onNavigateUp,
            icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_youre_on_your_own)) },
            text = {
                Text(
                    stringResource(R.string.settings_this_is_a_source_you_add_yourself),
                )
            },
            confirmButton = {
                TextButton(onClick = { haptic.quickClick(); onYourOwnAccepted = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_i_understand)) }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_go_back)) }
            },
        )
    }

    LaunchedEffect(testState) {
        when (val result = testState) {
            is CustomProviderTestState.Success -> {
                lastVerifiedProvider = provider
                delay(TEST_SUCCESS_DURATION_MS)
                testDialogResult = result
                onResetTest()
            }
            is CustomProviderTestState.Failure -> testDialogResult = result
            else -> Unit
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.settings_add_a_source),
                onNavigateUp = onNavigateUp,
                navigationLabel = stringResource(R.string.shell_back),
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    Button(
                        onClick = {
                            haptic.quickClick()
                            testDialogResult = null
                            validationMessage = validateProvider(provider)
                            if (validationMessage == null) onTest(provider)
                        },
                        enabled = testState !is CustomProviderTestState.Running,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = testContainerColor,
                            contentColor = testContentColor,
                        ),
                        border = BorderStroke(1.dp, testBorderColor),
                        modifier = Modifier.weight(1f).widthIn(max = 350.dp).heightIn(min = 48.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        AnimatedContent(
                            targetState = when (testState) {
                                is CustomProviderTestState.Running -> "running"
                                is CustomProviderTestState.Success -> "success"
                                else -> "idle"
                            },
                            transitionSpec = InamiMotion.current.crossfade(),
                            label = "test button icon",
                        ) { state ->
                            when (state) {
                                "running" -> LoadingIndicator(
                                    modifier = Modifier.height(18.dp).widthIn(min = 18.dp, max = 18.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                "success" -> Icon(Icons.Filled.Check, contentDescription = null)
                                else -> Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            }
                        }
                        Text(stringResource(R.string.settings_test))
                    }
                    Button(
                        onClick = {
                            haptic.quickClick()
                            validationMessage = validateProvider(provider)
                                ?: "Test this exact configuration and review its final host before saving."
                                    .takeIf { lastVerifiedProvider != provider }
                            if (validationMessage == null) onSave(provider)
                        },
                        modifier = Modifier.weight(1f).widthIn(max = 350.dp).heightIn(min = 48.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Text(stringResource(R.string.settings_save_2))
                    }
                }
            }
        },
    ) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).scrollTopFade(listState),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "provider-error") {
                val errorMessage = validationMessage ?: (testState as? CustomProviderTestState.Failure)?.message
                val shownMessage = rememberLastShown(errorMessage)
                AnimatedVisibility(
                    visible = errorMessage != null,
                    enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                    exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                ) {
                    shownMessage?.let { ResultCard(false, it) }
                }
            }
            item {
                RevealColumn(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    spacing = 16.dp,
                ) {
                    if (onYourOwn) {
                        Surface(shape = cardShapes.large, color = MaterialTheme.colorScheme.errorContainer) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                Text(
                                    stringResource(R.string.settings_youre_on_your_own_here_inami_doesnt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                    Surface(
                        shape = cardShapes.large,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Code, contentDescription = null)
                            Column {
                                Text(
                                    when (responseFormat) {
                                        CustomProviderResponseFormat.JSON -> stringResource(R.string.settings_json_source)
                                        CustomProviderResponseFormat.HTML -> stringResource(R.string.settings_html_scraper)
                                        CustomProviderResponseFormat.TEXT -> stringResource(R.string.settings_plain_text_source)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    when (responseFormat) {
                                        CustomProviderResponseFormat.JSON ->
                                            stringResource(R.string.settings_read_structured_api_responses_using_dot)
                                        CustomProviderResponseFormat.HTML ->
                                            stringResource(R.string.settings_read_web_pages_using_css_like_tag)
                                        CustomProviderResponseFormat.TEXT ->
                                            stringResource(R.string.settings_use_the_whole_response_lyrics_or_lrc)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    Box {
                        OutlinedButton(onClick = { haptic.quickClick(); presetMenuExpanded = true }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.settings_start_from_an_existing_source))
                            Icon(Icons.Filled.ExpandMore, contentDescription = null)
                        }
                        InamiDropdownMenu(
                            expanded = presetMenuExpanded,
                            onDismissRequest = { presetMenuExpanded = false },
                        ) {
                            presets.forEach { preset ->
                                InamiDropdownMenuItem(
                                    text = preset.name,
                                    onClick = {
                                        haptic.quickClick()
                                        name = preset.name
                                        categoryName = preset.category.name
                                        responseFormatName = preset.responseFormat.name
                                        url = preset.url
                                        rootPath = preset.rootPath
                                        mappings = preset.mappings
                                        mappingAttributes = preset.mappingAttributes
                                        headersText = preset.headers.entries.joinToString("\n") { (key, value) -> "$key: $value" }
                                        presetMenuExpanded = false
                                        onResetTest()
                                    },
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; onResetTest() },
                        label = { Text(stringResource(R.string.settings_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.settings_response_format), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomProviderResponseFormat.entries.forEach { option ->
                            FilterChip(
                                shape = cardShapes.extraLargeIncreased,
                                selected = responseFormat == option,
                                onClick = {
                                    haptic.quickClick()
                                    responseFormatName = option.name
                                    rootPath = ""
                                    mappings = emptyMap()
                                    mappingAttributes = emptyMap()
                                    onResetTest()
                                },
                                label = { Text(option.name) },
                            )
                        }
                    }
                    Text(stringResource(R.string.settings_provides), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomProviderCategory.entries.forEach { option ->
                            FilterChip(
                                shape = cardShapes.extraLargeIncreased,
                                selected = category == option,
                                onClick = {
                                    haptic.quickClick()
                                    categoryName = option.name
                                    mappings = emptyMap()
                                    mappingAttributes = emptyMap()
                                    onResetTest()
                                },
                                label = { Text(option.label()) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; onResetTest() },
                        label = { Text(stringResource(R.string.settings_api_url_template)) },
                        supportingText = { Text(stringResource(R.string.settings_example_https_example_com_api_song_song)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (responseFormat != CustomProviderResponseFormat.TEXT) Surface(
                        shape = cardShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                if (responseFormat == CustomProviderResponseFormat.JSON) stringResource(R.string.settings_json_mapping) else stringResource(R.string.settings_html_selectors),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                if (responseFormat == CustomProviderResponseFormat.JSON) {
                                    stringResource(R.string.settings_paths_use_dot_notation_and_array_indexes)
                                } else {
                                    stringResource(R.string.settings_selectors_support_tags_classes_and)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = rootPath,
                                onValueChange = { rootPath = it; onResetTest() },
                                label = {
                                    Text(
                                        if (responseFormat == CustomProviderResponseFormat.HTML) {
                                            if (category == CustomProviderCategory.COMMENTS) stringResource(R.string.settings_comment_item_selector) else stringResource(R.string.settings_result_item_selector)
                                        } else if (category == CustomProviderCategory.COMMENTS) {
                                            stringResource(R.string.settings_comments_array_path)
                                        } else {
                                            stringResource(R.string.settings_root_path_optional)
                                        },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            mappingFields(category, responseFormat).forEach { (key, label) ->
                                OutlinedTextField(
                                    value = mappings[key].orEmpty(),
                                    onValueChange = { value ->
                                        mappings = mappings + (key to value)
                                        onResetTest()
                                    },
                                    label = { Text(label) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (responseFormat == CustomProviderResponseFormat.HTML) {
                                    OutlinedTextField(
                                        value = mappingAttributes[key].orEmpty().ifBlank { "text" },
                                        onValueChange = { value ->
                                            mappingAttributes = mappingAttributes + (key to value)
                                            onResetTest()
                                        },
                                        label = { Text(stringResource(R.string.settings_extract_for, label)) },
                                        supportingText = { Text(stringResource(R.string.settings_use_text_or_an_attribute_such_as)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { haptic.quickClick(); advancedExpanded = !advancedExpanded },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (advancedExpanded) stringResource(R.string.settings_hide_request_options) else stringResource(R.string.settings_additional_request_options))
                        Icon(Icons.Filled.ExpandMore, contentDescription = null)
                    }
                    AnimatedVisibility(
                        visible = advancedExpanded,
                        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
                        exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
                    ) {
                        RevealColumn(spacing = 12.dp) {
                            Text(stringResource(R.string.settings_method), style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CustomProviderHttpMethod.entries.forEach { option ->
                                    FilterChip(
                                        shape = cardShapes.extraLargeIncreased,
                                        selected = method == option,
                                        onClick = { haptic.quickClick(); methodName = option.name; onResetTest() },
                                        label = { Text(option.name) },
                                    )
                                }
                            }
                            AnimatedVisibility(method == CustomProviderHttpMethod.POST) {
                                OutlinedTextField(
                                    value = body,
                                    onValueChange = { body = it; onResetTest() },
                                    label = { Text(stringResource(R.string.settings_json_request_body)) },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            OutlinedTextField(
                                value = headersText,
                                onValueChange = { headersText = it; onResetTest() },
                                label = { Text(stringResource(R.string.settings_headers)) },
                                supportingText = { Text(stringResource(R.string.settings_one_per_line_authorization_bearer_token)) },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                }
            }
        }
    }

    testDialogResult?.let { result ->
        ProviderTestResultDialog(
            result = result,
            onDismiss = {
                testDialogResult = null
                onResetTest()
            },
        )
    }
}

@Composable
private fun ResultCard(success: Boolean, message: String) {
    Surface(
        shape = cardShapes.large,
        color = if (success) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(message, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ProviderTestResultDialog(
    result: CustomProviderTestState,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var sampleExpanded by rememberSaveable(result) { mutableStateOf(false) }
    val success = result as? CustomProviderTestState.Success
    val failure = result as? CustomProviderTestState.Failure
    val responseSample = success?.responseSample ?: failure?.responseSample

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (success != null) stringResource(R.string.settings_the_source_works) else stringResource(R.string.settings_the_source_didnt_answer)) },
        text = {
            RevealColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                spacing = 12.dp,
            ) {
                if (success != null) {
                    Text(success.summary, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.settings_tested_with, success.song),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    success.values.forEach { (label, value) ->
                        Surface(
                            shape = cardShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                                Text(value, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                } else if (failure != null) {
                    Text(failure.message, color = MaterialTheme.colorScheme.error)
                }

                if (!responseSample.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { haptic.quickClick(); sampleExpanded = !sampleExpanded },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (sampleExpanded) stringResource(R.string.settings_hide_fetched_data_sample) else stringResource(R.string.settings_show_fetched_data_sample))
                        Icon(Icons.Filled.ExpandMore, contentDescription = null)
                    }
                    AnimatedVisibility(sampleExpanded) {
                        Surface(
                            shape = cardShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
                        ) {
                            Text(
                                responseSample,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_done)) } },
    )
}

private fun mappingFields(
    category: CustomProviderCategory,
    responseFormat: CustomProviderResponseFormat,
): List<Pair<String, String>> {
    val suffix = if (responseFormat == CustomProviderResponseFormat.HTML) "selector" else "path"
    return when (category) {
    CustomProviderCategory.LYRICS -> listOf(CustomProviderFields.VALUE to "Lyrics value $suffix")
    CustomProviderCategory.COVERS -> listOf(CustomProviderFields.VALUE to "Cover URL $suffix")
    CustomProviderCategory.ARTIST_COVERS -> listOf(CustomProviderFields.VALUE to "Artist cover URL $suffix")
    CustomProviderCategory.TAGS -> listOf(
        CustomProviderFields.TITLE to "Song title $suffix (optional)",
        CustomProviderFields.ARTIST to "Artist $suffix (optional)",
        CustomProviderFields.ALBUM to "Album $suffix (optional)",
        CustomProviderFields.RELEASE_DATE to "Release date $suffix (optional)",
        CustomProviderFields.GENRES to "Genres $suffix",
    )
    CustomProviderCategory.COMMENTS -> listOf(
        CustomProviderFields.COMMENT_USER to "Comment author $suffix (optional)",
        CustomProviderFields.COMMENT_TEXT to "Comment text $suffix",
        CustomProviderFields.COMMENT_PROFILE to "Profile URL $suffix (optional)",
        CustomProviderFields.COMMENT_DATE to "Date $suffix (optional)",
        CustomProviderFields.COMMENT_POSITION_MS to "Position in milliseconds $suffix (optional)",
    )
    }
}

private fun validateProvider(provider: CustomMetadataProvider): String? = when {
    provider.name.isBlank() -> "Give the source a name."
    !provider.urlTemplate.startsWith("https://", ignoreCase = true) -> "Only HTTPS addresses are allowed."
    "{song}" !in provider.urlTemplate && "{artist}" !in provider.urlTemplate &&
        "{song}" !in provider.requestBodyTemplate && "{artist}" !in provider.requestBodyTemplate ->
        "Use at least one {song} or {artist} placeholder."
    provider.responseFormat == CustomProviderResponseFormat.HTML && provider.rootPath.isBlank() ->
        "Add the HTML selector for each result item."
    provider.category != CustomProviderCategory.TAGS && provider.mappings.values.none { it.isNotBlank() } ->
        "Add the response path or HTML selector that contains the value."
    provider.category == CustomProviderCategory.TAGS && provider.mappings.values.none { it.isNotBlank() } ->
        "Map at least one tag value."
    else -> null
}

private fun parseHeaders(value: String): Map<String, String> = value.lineSequence()
    .mapNotNull { line ->
        val separator = line.indexOf(':')
        if (separator <= 0) null else line.substring(0, separator).trim() to line.substring(separator + 1).trim()
    }
    .filter { (key, value) -> key.isNotBlank() && value.isNotBlank() }
    .toMap()

private fun CustomProviderCategory.label(): String = when (this) {
    CustomProviderCategory.LYRICS -> "Lyrics"
    CustomProviderCategory.COVERS -> "Covers"
    CustomProviderCategory.ARTIST_COVERS -> "Artist covers"
    CustomProviderCategory.TAGS -> "Tags"
    CustomProviderCategory.COMMENTS -> "Comments"
}

private const val TEST_SUCCESS_DURATION_MS = 1_800L
