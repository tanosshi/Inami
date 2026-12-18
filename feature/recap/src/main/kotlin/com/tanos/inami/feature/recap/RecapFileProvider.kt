package com.tanos.inami.feature.recap

import androidx.core.content.FileProvider

/** Own subclass so the manifest merger keeps it apart from the shell module's FileProvider. */
class RecapFileProvider : FileProvider()
