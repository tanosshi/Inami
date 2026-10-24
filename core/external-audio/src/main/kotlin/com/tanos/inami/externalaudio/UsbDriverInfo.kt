package com.tanos.inami.externalaudio

object UsbDriverInfo {
    /** `semver+build`, read from the loaded native library; null when the driver failed to load. Loads it on first call. */
    val version: String? get() = UsbAudioNativeBridge.driverVersion
}
