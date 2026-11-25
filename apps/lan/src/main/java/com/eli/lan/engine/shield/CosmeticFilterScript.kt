package com.eli.lan.engine.shield

object CosmeticFilterScript {

    val SCRIPT: String = """
        (function() {
            try {
                // 1. Enforce Global Privacy Control & Do Not Track
                if (!window.__lanPrivacySet) {
                    window.__lanPrivacySet = true;
                    try {
                        Object.defineProperty(navigator, 'globalPrivacyControl', { value: true, writable: false });
                        Object.defineProperty(navigator, 'doNotTrack', { value: '1', writable: false });
                    } catch(e) {}
                }

                // 2. Cosmetic Filter CSS
                if (!window.__lanCosmeticLoaded) {
                    window.__lanCosmeticLoaded = true;

                    var css = `
                        .ad-container, .ad-wrapper, .ad-banner, .adsbygoogle,
                        div[id^="google_ads_"], div[id^="div-gpt-ad"],
                        .taboola-placeholder, .OUTBRAIN, #taboola-below-article-thumbnails,
                        .advertisement, [data-ad-unit], [data-ad-slot],
                        .native-ad, .sponsored-post, [aria-label="advertisement"] {
                            display: none !important;
                            visibility: hidden !important;
                            height: 0 !important;
                            min-height: 0 !important;
                            opacity: 0 !important;
                            pointer-events: none !important;
                        }
                    `;

                    var style = document.createElement('style');
                    style.id = '__lan_cosmetic_style';
                    style.type = 'text/css';
                    style.appendChild(document.createTextNode(css));
                    (document.head || document.documentElement).appendChild(style);
                }
            } catch(e) {}
        })();
    """.trimIndent()
}
