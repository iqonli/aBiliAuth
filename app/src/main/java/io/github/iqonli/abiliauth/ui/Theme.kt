// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AuthTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColors(
        primary = Color(0xFF90CAF9), primaryVariant = Color(0xFF1976D2),
        secondary = Color(0xFF90CAF9), onPrimary = Color.Black, onSecondary = Color.Black
    ) else lightColors(
        primary = Color(0xFF1976D2), primaryVariant = Color(0xFF1976D2),
        secondary = Color(0xFF1976D2), onPrimary = Color.White, onSecondary = Color.White,
        background = Color(0xFFFAFAFA)
    )
    // Compose Material 2 defaults: Roboto typography, 4dp corners, standard controls.
    MaterialTheme(colors = colors, typography = Typography(), shapes = Shapes(), content = content)
}
