package com.tanos.inami.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.tanos.inami.provider.ui.QrCodeScanner
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Scans a repository's QR code; the play build has no camera use at all. */
internal class ZxingQrScanner @Inject constructor() : QrCodeScanner {
    @Composable
    override fun rememberScanLauncher(onScanned: (String) -> Unit): () -> Unit {
        val callback by rememberUpdatedState(onScanned)
        val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
            result.contents?.takeIf { it.isNotBlank() }?.let(callback)
        }
        return {
            launcher.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Scan a plugin repository's QR code")
                    .setBeepEnabled(false)
                    .setOrientationLocked(false),
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface QrScannerModule {
    @Binds
    fun bindQrCodeScanner(impl: ZxingQrScanner): QrCodeScanner
}
