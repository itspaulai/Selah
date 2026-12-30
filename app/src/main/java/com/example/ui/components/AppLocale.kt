package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Шторки и диалоги открываются в отдельном окне, где Compose берёт системный язык.
 * Значения снимаются снаружи и передаются внутрь, чтобы остался язык приложения.
 */
@Composable
fun appLocaleValues(): Array<ProvidedValue<*>> = arrayOf(
    LocalContext provides LocalContext.current,
    LocalConfiguration provides LocalConfiguration.current
)
