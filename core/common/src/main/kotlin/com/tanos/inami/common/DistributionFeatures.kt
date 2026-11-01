package com.tanos.inami.common

/**
 * What this build may do. The play build is a local player: songs come only from the library, and it leaves out the
 * player looks modelled on other apps ([vendorLooks]).
 */
data class DistributionFeatures(val onlineMusic: Boolean, val vendorLooks: Boolean = true)
