package com.tanos.inami.feature.library.browse

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.LibraryFolder
import com.tanos.inami.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

/** The folders the user opened, root first. Holds IDs only; names are read live from the repository. */
@Stable
class FolderNavigation {
    private val trail = mutableStateListOf<Long>()
    val ids: List<Long> get() = trail
    val selected: Long? get() = trail.lastOrNull()

    fun open(id: Long) {
        val existing = trail.indexOf(id)
        if (existing >= 0) while (trail.lastIndex > existing) trail.removeAt(trail.lastIndex)
        else trail.add(id)
    }

    fun up() {
        if (trail.isNotEmpty()) trail.removeAt(trail.lastIndex)
    }

    fun root() = trail.clear()
}

/** Browsing position per backend: switching devices starts again at the top. */
@Composable
fun rememberFolderNavigation(owner: Any): FolderNavigation = remember(owner) { FolderNavigation() }

/** A folder without a name (hidden by the other device, or not synced yet) still gets a label. */
fun folderLabel(name: String?): String = name?.takeIf(String::isNotBlank) ?: "Folder"

/** "12 songs · 3 folders", leaving out the parts that are zero. */
internal fun folderSummary(songCount: Int, childCount: Int): String = listOfNotNull(
    songCount.takeIf { it > 0 }?.let { if (it == 1) "1 song" else "$it songs" },
    childCount.takeIf { it > 0 }?.let { if (it == 1) "1 folder" else "$it folders" },
).joinToString(" · ").ifEmpty { "Empty" }

/**
 * The Folders destination for every backend: a location bar with breadcrumbs, subfolders as one segmented list,
 * and the songs of the open folder below, with the same rows, selection and queueing as Tracks. Back goes up a
 * folder before it leaves the screen.
 */
@Composable
fun FolderBrowserContent(
    music: MusicRepository,
    request: SongPagingRequest,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onPlay: (songId: Long, queue: List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    errorMessage: (Throwable) -> String,
    contentPadding: PaddingValues,
    emptyMessage: String = "No folders yet",
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    rootAction: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val navigation = rememberFolderNavigation(music)
    val selected = navigation.selected
    BackHandler(enabled = selected != null) {
        haptic.quickClick()
        navigation.up()
    }
    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        FolderLocationBar(
            music = music,
            navigation = navigation,
            rootAction = rootAction,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
        )
        // Deeper folders slide in from the end, going up slides back; depth decides the direction.
        AnimatedContent(
            targetState = navigation.ids.size to selected,
            transitionSpec = {
                val forward = targetState.first >= initialState.first
                (slideInHorizontally(motion.spatial()) { width -> if (forward) width / 6 else -width / 6 } + fadeIn(motion.effects()))
                    .togetherWith(slideOutHorizontally(motion.spatial()) { width -> if (forward) -width / 6 else width / 6 } + fadeOut(motion.fastEffects()))
            },
            contentKey = { it.second },
            label = "folderLevel",
            modifier = Modifier.weight(1f),
        ) { (_, folderId) ->
            FolderLevel(
                music = music,
                folderId = folderId,
                onOpen = { id ->
                    haptic.screenTransition()
                    navigation.open(id)
                },
                request = request,
                favoriteIds = favoriteIds,
                selectedSongIds = selectedSongIds,
                onPlay = onPlay,
                onSongSelect = onSongSelect,
                onSongOptions = onSongOptions,
                onFavoriteChange = onFavoriteChange,
                errorMessage = errorMessage,
                bottomPadding = contentPadding.calculateBottomPadding(),
                emptyMessage = emptyMessage,
                emptyHint = emptyHint,
                emptyActionLabel = emptyActionLabel,
                onEmptyAction = onEmptyAction,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderLocationBar(
    music: MusicRepository,
    navigation: FolderNavigation,
    rootAction: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val crumbs = navigation.ids
    val crumbState = rememberLazyListState()
    LaunchedEffect(crumbs.size) { if (crumbs.isNotEmpty()) crumbState.animateScrollToItem(crumbs.size) }
    // The gaps are part of what shrinks; spacing on the row would vanish in one step at the end.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(visible = crumbs.isNotEmpty()) {
            InamiTooltip("Up one folder") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        navigation.up()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up one folder")
                }
            }
        }
        LazyRow(
            state = crumbState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "root") {
                FolderCrumb(
                    label = "Folders",
                    current = crumbs.isEmpty(),
                    leadingHome = true,
                    onClick = {
                        haptic.quickClick()
                        navigation.root()
                    },
                )
            }
            itemsIndexed(crumbs, key = { _, id -> id }) { index, id ->
                val crumb by remember(music, id) { music.observeFolder(id) }.collectAsState(null)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    FolderCrumb(
                        label = folderLabel(crumb?.name),
                        current = index == crumbs.lastIndex,
                        onClick = {
                            haptic.quickClick()
                            navigation.open(id)
                        },
                    )
                }
            }
        }
        AnimatedVisibility(visible = crumbs.isEmpty() && rootAction != null) {
            Box(Modifier.padding(start = 8.dp)) { rootAction?.invoke() }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderCrumb(label: String, current: Boolean, onClick: () -> Unit, leadingHome: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (current) {
        Surface(
            color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
            shape = badgeShape,
            modifier = Modifier.semantics { contentDescription = "Current folder $label" },
        ) {
            CrumbLabel(label, leadingHome, FontWeight.SemiBold, Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    } else {
        TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
            CrumbLabel(label, leadingHome, FontWeight.Normal)
        }
    }
}

@Composable
private fun CrumbLabel(label: String, leadingHome: Boolean, weight: FontWeight, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (leadingHome) Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = weight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderLevel(
    music: MusicRepository,
    folderId: Long?,
    onOpen: (Long) -> Unit,
    request: SongPagingRequest,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onPlay: (songId: Long, queue: List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    errorMessage: (Throwable) -> String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    emptyMessage: String,
    emptyHint: String?,
    emptyActionLabel: String?,
    onEmptyAction: () -> Unit,
) {
    val pages = remember(music, folderId) { music.pagedFolders(folderId) }.collectAsLazyPagingItems()
    val folder by remember(music, folderId) { folderId?.let(music::observeFolder) ?: flowOf(null) }.collectAsState(null)
    val refresh = pages.loadState.refresh
    // Paging reloads whenever the library changes; only a first load with nothing to show yet gets an indicator.
    val firstLoad = refresh is LoadState.Loading && pages.itemCount == 0
    Column(Modifier.fillMaxSize()) {
        if (folderId != null) {
            folder?.let { FolderTitle(it, Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        }
        when {
            firstLoad -> DelayedLoading(Modifier.fillMaxWidth().weight(1f, fill = folderId == null))
            refresh is LoadState.Error && pages.itemCount == 0 -> FolderError(
                message = "Couldn't load folders",
                onRetry = pages::retry,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            folderId == null && pages.itemCount == 0 -> {
                EmptyState(emptyMessage, hint = emptyHint, actionLabel = emptyActionLabel, onAction = onEmptyAction)
                return@Column
            }
        }
        if (pages.itemCount > 0) {
            if (folderId != null) SectionLabel("Folders")
            SubfolderList(
                pages = pages,
                onOpen = onOpen,
                bottomPadding = if (folderId == null) bottomPadding else 0.dp,
                modifier = (if (folderId == null) Modifier.weight(1f) else Modifier.heightIn(max = SubfolderPeekHeight))
                    .fillMaxWidth(),
            )
        }
        if (folderId != null) {
            if (folder == null && refresh !is LoadState.Loading) {
                FolderError(
                    message = "This folder is unavailable or is still syncing",
                    onRetry = null,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else if (folder != null) {
                if (pages.itemCount > 0) SectionLabel("Songs")
                Box(Modifier.weight(1f)) {
                    PagedTracksContent(
                        music = music,
                        request = remember(request, folderId) { request.copy(folderId = folderId) },
                        favoriteIds = favoriteIds,
                        selectedSongIds = selectedSongIds,
                        onPlay = onPlay,
                        onSongSelect = onSongSelect,
                        onSongOptions = onSongOptions,
                        onFavoriteChange = onFavoriteChange,
                        errorMessage = errorMessage,
                        contentPadding = PaddingValues(bottom = bottomPadding),
                        emptyMessage = "No songs directly in this folder",
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderTitle(folder: LibraryFolder, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            folderLabel(folder.name),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            folderSummary(folder.songCount, folder.childCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SubfolderList(
    pages: LazyPagingItems<LibraryFolder>,
    onOpen: (Long) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val folderShape = MaterialShapes.Cookie7Sided.toShape()
    LazyColumn(
        modifier = modifier.scrollTopFade(listState),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(pages.itemCount, key = pages.itemKey { it.id }) { index ->
            val child = pages[index] ?: return@items
            SegmentedListItem(
                index = index,
                count = pages.itemCount,
                onClick = { onOpen(child.id) },
                onClickLabel = "Open ${folderLabel(child.name)}",
                modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, folderShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        folderLabel(child.name),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        folderSummary(child.songCount, child.childCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pages.loadState.append is LoadState.Loading) {
            item(key = "append-loading") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(32.dp))
                }
            }
        }
        if (pages.loadState.append is LoadState.Error) {
            item(key = "append-error") {
                FolderError("Couldn't load more folders", onRetry = pages::retry, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun FolderError(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = cardShapes.largeIncreased,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onRetry != null) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onRetry()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Retry") }
            }
        }
    }
}

/** Shown only when loading takes long enough to notice, so quick loads don't flash an indicator. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DelayedLoading(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        visible = true
    }
    Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible = visible, enter = fadeIn(InamiMotion.current.effects()), exit = fadeOut(InamiMotion.current.effects())) {
            LoadingIndicator(Modifier.semantics { contentDescription = "Loading folders" })
        }
    }
}

private val SubfolderPeekHeight = 232.dp
private const val LOADING_DELAY_MS = 300L
