package com.tanos.inami.data.discord

import com.tanos.inami.common.InamiConstants

internal object DiscordConfig {
    /** Same application as Inami for desktop; the redirect below is registered on it. */
    const val APPLICATION_ID = "1582198388365983876"
    const val REDIRECT_URI = "discord-$APPLICATION_ID:/authorize/callback"
    /** Exactly the Social SDK's default presence scopes; adding `identify` got the request rejected as an invalid scope. */
    const val SCOPES = "openid sdk.social_layer_presence"
    const val AUTHORIZE_URL = "https://discord.com/oauth2/authorize"
    const val API = "https://discord.com/api/v10"
    const val GATEWAY_URL = "wss://gateway.discord.gg/?v=10&encoding=json"
    const val USER_AGENT = "Inami/${InamiConstants.APP_VERSION}"
}
