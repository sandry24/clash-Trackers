package com.killersparrow1.clashtrackers.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A tab another part of the app (a widget tap) asked to open; the main screen goes there and clears it. */
object NavRequest {
    var page by mutableStateOf<String?>(null)
}
