package com.tvtools.app.ui.tools

/** Folder browser used by the upload destination picker. */
data class FolderBrowserState(
    val path: String,
    val folders: List<String> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)
