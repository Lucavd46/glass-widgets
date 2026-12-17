package com.glass.widgets.core.util

import kotlinx.serialization.json.Json

/** Instance JSON partagée, tolérante aux évolutions de schéma. */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
    explicitNulls = false
}
