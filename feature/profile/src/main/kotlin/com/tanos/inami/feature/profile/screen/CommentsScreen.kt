package com.tanos.inami.feature.profile.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.profile.component.CommentsSection
import com.tanos.inami.feature.profile.viewmodel.CommentsViewModel

@Composable
fun CommentsScreen(
    modifier: Modifier = Modifier,
    trackId: Long? = null,
    viewModel: CommentsViewModel = hiltViewModel(),
) {
    LaunchedEffect(trackId) {
        if (trackId != null) viewModel.bindTrack(trackId)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    CommentsSection(
        state = state,
        onAddComment = viewModel::addCommentAtCurrentPosition,
        onDeleteComment = viewModel::deleteComment,
        onSeekTo = viewModel::seekTo,
        modifier = modifier
            .fillMaxWidth()
            .background(androidx.compose.material3.MaterialTheme.colorScheme.background)
            .padding(16.dp),
    )
}
