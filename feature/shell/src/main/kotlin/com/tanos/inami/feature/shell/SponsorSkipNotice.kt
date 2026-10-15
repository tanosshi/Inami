package com.tanos.inami.feature.shell

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.model.SponsorCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@HiltViewModel
class SponsorSkipNoticeViewModel @Inject constructor(sponsorBlock: SponsorBlockRepository) : ViewModel() {
    val skips: Flow<SponsorCategory> = sponsorBlock.skips
}

@Composable
internal fun SponsorSkipNotice(viewModel: SponsorSkipNoticeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.skips.collect { category ->
            Toast.makeText(context, "Skipped ${category.label.lowercase()}", Toast.LENGTH_SHORT).show()
        }
    }
}
