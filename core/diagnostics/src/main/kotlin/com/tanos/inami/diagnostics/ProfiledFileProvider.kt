package com.tanos.inami.diagnostics

import androidx.core.content.FileProvider

/**
 * Own provider class so the merger does not fold it into the shell's FileProvider
 * (the merger keys providers by class name, and both want different authorities and paths).
 */
class ProfiledFileProvider : FileProvider()
