package com.yilai.minios.sideload

/**
 * Runs at the top of every served HTML document, before any page script.
 *
 * WebView's `@JavascriptInterface` object is kept as `StuffNative` and `window.Stuff` is a plain JS
 * façade over it. Two reasons, both measured on device:
 *  - the bridge marshals a Kotlin `null` to JS `undefined`, so `storageGet` could never return the
 *    `null` the spec promises;
 *  - `domStorageEnabled = false` stops `localStorage` but `sessionStorage` still stores, so the
 *    getter has to throw the same TypeError localStorage does.
 */
internal object StuffSideloadBootstrap {

    /** Name of the injected Java bridge. Pages only ever see [FACADE_NAME]. */
    const val BRIDGE_NAME = "StuffNative"

    const val FACADE_NAME = "Stuff"

    val SCRIPT: String = """
        (function () {
          try {
            Object.defineProperty(window, "sessionStorage", {
              configurable: true,
              get: function () { throw new TypeError("sessionStorage is blocked"); }
            });
          } catch (e) {}
          function native() { return window.$BRIDGE_NAME; }
          window.$FACADE_NAME = {
            getTheme: function () { return native().getTheme(); },
            haptic: function () { return native().haptic(); },
            storageGet: function (key) {
              var value = native().storageGet(String(key));
              return value === undefined ? null : value;
            },
            storageSet: function (key, value) {
              return native().storageSet(String(key), String(value));
            },
            copyText: function (text) { return native().copyText(String(text)); },
            immerse: function (text) { return native().immerse(String(text)); },
            postCapsule: function (title, subtitle) {
              return native().postCapsule(String(title), String(subtitle));
            }
          };
        })();
    """.trimIndent()

    private val HEAD_OPEN = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
    private val HTML_OPEN = Regex("<html(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
    private val DOCTYPE = Regex("<!doctype[^>]*>", RegexOption.IGNORE_CASE)
    private val SCRIPT_OPEN = Regex("<script(\\s[^>]*)?>", RegexOption.IGNORE_CASE)

    private fun inlineScript(): String = "<script>$SCRIPT</script>"

    fun inject(html: String): String {
        val script = inlineScript()
        HEAD_OPEN.find(html)?.let { return html.insertAfter(it.range.last, script) }
        HTML_OPEN.find(html)?.let { return html.insertAfter(it.range.last, script) }
        SCRIPT_OPEN.find(html)?.let { m -> return html.insertBefore(m.range.first, script) }
        DOCTYPE.find(html)?.let { return html.insertAfter(it.range.last, script) }
        return script + html
    }

    /**
     * True when [html] is something a browser would run as a document. `text/html` is the only
     * type the host serves with the injection; `application/xhtml+xml` is not used by bundles.
     */
    fun servesHtml(mime: String): Boolean = mime == "text/html"

    private fun String.insertAfter(index: Int, text: String): String =
        substring(0, index + 1) + text + substring(index + 1)

    private fun String.insertBefore(index: Int, text: String): String =
        substring(0, index) + text + substring(index)
}
