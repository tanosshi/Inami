package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Who turns YouTube's names into addresses. [PHONE] leaves it to the network the phone is on, the others are asked over HTTPS. */
@Serializable
enum class DnsService(val label: String) {
    PHONE("Off"),
    CLOUDFLARE("Cloudflare"),
    GOOGLE("Google"),
    QUAD9("Quad9"),
}
