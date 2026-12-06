package io.github.xheisenbugx.grandmentor.core

import kotlinx.serialization.Serializable

/** `/api/bots` item (gm-bots BotProfile). Text fields are already in the request language. */
@Serializable
data class Bot(
    val id: String = "",
    val name: String = "",
    val elo: Int = 0,
    val avatar: String = "",
    val style: String = "",
    val description: String = "",
    val greeting: String = "",
    val category: String = "",
)
