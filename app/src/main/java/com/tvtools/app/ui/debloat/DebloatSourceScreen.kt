@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.debloat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.DebloatProfile
import com.tvtools.app.data.DebloatSource
import com.tvtools.app.data.DebloatSource.normalizeBaseUrl
import com.tvtools.app.data.DebloatSourceConfig
import kotlinx.coroutines.launch

/** Choose the bundled CleanYourTV catalog or an HTTPS raw folder with an index.json. */
@Composable
fun DebloatSourceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val openLink = rememberOpenLink(snackbar)
    var config by remember { mutableStateOf(DebloatSourceConfig(null, DebloatSource.BUNDLED_LABEL)) }
    var input by remember { mutableStateOf("") }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<List<DebloatProfile>>(emptyList()) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var usedCache by remember { mutableStateOf(false) }

    suspend fun refresh() {
        val current = DebloatSource.load(context)
        config = current
        input = current.baseUrl.orEmpty()
        val loaded = DebloatSource.loadIndexWithCache(context, current)
        preview = loaded.index?.devices.orEmpty()
        previewError = loaded.error
        usedCache = loaded.usedCache
    }

    fun applySource(raw: String?) {
        val normalized = if (raw.isNullOrBlank()) null else normalizeBaseUrl(raw)
        if (!raw.isNullOrBlank() && normalized == null) {
            inlineError = context.getString(R.string.debloat_source_invalid_url)
            return
        }
        inlineError = null
        scope.launch {
            DebloatSource.saveBaseUrl(context, normalized)
            DebloatSource.sourceChanges.tryEmit(Unit)
            refresh()
            snackbar.showSnackbar(
                context.getString(
                    if (normalized == null) R.string.debloat_source_reset_done
                    else R.string.debloat_source_saved,
                ),
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.debloat_source_title),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SourceHero(config.label)
                SourceAbout(openLink)
                SourceChangeCard(
                    input = input,
                    error = inlineError,
                    onInput = { input = it; inlineError = null },
                    onApply = { applySource(input) },
                    onReset = { applySource(null) },
                )
                SourceHelpRow(openLink)
                SourcePreview(config.label, preview, previewError, usedCache)
                SourceCurrentUrl(config.baseUrl ?: DebloatSource.BUNDLED_SOURCE_URL, openLink)
            }
        }
    }
}

@Composable
private fun SourceHero(label: String) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = colors.primaryContainer) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(shape = CircleShape, color = colors.surface, contentColor = colors.primary) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                Text(
                    stringResource(R.string.debloat_source_stars),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onPrimaryContainer,
                )
            }
            Text(
                stringResource(R.string.debloat_source_hero_title, label),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onPrimaryContainer,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.debloat_source_hero_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun SourceAbout(openLink: (String) -> Unit) {
    SourceCard {
        Text(stringResource(R.string.debloat_source_about), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { openLink(DebloatSource.BUNDLED_SOURCE_URL) },
            modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.debloat_source_project_link))
        }
    }
}

@Composable
private fun SourceChangeCard(
    input: String,
    error: String?,
    onInput: (String) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
) {
    SourceCard {
        Text(
            stringResource(R.string.debloat_source_change_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            label = { Text(stringResource(R.string.debloat_source_url_label)) },
            placeholder = { Text(stringResource(R.string.debloat_source_url_hint)) },
            supportingText = if (error != null) { { Text(error) } } else null,
            isError = error != null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onApply,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.debloat_source_apply))
        }
        TextButton(
            onClick = onReset,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.debloat_source_reset))
        }
    }
}

@Composable
private fun SourceHelpRow(openLink: (String) -> Unit) {
    Surface(
        onClick = { openLink(DebloatSource.HELP_URL) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.debloat_source_help_title),
                    style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.debloat_source_help_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SourcePreview(
    label: String,
    profiles: List<DebloatProfile>,
    error: String?,
    usedCache: Boolean,
) {
    SourceCard {
        Text(
            stringResource(R.string.debloat_source_preview_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.debloat_source_preview_count, profiles.size, label),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (usedCache) {
            Text(stringResource(R.string.debloat_source_cache_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (error != null) {
            Text(stringResource(R.string.debloat_source_preview_error, error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
        if (profiles.isEmpty()) {
            Text(stringResource(R.string.debloat_source_preview_empty),
                style = MaterialTheme.typography.bodySmall)
        } else {
            profiles.take(5).forEach { profile ->
                Text(profile.tv, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SourceCurrentUrl(url: String, openLink: (String) -> Unit) {
    SourceCard {
        Text(stringResource(R.string.debloat_source_current_url),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Public, contentDescription = null,
                modifier = Modifier.size(18.dp))
            Text(url, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { openLink(url) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.open))
            }
        }
    }
}

@Composable
private fun SourceCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun rememberOpenLink(snackbar: SnackbarHostState): (String) -> Unit {
    val handler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val error = stringResource(R.string.debloat_link_error)
    return remember(handler, scope, snackbar, error) {
        { url: String ->
            try {
                handler.openUri(url)
            } catch (_: IllegalArgumentException) {
                scope.launch { snackbar.showSnackbar(error) }
            }
        }
    }
}
