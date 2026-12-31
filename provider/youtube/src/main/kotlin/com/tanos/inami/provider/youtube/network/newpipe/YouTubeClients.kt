package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.provider.youtube.network.potoken.BotGuardProtocol
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

@Serializable
internal data class ClientDevice(
    val make: String,
    val model: String,
    val osName: String,
    val osVersion: String,
)

@Serializable
internal enum class ClientToken {
    /** The client is served without a PO token. */
    @SerialName("none")
    NONE,

    @SerialName("token")
    TOKEN,

    /** The token only counts together with the user agent it was minted for. */
    @SerialName("tokenWithUserAgent")
    TOKEN_WITH_USER_AGENT,
}

/** One of YouTube's own apps that Inami can ask as. */
@Serializable
internal data class InnertubeClient(
    @SerialName("name") val clientName: String,
    @SerialName("id") val numericId: Int,
    @SerialName("screen") val clientScreen: String? = null,
    /** Left out for the web clients, whose version is read from YouTube. */
    @SerialName("version") val fixedVersion: String? = null,
    @SerialName("userAgent") val fixedUserAgent: String? = null,
    val device: ClientDevice? = null,
    val token: ClientToken = ClientToken.NONE,
) {
    /** The same app may be listed twice with different versions; YouTube judges each version on its own. */
    val identity: String get() = "$clientName@${fixedVersion.orEmpty()}"

    val version: String
        get() = fixedVersion ?: runCatching { YoutubeParsingHelper.getClientVersion() }.getOrElse { WEB_CLIENT_VERSION }

    val userAgent: String
        get() = fixedUserAgent ?: if (clientName == VISIONOS) visionOsUserAgent() else BotGuardProtocol.USER_AGENT

    private fun visionOsUserAgent(): String =
        runCatching { YoutubeParsingHelper.getVisionOsUserAgent(Localization.DEFAULT) }.getOrNull() ?: BotGuardProtocol.USER_AGENT
}

/** Which clients to ask as, best first. A newer one can be published without an app update. */
@Serializable
internal data class YouTubeRecipe(
    val schema: Int,
    val revision: Long,
    val clients: List<InnertubeClient>,
) {
    fun encode(): String = recipeJson.encodeToString(serializer(), this)

    companion object {
        /** Null unless every value is one Inami knows how to use; addresses are not part of a recipe on purpose. */
        fun parse(text: String): YouTubeRecipe? =
            runCatching { recipeJson.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.isValid() }
    }
}

private fun YouTubeRecipe.isValid(): Boolean =
    schema == RECIPE_SCHEMA && revision > 0 && clients.size in 1..MAX_CLIENTS &&
        clients.distinctBy { it.identity }.size == clients.size && clients.all { it.isValid() }

private fun InnertubeClient.isValid(): Boolean {
    val texts = listOfNotNull(clientScreen, device?.make, device?.model, device?.osName, device?.osVersion)
    return CLIENT_NAME.matches(clientName) && numericId in 1..MAX_CLIENT_ID &&
        (if (fixedVersion == null) clientName in WEB_CLIENTS else CLIENT_VERSION.matches(fixedVersion)) &&
        (if (fixedUserAgent == null) clientName == VISIONOS || clientName in BROWSER_CLIENTS else HEADER_TEXT.matches(fixedUserAgent)) &&
        texts.all(SHORT_TEXT::matches)
}

private const val RECIPE_SCHEMA = 1
private const val MAX_CLIENTS = 12
private const val MAX_CLIENT_ID = 999
private const val VISIONOS = "VISIONOS"
private const val WEB_CLIENT_VERSION = "2.20260805.01.00"
private val WEB_CLIENTS = setOf("WEB", "MWEB")
private val BROWSER_CLIENTS = setOf("WEB", "WEB_REMIX", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
private val CLIENT_NAME = Regex("[A-Z][A-Z0-9_]{1,59}")
private val CLIENT_VERSION = Regex("[0-9A-Za-z][0-9A-Za-z._-]{0,39}")

// OkHttp throws on anything but printable ASCII in a header.
private val HEADER_TEXT = Regex("[ -~]{8,300}")
private val SHORT_TEXT = Regex("[ -~]{1,60}")

private val recipeJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/**
 * The recipe this version of the app ships. `streaming/youtube-clients.json` in the repository is the published copy;
 * raise [YouTubeRecipe.revision] in both when the clients change.
 */
internal val BUNDLED_RECIPE = YouTubeRecipe(
    schema = RECIPE_SCHEMA,
    revision = 2026_12_31_02L,
    clients = listOf(
        InnertubeClient(
            clientName = VISIONOS,
            numericId = 101,
            clientScreen = "WATCH",
            fixedVersion = "1.04",
            device = ClientDevice(make = "Apple", model = "RealityDevice17,1", osName = "visionOS", osVersion = "26.6.0.23O770"),
            token = ClientToken.TOKEN,
        ),
        InnertubeClient(
            clientName = "IOS_PRODUCER",
            numericId = 92,
            fixedVersion = "0.147.945",
            fixedUserAgent = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            device = ClientDevice(make = "Apple", model = "iPhone16,2", osName = "iPhone", osVersion = "18.3.2.22D82"),
        ),
        InnertubeClient(
            clientName = VISIONOS,
            numericId = 101,
            clientScreen = "WATCH",
            fixedVersion = "0.1",
            device = ClientDevice(make = "Apple", model = "RealityDevice17,1", osName = "visionOS", osVersion = "26.6.0.23O770"),
        ),
        InnertubeClient(
            clientName = "IOS_PRODUCER",
            numericId = 92,
            fixedVersion = "0.130.3",
            fixedUserAgent = "com.google.ios.youtubeproducer/0.130.3 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            device = ClientDevice(make = "Apple", model = "iPhone16,2", osName = "iPhone", osVersion = "18.3.2.22D82"),
        ),
        // Only knows songs made for children, which the visionOS app never plays.
        InnertubeClient(
            clientName = "ANDROID_KIDS",
            numericId = 18,
            fixedVersion = "10.26.1",
            fixedUserAgent = "com.google.android.apps.youtube.kids/10.26.1 (Linux; U; Android 14; Pixel 8) gzip",
            device = ClientDevice(make = "Google", model = "Pixel 8", osName = "Android", osVersion = "14"),
        ),
        InnertubeClient(
            clientName = "WEB_REMIX",
            numericId = 67,
            fixedVersion = "1.20260804.16.00",
            token = ClientToken.TOKEN_WITH_USER_AGENT,
        ),
        InnertubeClient(clientName = "WEB", numericId = 1, token = ClientToken.TOKEN_WITH_USER_AGENT),
        InnertubeClient(
            clientName = "MWEB",
            numericId = 2,
            clientScreen = "WATCH",
            fixedUserAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36",
            token = ClientToken.TOKEN,
        ),
        InnertubeClient(
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            numericId = 85,
            clientScreen = "EMBED",
            fixedVersion = "2.0",
            token = ClientToken.TOKEN,
        ),
    ),
)
