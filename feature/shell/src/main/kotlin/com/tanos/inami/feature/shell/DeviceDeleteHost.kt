package com.tanos.inami.feature.shell

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.DeviceDeleteResult
import com.tanos.inami.designsystem.LocalHapticController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DeviceDeleteHostViewModel @Inject constructor(val requests: DeviceDeleteRequests) : ViewModel()

@Composable
internal fun DeviceDeleteHost(viewModel: DeviceDeleteHostViewModel = hiltViewModel()) {
    val requests = viewModel.requests
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val pending by requests.pending.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        requests.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(pending) {
        val consent = pending?.takeUnless { it.launched } ?: return@LaunchedEffect
        requests.onConsentLaunched()
        runCatching { launcher.launch(IntentSenderRequest.Builder(consent.intentSender).build()) }
            .onFailure { requests.onConsentResult(granted = false) }
    }
    LaunchedEffect(requests) {
        requests.results.collect { result ->
            val message = when (result) {
                DeviceDeleteResult.Declined -> null
                is DeviceDeleteResult.Finished -> when {
                    result.failed > 0 -> {
                        haptic.elasticBounce()
                        "Couldn't delete ${songCount(result.failed)} from the device"
                    }
                    result.deleted > 0 -> "Deleted ${songCount(result.deleted)} from the device"
                    else -> null
                }
            }
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun songCount(count: Int) = if (count == 1) "1 song" else "$count songs"
