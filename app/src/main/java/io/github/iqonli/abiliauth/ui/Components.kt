// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.subtitle2, color = MaterialTheme.colors.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp))
}

@Composable
internal fun ActionRow(title: String, subtitle: String = "", icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = MaterialTheme.colors.onSurface.copy(alpha = if (enabled) .6f else .38f)); Spacer(Modifier.width(32.dp)) }
        Column {
            Text(title, style = MaterialTheme.typography.body1, color = MaterialTheme.colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onSurface.copy(alpha = .6f))
        }
    }
}

@Composable
internal fun FloatingSnackbarHost(hostState: SnackbarHostState) {
    SnackbarHost(
        hostState = hostState,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(12.dp),
            elevation = 8.dp,
            backgroundColor = MaterialTheme.colors.surface,
            contentColor = MaterialTheme.colors.onSurface
        )
    }
}


@Composable
internal fun DialogScrollColumn(
    maxHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .imePadding()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}
