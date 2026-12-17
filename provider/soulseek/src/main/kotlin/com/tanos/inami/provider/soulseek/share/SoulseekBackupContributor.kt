package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.data.BackupContributor
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.provider.soulseek.chat.BackupMessage
import com.tanos.inami.provider.soulseek.chat.SoulseekChatStore
import javax.inject.Inject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal class SoulseekBackupContributor @Inject constructor(
    private val settings: SoulseekShareSettings,
    private val chat: SoulseekChatStore,
) : BackupContributor {
    override val id: String = "soulseek"
    override val group: BackupSettingsGroup = BackupSettingsGroup.SERVICES

    override suspend fun export(): JsonElement {
        val config = settings.config.value
        return buildJsonObject {
            put("sharingEnabled", config.sharingEnabled)
            put("shareDownloads", config.shareDownloads)
            put("uploadSlots", config.uploadSlots)
            put("uploadSpeedKbps", config.uploadSpeedKbps)
            put("uploadOnMobileData", config.uploadOnMobileData)
            put("stayOnlineInBackground", config.stayOnlineInBackground)
            put("blockBots", config.blockBots)
            put("limitRepeats", config.limitRepeats)
            put("replayCacheMb", config.replayCacheMb)
            put("wishlist", strings(config.wishlist))
            put("joinedRooms", strings(config.joinedRooms))
            put("blockedUsers", strings(config.blockedUsers))
            put("excludedFiles", strings(config.excludedFiles))
            put("includedFiles", strings(config.includedFiles))
            put(
                "messages",
                buildJsonArray {
                    chat.exportAll().forEach { message ->
                        add(
                            buildJsonObject {
                                put("account", message.account)
                                put("peer", message.peer)
                                put("timestamp", message.timestamp)
                                put("text", message.text)
                                put("outgoing", message.outgoing)
                            },
                        )
                    }
                },
            )
        }
    }

    override suspend fun restore(data: JsonElement) {
        val json = data as? JsonObject ?: return
        fun bool(key: String) = json[key]?.jsonPrimitive?.booleanOrNull
        fun int(key: String) = json[key]?.jsonPrimitive?.intOrNull
        fun list(key: String) = (json[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }
        settings.update { config ->
            config.copy(
                sharingEnabled = bool("sharingEnabled") ?: config.sharingEnabled,
                shareDownloads = bool("shareDownloads") ?: config.shareDownloads,
                uploadSlots = int("uploadSlots") ?: config.uploadSlots,
                uploadSpeedKbps = int("uploadSpeedKbps") ?: config.uploadSpeedKbps,
                uploadOnMobileData = bool("uploadOnMobileData") ?: config.uploadOnMobileData,
                stayOnlineInBackground = bool("stayOnlineInBackground") ?: config.stayOnlineInBackground,
                blockBots = bool("blockBots") ?: config.blockBots,
                limitRepeats = bool("limitRepeats") ?: config.limitRepeats,
                replayCacheMb = int("replayCacheMb") ?: config.replayCacheMb,
                wishlist = list("wishlist")?.let { (config.wishlist + it).distinct().take(SoulseekShareConfig.MAX_WISHES) }
                    ?: config.wishlist,
                joinedRooms = list("joinedRooms")?.let { (config.joinedRooms + it).distinct() } ?: config.joinedRooms,
                blockedUsers = config.blockedUsers + list("blockedUsers").orEmpty(),
                excludedFiles = config.excludedFiles + list("excludedFiles").orEmpty(),
                includedFiles = config.includedFiles + list("includedFiles").orEmpty(),
            )
        }
        val messages = (json["messages"] as? JsonArray)?.mapNotNull { element ->
            val item = element.jsonObject
            BackupMessage(
                account = item["account"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                peer = item["peer"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                timestamp = item["timestamp"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                text = item["text"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                outgoing = item["outgoing"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }.orEmpty()
        chat.importAll(messages)
    }

    private fun strings(values: Collection<String>) = JsonArray(values.map(::JsonPrimitive))
}
