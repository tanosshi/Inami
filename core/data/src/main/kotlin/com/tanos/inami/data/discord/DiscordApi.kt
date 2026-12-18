package com.tanos.inami.data.discord

import com.tanos.inami.model.DiscordAccount
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class DiscordHttpException(
    val code: Int,
    val error: String?,
    val description: String?,
) : IOException("Discord answered HTTP $code${error?.let { " ($it)" }.orEmpty()}") {
    /** The token or grant itself is gone, as opposed to Discord being unreachable for a moment. */
    val rejectsCredentials: Boolean get() = code == 401 || error == "invalid_grant" || error == "invalid_client"
}

internal class DiscordApi(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exchangeCode(code: String, verifier: String, nowMs: Long): DiscordTokens = tokens(
        FormBody.Builder()
            .add("client_id", DiscordConfig.APPLICATION_ID)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", DiscordConfig.REDIRECT_URI)
            .add("code_verifier", verifier)
            .build(),
        nowMs,
        previousRefresh = null,
    )

    suspend fun refresh(refreshToken: String, nowMs: Long): DiscordTokens = tokens(
        FormBody.Builder()
            .add("client_id", DiscordConfig.APPLICATION_ID)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build(),
        nowMs,
        previousRefresh = refreshToken,
    )

    suspend fun revoke(token: String, hint: String) {
        val body = FormBody.Builder()
            .add("client_id", DiscordConfig.APPLICATION_ID)
            .add("token", token)
            .add("token_type_hint", hint)
            .build()
        send(request("/oauth2/token/revoke").post(body).build())
    }

    /**
     * The presence scopes carry no `identify`, so `/users/@me` may refuse; the OpenID token still names the user,
     * and the gateway's READY fills in the rest later.
     */
    suspend fun account(tokens: DiscordTokens): DiscordAccount {
        val user = try {
            json.parseToJsonElement(send(authorized("/users/@me", tokens.access).get().build())).jsonObject
        } catch (refused: DiscordHttpException) {
            if (refused.code != 401 && refused.code != 403) throw refused
            null
        }
        return user?.let(::accountOf) ?: tokens.idToken?.let(::accountFromIdToken) ?: DiscordAccount("", "", null, null)
    }

    private fun accountFromIdToken(idToken: String): DiscordAccount? {
        val payload = idToken.split('.').getOrNull(1) ?: return null
        val claims = runCatching {
            json.parseToJsonElement(String(java.util.Base64.getUrlDecoder().decode(payload.trimEnd('=')))).jsonObject
        }.getOrNull() ?: return null
        val id = claims.string("sub") ?: return null
        return DiscordAccount(
            id = id,
            username = claims.string("preferred_username") ?: claims.string("username").orEmpty(),
            displayName = claims.string("nickname") ?: claims.string("global_name"),
            avatarUrl = claims.string("picture") ?: avatarUrl(id, null),
        )
    }

    /**
     * Hands web image addresses to Discord, which copies them to its own media proxy and answers with the asset
     * paths an activity may name. Addresses Discord refuses are simply missing from the result.
     */
    suspend fun externalAssets(accessToken: String, urls: List<String>): Map<String, String> {
        if (urls.isEmpty()) return emptyMap()
        val payload = buildJsonObject { put("urls", JsonArray(urls.map(::JsonPrimitive))) }.toString()
        val body = payload.toRequestBody(JSON_MEDIA)
        val reply = send(authorized("/applications/${DiscordConfig.APPLICATION_ID}/external-assets", accessToken).post(body).build())
        val items = json.parseToJsonElement(reply).jsonArray
        return buildMap {
            items.forEachIndexed { index, element ->
                val item = element as? JsonObject ?: return@forEachIndexed
                val path = item.string("external_asset_path") ?: return@forEachIndexed
                val source = item.string("url") ?: urls.getOrNull(index) ?: return@forEachIndexed
                put(source, "mp:$path")
            }
        }
    }

    private suspend fun tokens(body: FormBody, nowMs: Long, previousRefresh: String?): DiscordTokens {
        val reply = json.parseToJsonElement(send(request("/oauth2/token").post(body).build())).jsonObject
        val access = reply.string("access_token") ?: throw IOException("Discord sent no access token")
        val expiresIn = reply["expires_in"]?.jsonPrimitive?.longOrNull ?: DEFAULT_LIFETIME_SEC
        return DiscordTokens(
            access = access,
            refresh = reply.string("refresh_token") ?: previousRefresh,
            expiresAtMs = nowMs + expiresIn * 1_000L,
            idToken = reply.string("id_token"),
        )
    }

    private fun request(path: String): Request.Builder =
        Request.Builder().url(DiscordConfig.API + path).header("User-Agent", DiscordConfig.USER_AGENT)

    private fun authorized(path: String, token: String): Request.Builder =
        request(path).header("Authorization", "Bearer $token")

    private suspend fun send(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val outcome = runCatching { response.use(::read) }
                if (continuation.isActive) outcome.fold(continuation::resume, continuation::resumeWithException)
            }
        })
    }

    private fun read(response: Response): String {
        val text = response.body?.string().orEmpty()
        if (response.isSuccessful) return text
        val error = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        throw DiscordHttpException(
            code = response.code,
            error = error?.string("error") ?: error?.get("code")?.jsonPrimitive?.contentOrNull,
            description = error?.string("error_description") ?: error?.string("message"),
        )
    }

    companion object {
        /** A Discord user object, as `/users/@me` and the gateway's READY send it. */
        fun accountOf(user: JsonObject): DiscordAccount? {
            val id = user.string("id") ?: return null
            return DiscordAccount(
                id = id,
                username = user.string("username").orEmpty(),
                displayName = user.string("global_name"),
                avatarUrl = avatarUrl(id, user.string("avatar")),
            )
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

        private val JSON_MEDIA = "application/json".toMediaType()
        private const val DEFAULT_LIFETIME_SEC = 604_800L

        fun avatarUrl(userId: String, avatarHash: String?): String {
            if (avatarHash != null) {
                val format = if (avatarHash.startsWith("a_")) "gif" else "png"
                return "https://cdn.discordapp.com/avatars/$userId/$avatarHash.$format?size=160"
            }
            val index = ((userId.toLongOrNull() ?: 0L) ushr 22) % 6
            return "https://cdn.discordapp.com/embed/avatars/$index.png"
        }
    }
}
