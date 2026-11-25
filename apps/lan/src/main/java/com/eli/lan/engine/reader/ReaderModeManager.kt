package com.eli.lan.engine.reader

import android.webkit.WebView
import org.json.JSONObject

data class ReaderArticle(
    val title: String,
    val byline: String?,
    val content: String,
    val textContent: String,
    val siteName: String?
)

class ReaderModeManager {

    companion object {
        val EXTRACTION_SCRIPT = """
            (function() {
                try {
                    // Try to find article container
                    var article = document.querySelector('article') || 
                                  document.querySelector('[role="main"]') || 
                                  document.querySelector('.post-content') ||
                                  document.querySelector('.article-content') ||
                                  document.querySelector('#content') ||
                                  document.body;

                    var title = document.title;
                    var h1 = document.querySelector('h1');
                    if (h1 && h1.innerText) {
                        title = h1.innerText.trim();
                    }

                    var author = '';
                    var authorEl = document.querySelector('[rel="author"], .byline, .author, .entry-author');
                    if (authorEl) {
                        author = authorEl.innerText.trim();
                    }

                    // Clone to avoid modifying the active DOM
                    var clone = article.cloneNode(true);

                    // Remove scripts, styles, forms, iframes, nav, footer, aside, ads
                    var toRemove = clone.querySelectorAll('script, style, iframe, form, nav, footer, aside, .ad, .advertisement, [id^="ad-"], [class*="share-"], .comments');
                    toRemove.forEach(function(el) { el.remove(); });

                    return JSON.stringify({
                        title: title,
                        byline: author,
                        content: clone.innerHTML,
                        textContent: clone.innerText.substring(0, 1000)
                    });
                } catch(e) {
                    return JSON.stringify({ error: e.toString() });
                }
            })();
        """.trimIndent()
    }

    fun extractArticle(webView: WebView, onResult: (ReaderArticle?) -> Unit) {
        webView.evaluateJavascript(EXTRACTION_SCRIPT) { resultJson ->
            try {
                if (resultJson == null || resultJson == "null" || resultJson == "\"\"") {
                    onResult(null)
                    return@evaluateJavascript
                }

                // Strip quotes if evaluateJavascript returned a JSON string
                val raw = if (resultJson.startsWith("\"") && resultJson.endsWith("\"")) {
                    val unescaped = JSONObject("{ \"v\": $resultJson }").getString("v")
                    unescaped
                } else {
                    resultJson
                }

                val json = JSONObject(raw)
                if (json.has("error")) {
                    onResult(null)
                    return@evaluateJavascript
                }

                val title = json.optString("title", "")
                val byline = json.optString("byline").takeIf { it.isNotBlank() }
                val content = json.optString("content", "")
                val textContent = json.optString("textContent", "")

                if (content.length < 200) {
                    // Too short to be an article
                    onResult(null)
                } else {
                    onResult(ReaderArticle(title, byline, content, textContent, webView.url))
                }
            } catch (e: Exception) {
                e.printStackTrace()
                onResult(null)
            }
        }
    }

    fun generateReaderHtml(
        article: ReaderArticle,
        theme: String = "Sepia", // "Light", "Sepia", "Dark", "Black"
        fontSize: Int = 18
    ): String {
        val (bgColor, textColor, linkColor, cardBg) = when (theme.lowercase()) {
            "light" -> listOf("#FAFAFA", "#202124", "#1A73E8", "#FFFFFF")
            "dark" -> listOf("#1F1F1F", "#E3E3E3", "#8AB4F8", "#2D2D2D")
            "black" -> listOf("#000000", "#E0E0E0", "#90CAF9", "#121212")
            else -> listOf("#F4ECD8", "#382D20", "#8C5824", "#EFE5CE") // Sepia default
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0">
                <meta charset="utf-8">
                <title>${article.title}</title>
                <style>
                    body {
                        background-color: $bgColor;
                        color: $textColor;
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
                        font-size: ${fontSize}px;
                        line-height: 1.65;
                        padding: 24px 20px 80px 20px;
                        margin: 0 auto;
                        max-width: 680px;
                    }
                    h1 {
                        font-size: 1.6em;
                        line-height: 1.3;
                        margin-bottom: 8px;
                    }
                    .byline {
                        font-size: 0.85em;
                        opacity: 0.7;
                        margin-bottom: 24px;
                        border-bottom: 1px solid rgba(128,128,128,0.2);
                        padding-bottom: 12px;
                    }
                    a {
                        color: $linkColor;
                        text-decoration: underline;
                    }
                    img {
                        max-width: 100%;
                        height: auto;
                        border-radius: 8px;
                        margin: 16px 0;
                        background-color: $cardBg;
                    }
                    blockquote {
                        border-left: 4px solid $linkColor;
                        margin: 16px 0;
                        padding-left: 16px;
                        font-style: italic;
                    }
                    pre, code {
                        background-color: $cardBg;
                        border-radius: 4px;
                        padding: 2px 6px;
                        font-size: 0.9em;
                        overflow-x: auto;
                    }
                </style>
            </head>
            <body>
                <h1>${article.title}</h1>
                ${if (!article.byline.isNullOrBlank()) "<div class='byline'>By ${article.byline}</div>" else ""}
                <div class="article-body">
                    ${article.content}
                </div>
            </body>
            </html>
        """.trimIndent()
    }
}
