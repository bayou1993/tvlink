package com.tvtools.app.data

/** A versioned snapshot of remote controls that contains only portable layout preferences. */
object RemoteLayoutAttachment {
    const val FILE_NAME = "remote-layout.json"

    private val idPattern = Regex("[a-z0-9_]{1,32}")

    fun encode(layout: RemoteLayout): String {
        val hiddenSections = RemoteLayout.sections.map { it.first }
            .filter { it in layout.hidden && idPattern.matches(it) }
        val quickKeys = layout.quickOrder.asSequence()
            .filter { idPattern.matches(it) && QuickKeys.byId(it) != null }
            .distinct()
            .toList()

        return buildString {
            appendLine("{")
            appendLine("  \"schema\": 1,")
            appendLine("  \"columns\": ${layout.columns.coerceIn(1, 3)},")
            appendLine("  \"dpadSizeDp\": ${layout.dpadSize.coerceIn(200, 340)},")
            appendLine("  \"oneHanded\": ${layout.oneHanded},")
            appendLine("  \"expressive\": ${layout.expressive},")
            appendLine("  \"navigationKeyHeightDp\": ${layout.navigationKeyHeight.coerceIn(48, 72)},")
            appendLine("  \"navigationKeySpacingDp\": ${layout.navigationKeySpacing.coerceIn(4, 16)},")
            appendLine("  \"hiddenSections\": ${jsonIds(hiddenSections)},")
            appendLine("  \"quickKeyOrder\": ${jsonIds(quickKeys)}")
            appendLine("}")
        }
    }

    private fun jsonIds(ids: List<String>): String =
        ids.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
}
