package com.tanos.inami.network.potoken

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

internal data class BotGuardChallenge(
    val program: String,
    val globalName: String,
    val interpreterJavascript: String?,
    val interpreterUrl: String?,
)

internal data class IntegrityToken(
    val token: String,
    val ttlSeconds: Long,
    val refreshThresholdSeconds: Long,
)

internal object BotGuardProtocol {
    const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
    const val CREATE_URL = "https://jnn-pa.googleapis.com/\$rpc/google.internal.waa.v1.Waa/Create"
    const val GENERATE_IT_URL = "https://www.youtube.com/api/jnn/v1/GenerateIT"
    const val API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
    const val USER_AGENT =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/131.0.0.0 Safari/537.36"
    const val CONTENT_TYPE = "application/json+protobuf"

    val headers: Map<String, String> = mapOf(
        "x-goog-api-key" to API_KEY,
        "x-user-agent" to "grpc-web-javascript/0.1",
        "User-Agent" to USER_AGENT,
    )

    fun createBody(): String = JsonArray(listOf(JsonPrimitive(REQUEST_KEY))).toString()

    fun generateItBody(botGuardResponse: String): String =
        JsonArray(listOf(JsonPrimitive(REQUEST_KEY), JsonPrimitive(botGuardResponse))).toString()

    /**
     * Reads a Create response. The challenge comes either as a plain array in the first slot, or scrambled in the
     * second: base64 whose every byte was shifted down by 97.
     */
    fun parseChallenge(body: String): BotGuardChallenge {
        val root = json.parseToJsonElement(body) as? JsonArray ?: error("BotGuard challenge is not an array")
        val scrambled = (root.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content
        val fields = when {
            scrambled != null -> json.parseToJsonElement(descramble(scrambled)) as? JsonArray
            else -> root.getOrNull(0) as? JsonArray
        } ?: error("BotGuard challenge has no data")
        return BotGuardChallenge(
            program = fields.stringAt(PROGRAM) ?: error("BotGuard challenge has no program"),
            globalName = fields.stringAt(GLOBAL_NAME) ?: error("BotGuard challenge has no global name"),
            interpreterJavascript = fields.firstStringIn(WRAPPED_SCRIPT),
            interpreterUrl = fields.firstStringIn(WRAPPED_URL),
        ).also {
            check(it.interpreterJavascript != null || it.interpreterUrl != null) { "BotGuard challenge has no interpreter" }
        }
    }

    fun parseIntegrityToken(body: String): IntegrityToken {
        val root = json.parseToJsonElement(body) as? JsonArray ?: error("GenerateIT response is not an array")
        val token = root.stringAt(0) ?: error("GenerateIT returned no integrity token")
        return IntegrityToken(
            token = token,
            ttlSeconds = root.longAt(1) ?: DEFAULT_TTL_SECONDS,
            refreshThresholdSeconds = root.longAt(2) ?: DEFAULT_REFRESH_THRESHOLD_SECONDS,
        )
    }

    fun descramble(scrambled: String): String {
        val bytes = Base64.getDecoder().decode(scrambled.toStandardBase64())
        return String(ByteArray(bytes.size) { (bytes[it] + 97).toByte() }, Charsets.UTF_8)
    }

    private fun String.toStandardBase64(): String =
        replace('-', '+').replace('_', '/').replace('.', '=')

    private fun JsonArray.stringAt(index: Int): String? =
        (getOrNull(index) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf(String::isNotBlank)

    private fun JsonArray.longAt(index: Int): Long? = (getOrNull(index) as? JsonPrimitive)?.longOrNull

    private fun JsonArray.firstStringIn(index: Int): String? =
        (getOrNull(index) as? JsonArray)
            ?.firstNotNullOfOrNull { element: JsonElement ->
                (element as? JsonPrimitive)?.takeIf { it != JsonNull && it.isString }?.content?.takeIf(String::isNotBlank)
            }

    private const val WRAPPED_SCRIPT = 1
    private const val WRAPPED_URL = 2
    private const val PROGRAM = 4
    private const val GLOBAL_NAME = 5
    private const val DEFAULT_TTL_SECONDS = 6 * 60 * 60L
    private const val DEFAULT_REFRESH_THRESHOLD_SECONDS = 5 * 60L
    private val json = Json { ignoreUnknownKeys = true }
}

internal fun ytDlpPoTokenExtractorArgs(token: SessionPoToken): String {
    val tokens = YT_DLP_WEB_CLIENTS.joinToString(",") { client -> "$client.gvs+${token.token}" }
    // yt-dlp must not fetch its own visitor identity: the token is bound to this one.
    return "youtube:po_token=$tokens;visitor_data=${token.visitorData};player_skip=webpage,configs"
}

private val YT_DLP_WEB_CLIENTS = listOf("web", "web_safari", "web_music", "mweb")
