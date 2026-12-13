// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Fixed chrome and a bounded, clipped body; no baseline-dependent dialog measurement. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(24.dp)
                .pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .pointerInput(Unit) { detectTapGestures { /* Consume taps on empty dialog space. */ } },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colors.surface,
                contentColor = MaterialTheme.colors.onSurface,
                elevation = 24.dp
            ) {
                Column {
                    title?.let { heading ->
                        Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
                            ProvideTextStyle(MaterialTheme.typography.h6) { heading() }
                        }
                    }
                    text?.let { body ->
                        Box(Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp)) {
                            ProvideTextStyle(MaterialTheme.typography.body1) { body() }
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
    }
}
