package com.baskettv23.mambadown.core

import androidx.compose.runtime.mutableStateOf

object I18n {
    val lang = mutableStateOf("es")
}

/** Texto según el idioma elegido en Ajustes. */
fun tr(es: String, en: String): String = if (I18n.lang.value == "en") en else es
