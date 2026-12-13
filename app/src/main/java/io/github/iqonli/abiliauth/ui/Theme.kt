// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun AuthTheme(content: @Composable ()->Unit) {
    val colors=if(isSystemInDarkTheme()) darkColors(primary=Color(0xFF90CAF9),secondary=Color(0xFF64B5F6))
        else lightColors(primary=Color(0xFF1976D2),primaryVariant=Color(0xFF0D47A1),secondary=Color(0xFF1976D2))
    MaterialTheme(colors=colors,content=content)
}
