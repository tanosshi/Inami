package com.tanos.inami.remote.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class RemoteProtocolCompatibility { Compatible, ClientTooOld, HostTooOld }

class RemoteProtocolException(val code: RemoteErrorCode) : IllegalArgumentException(code.name)

object RemoteProtocol {
    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        // Unknown enum values use a declared safe default, never an implicit permission grant.
        coerceInputValues = true
    }

    fun compatibility(hostVersion: Int): RemoteProtocolCompatibility = when {
        hostVersion > INAMI_REMOTE_PROTOCOL_VERSION -> RemoteProtocolCompatibility.ClientTooOld
        hostVersion < INAMI_REMOTE_PROTOCOL_VERSION -> RemoteProtocolCompatibility.HostTooOld
        else -> RemoteProtocolCompatibility.Compatible
    }

    /** Inspect protocol before trying to interpret its version-specific fields. */
    fun decodeBootstrap(value: String): RemoteBootstrap {
        val element = json.parseToJsonElement(value)
        val version = element.jsonObject["protocolVersion"]?.jsonPrimitive?.intOrNull
            ?: throw RemoteProtocolException(RemoteErrorCode.PROTOCOL_UNSUPPORTED)
        if (compatibility(version) != RemoteProtocolCompatibility.Compatible) {
            throw RemoteProtocolException(RemoteErrorCode.PROTOCOL_UNSUPPORTED)
        }
        return json.decodeFromJsonElement(RemoteBootstrap.serializer(), element)
    }
}
