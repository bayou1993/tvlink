package com.tvtools.app.service

import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Mode A：:8080 网页传包。
 * GET / → 深色文件列表页（自动刷新）；GET /f/<name> → 下载（APK 走 attachment）。
 * 无 Root、无密码，电视浏览器输入地址即可。
 */
class HttpShareServer(private val dir: File, port: Int) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        return when {
            uri == "/" || uri.isEmpty() || uri == "/index.html" -> indexResponse()
            uri.startsWith("/f/") -> fileResponse(uri.removePrefix("/f/"))
            uri.startsWith("/api/count") -> countResponse()
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain; charset=utf-8", "404")
        }
    }

    private fun indexResponse(): Response {
        val files = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        val rows = files.joinToString("") { f ->
            val enc = URLEncoder.encode(f.name, "UTF-8")
            val esc = escapeHtml(f.name)
            "<a class=\"f\" href=\"/f/$enc\"><span class=\"n\">$esc</span>" +
                "<span class=\"s\">${humanSize(f.length())}</span></a>"
        }
        val html = """
            <!doctype html><html lang="zh"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>TVLink 传包</title>
            <style>
              :root{color-scheme:dark}
              body{margin:0;font-family:system-ui,-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;
                   background:#0b1020;color:#e2e8f0;min-height:100vh}
              .wrap{max-width:720px;margin:0 auto;padding:24px 16px 40px}
              h1{font-size:18px;margin:0 0 4px}
              .sub{font-size:12px;color:#94a3b8;margin-bottom:18px}
              .f{display:flex;justify-content:space-between;align-items:center;gap:12px;
                 padding:12px 14px;margin-bottom:8px;border-radius:14px;text-decoration:none;
                 background:rgba(148,163,184,.08);border:1px solid rgba(148,163,184,.18);color:#e2e8f0}
              .f:active{background:rgba(56,189,248,.16)}
              .n{font-size:14px;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
              .s{font-size:11px;color:#94a3b8;flex-shrink:0}
              .empty{padding:28px 0;text-align:center;color:#64748b;font-size:13px}
              .count{font-size:11px;color:#64748b;margin-top:14px;text-align:center}
            </style></head><body><div class="wrap">
            <h1>TVLink 局域网传包</h1>
            <div class="sub">手机 TVLink 推送的 APK 都在这里 · 点一下即下载</div>
            ${if (files.isEmpty()) "<div class=\"empty\">还没有共享文件<br>去 TVLink「应用推送」页推送一个 APK</div>" else rows}
            <div class="count">${files.size} 个文件</div>
            </div></body></html>
        """.trimIndent()
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
    }

    private fun fileResponse(encodedName: String): Response {
        val name = runCatching { URLDecoder.decode(encodedName, "UTF-8") }.getOrDefault(encodedName)
        val f = File(dir, name)
        if (!f.isFile) return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "404")
        val mime = mimeFor(f.name)
        val resp = newFixedLengthResponse(Response.Status.OK, mime, f.inputStream(), f.length())
        resp.addHeader("Content-Disposition", "attachment; filename=\"${f.name.replace("\"", "")}\"")
        return resp
    }

    private fun countResponse(): Response {
        val n = dir.listFiles()?.size ?: 0
        return newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "$n")
    }

    private fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "txt" -> "text/plain; charset=utf-8"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private fun humanSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 * 1024 -> "%.1f GB".format(bytes / 1073741824.0)
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1048576.0)
        else -> "${bytes / 1024} KB"
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}