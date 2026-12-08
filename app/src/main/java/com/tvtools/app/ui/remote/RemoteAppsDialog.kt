package com.tvtools.app.ui.remote

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.RemoteApp
import com.tvtools.app.data.prettifyPackageLabel
import java.util.Locale

private fun cachedIcon(path: String?): ImageBitmap? =
    path?.takeIf { it.isNotBlank() }
        ?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() }

/** One 56 dp app tile: cached icon when available, otherwise a letter tile. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RemoteAppTile(
    app: RemoteApp,
    iconPath: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(iconPath) { cachedIcon(iconPath) }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f)),
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.rc_remove_app),
            )
            .semantics { contentDescription = app.label },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.size(34.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                app.label.take(1).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Trailing add tile; always visible so the picker is one tap away. */
@Composable
internal fun RemoteAppAddTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.rc_add_tv_app)
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(26.dp),
        )
    }
}

/** Searchable picker over `pm list packages -f -3` results. */
@Composable
internal fun RemoteAppsPickerDialog(
    apps: List<Pair<String, String>>,
    iconPaths: Map<String, String>,
    loading: Boolean,
    error: String?,
    onAdd: (pkg: String, label: String, apkPath: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, apps) {
        val needle = query.trim()
        if (needle.isBlank()) apps
        else apps.filter { (pkg, _) ->
            pkg.contains(needle, ignoreCase = true) ||
                prettifyPackageLabel(pkg).contains(needle, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rc_picker_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.rc_search_apps)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.rc_apps_loading))
                    }
                    error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                    filtered.isEmpty() -> Text(stringResource(R.string.rc_apps_empty))
                    else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { it.first }) { (pkg, apkPath) ->
                            val label = prettifyPackageLabel(pkg)
                            val bitmap = remember(iconPaths[pkg]) { cachedIcon(iconPaths[pkg]) }
                            ListItem(
                                headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(pkg, style = MaterialTheme.typography.bodySmall) },
                                leadingContent = {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp).clip(CircleShape),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(label.take(1).uppercase(Locale.ROOT))
                                        }
                                    }
                                },
                                modifier = Modifier.clickable { onAdd(pkg, label, apkPath) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** Long-press confirmation for removing one shortcut from this TV. */
@Composable
internal fun RemoteAppRemoveDialog(
    app: RemoteApp,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rc_remove_app)) },
        text = { Text(stringResource(R.string.rc_remove_app_confirm, app.label)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.rc_remove)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Horizontal, scrollable strip of shortcut tiles plus the add tile. */
@Composable
internal fun RemoteAppsStrip(
    apps: List<RemoteApp>,
    iconPath: (String) -> String?,
    onLaunch: (String) -> Unit,
    onRemove: (RemoteApp) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        items(apps, key = { it.packageName }) { app ->
            RemoteAppTile(
                app = app,
                iconPath = iconPath(app.packageName),
                onClick = { onLaunch(app.packageName) },
                onLongClick = { onRemove(app) },
            )
        }
        item(key = "add") {
            RemoteAppAddTile(onClick = onAdd)
        }
    }
}
