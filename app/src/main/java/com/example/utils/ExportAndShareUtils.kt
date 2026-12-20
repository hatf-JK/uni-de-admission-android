package com.example.utils

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.Html
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.CitationItem
import java.util.Collections

object ExportAndShareUtils {
    // Keep active print WebViews referenced until PrintManager adapter creation completes
    private val activePrintViews: MutableSet<WebView> = Collections.synchronizedSet(mutableSetOf())

    fun markdownToPlainText(md: String): String {
        return md
            .replace(Regex("""\[([^\]]+)\]\(([^)]+)\)"""), "$1 ($2)")
            .replace(Regex("""^#{1,6}\s+""", RegexOption.MULTILINE), "")
            .replace(Regex("""\*\*([^*]+)\*\*"""), "$1")
            .replace(Regex("""\*([^*]+)\*"""), "$1")
            .replace(Regex("""`([^`]+)`"""), "$1")
            .replace(Regex("""^>\s?""", RegexOption.MULTILINE), "")
            .replace(Regex("""^\|[\s:|-]+\|$""", RegexOption.MULTILINE), "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    fun copyToClipboard(context: Context, label: String, text: String): Boolean = try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (_: SecurityException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    fun shareText(context: Context, title: String, content: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Share / Export"))
        } catch (_: ActivityNotFoundException) {
            // No share target available on device
        } catch (_: RuntimeException) {
            // Best-effort share sheet invocation
        }
    }

    fun openSafeUrl(context: Context, url: String) {
        if (!url.startsWith("https://", ignoreCase = true)) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No browser available on device
        } catch (_: IllegalArgumentException) {
            // Malformed URI ignored
        }
    }

    /**
     * Generates a clean, XSS-safe A4 printable PDF via Android native PrintManager.
     * Escapes all HTML entities and disables JavaScript on the offscreen WebView.
     */
    fun exportAsPdf(
        context: Context,
        title: String,
        subtitle: String,
        markdownContent: String,
        citations: List<CitationItem> = emptyList(),
    ) {
        val escTitle = Html.escapeHtml(title)
        val escSubtitle = Html.escapeHtml(subtitle)
        val bodyHtml = markdownToSafeHtml(markdownContent)
        val citHtml = if (citations.isNotEmpty()) {
            val items = citations.joinToString("") { c ->
                "<li><strong>${Html.escapeHtml(c.title)}</strong> (${Html.escapeHtml(c.trustTier)}) — ${Html.escapeHtml(c.url)}</li>"
            }
            "<h3>Official Sources</h3><ul>$items</ul>"
        } else ""

        val fullHtml = """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: sans-serif; color: #0f172a; padding: 24px; line-height: 1.5; font-size: 11pt; }
                h1 { font-size: 18pt; color: #312e81; margin-bottom: 4px; }
                .sub { color: #475569; font-size: 9.5pt; margin-bottom: 16px; border-bottom: 1px solid #cbd5e1; padding-bottom: 8px; }
                h2, h3 { color: #1e293b; margin-top: 14px; margin-bottom: 6px; }
                table { width: 100%; border-collapse: collapse; margin: 12px 0; font-size: 8.5pt; }
                th, td { border: 1px solid #cbd5e1; padding: 5px 6px; text-align: left; }
                th { background: #eef2ff; font-weight: bold; }
                blockquote { border-left: 3px solid #6366f1; padding-left: 10px; color: #334155; margin: 8px 0; }
                code { background: #f1f5f9; padding: 1px 4px; border-radius: 3px; font-size: 9pt; }
              </style>
            </head>
            <body>
              <h1>$escTitle</h1>
              <div class="sub">$escSubtitle</div>
              $bodyHtml
              $citHtml
            </body>
            </html>
        """.trimIndent()

        try {
            val webView = WebView(context)
            activePrintViews.add(webView)
            webView.settings.javaScriptEnabled = false
            webView.settings.allowFileAccess = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    try {
                        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                        val safeName = title.replace(Regex("[^A-Za-z0-9_ -]"), "").take(36).ifBlank { "GermanUniAdvisor" }
                        val adapter = (view ?: webView).createPrintDocumentAdapter(safeName)
                        pm.print(safeName, adapter, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
                    } catch (_: RuntimeException) {
                        // Print service unavailable or Activity destroyed
                    } finally {
                        activePrintViews.remove(view ?: webView)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    activePrintViews.remove(view ?: webView)
                }
            }
            webView.loadDataWithBaseURL(null, fullHtml, "text/html", "UTF-8", null)
        } catch (_: RuntimeException) {
            // System WebView unavailable or updating on device
        }
    }

    private fun markdownToSafeHtml(md: String): String {
        val lines = md.lines()
        val out = StringBuilder()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) { i++; continue }
            if (line.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().startsWith("|") && lines[i + 1].contains("---")) {
                val headerCells = line.trim('|').split('|').map { formatInlineSafe(it.trim()) }
                out.append("<table><thead><tr>")
                headerCells.forEach { out.append("<th>$it</th>") }
                out.append("</tr></thead><tbody>")
                i += 2
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val cells = lines[i].trim().trim('|').split('|').map { formatInlineSafe(it.trim()) }
                    out.append("<tr>")
                    cells.forEach { out.append("<td>$it</td>") }
                    out.append("</tr>")
                    i++
                }
                out.append("</tbody></table>")
                continue
            }
            when {
                line.startsWith("### ") -> out.append("<h3>${formatInlineSafe(line.removePrefix("### "))}</h3>")
                line.startsWith("## ") -> out.append("<h2>${formatInlineSafe(line.removePrefix("## "))}</h2>")
                line.startsWith("# ") -> out.append("<h1>${formatInlineSafe(line.removePrefix("# "))}</h1>")
                line.startsWith("> ") -> out.append("<blockquote>${formatInlineSafe(line.removePrefix("> "))}</blockquote>")
                line.startsWith("- ") || line.startsWith("* ") -> {
                    out.append("<ul>")
                    while (i < lines.size && (lines[i].trim().startsWith("- ") || lines[i].trim().startsWith("* "))) {
                        out.append("<li>${formatInlineSafe(lines[i].trim().drop(2))}</li>")
                        i++
                    }
                    out.append("</ul>")
                    continue
                }
                else -> out.append("<p>${formatInlineSafe(line)}</p>")
            }
            i++
        }
        return out.toString()
    }

    private fun formatInlineSafe(raw: String): String {
        var s = Html.escapeHtml(raw)
        s = s.replace(Regex("""\[([^\]]+)\]\((https://[^)]+)\)""")) { m ->
            val label = m.groupValues[1]
            val url = m.groupValues[2]
            "<a href=\"$url\">$label</a>"
        }
        s = s.replace(Regex("""\*\*([^*]+)\*\*"""), "<strong>$1</strong>")
        s = s.replace(Regex("""`([^`]+)`"""), "<code>$1</code>")
        return s
    }
}
