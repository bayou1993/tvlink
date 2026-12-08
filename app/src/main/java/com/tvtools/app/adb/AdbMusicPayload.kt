package com.tvtools.app.adb

internal fun adbShellQuote(value: String): String {
    fun quote(text: String): String = "'${text.replace("'", "'\\''")}'"
    if (value.all { it.code in 32..126 }) return quote(value)
    // libadb 3.1.1 sizes OPEN buffers by UTF-16 length before writing UTF-8.
    val escapes = buildString {
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val number = byte.toInt() and 0xff
            if (number in 32..126 && number != '\\'.code) append(number.toChar())
            else append("\\0").append(number.toString(8).padStart(3, '0'))
        }
    }
    return "\"\$(printf '%b' ${quote(escapes)})\""
}

internal const val MUSIC_UPLOAD_READY = "TVTOOLS_MUSIC_READY"
internal const val MUSIC_UPLOAD_SAVED = "TVTOOLS_MUSIC_SAVED"

/** A raw exec stream has no stdin half-close. Read an exact byte count and reply before closing it. */
internal fun musicUploadCommand(directory: String, filename: String, token: String, bytes: Long, sha256: String): String {
    val extension = filename.substringAfterLast('.')
    val stem = filename.substringBeforeLast('.')
    val fallback = "$stem-${token.take(8)}.$extension"
    return listOf(
        "dir=${adbShellQuote(directory)}",
        "tmp=\"\$dir/.tvtools-$token.part\"",
        "name=${adbShellQuote(filename)}",
        "mkdir -p \"\$dir\" || exit 1",
        "saved() { printf '%s %s\\n' '$MUSIC_UPLOAD_SAVED' \"\$name\"; }",
        "same_file() { [ -f \"\$dir/\$name\" ] && " +
            "[ \"\$(stat -c %s \"\$dir/\$name\")\" = '$bytes' ] && " +
            "sum=\$(sha256sum < \"\$dir/\$name\") && [ \"\${sum%% *}\" = '$sha256' ]; }",
        "if [ -e \"\$dir/\$name\" ]; then if same_file; then saved; exit 0; fi; name=${adbShellQuote(fallback)}; fi",
        "if [ -e \"\$dir/\$name\" ]; then same_file || exit 1; saved; exit 0; fi",
        "trap 'rm -f \"\$tmp\"' EXIT",
        "printf '%s\\n' '$MUSIC_UPLOAD_READY'",
        "head -c $bytes > \"\$tmp\" || exit 1",
        "[ \"\$(stat -c %s \"\$tmp\")\" = '$bytes' ] || exit 1",
        "mv -n \"\$tmp\" \"\$dir/\$name\" && [ ! -e \"\$tmp\" ] || exit 1",
        "saved",
    ).joinToString("; ")
}
