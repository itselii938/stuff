package com.blooket.td2.bridge

object JsScripts {

    const val EARLY_SHIM_JS = """
    (function() {
        if (window.__td2_early_shim_injected) return;
        window.__td2_early_shim_injected = true;

        // Polyfill window.open to load in the current window (prevents blank popup freezes)
        try {
            window.open = function(url, target, features) {
                if (url && typeof url === 'string') {
                    window.location.href = url;
                }
                return window;
            };
        } catch(e) {}
    })();
    """

    const val STATE_POLLER_JS = """
    (function() {
        if (window.__td2_companion_injected) return;
        window.__td2_companion_injected = true;

        let lastDetectedMap = "";
        let lastDetectedDiff = "";

        function isVisible(el) {
            if (!el) return false;
            const style = window.getComputedStyle(el);
            if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') === 0) {
                return false;
            }
            const rect = el.getBoundingClientRect();
            return rect.width > 0 && rect.height > 0;
        }

        // Exact Blooket TD2 Phaser 3 camera projection (mirrors Iv.updateCameraZoom)
        window.__td2_getGridBounds = function(canvas) {
            const c = canvas || document.querySelector('#phaser-game canvas') || document.querySelector('canvas');
            if (!c) return null;
            const rect = c.getBoundingClientRect();
            if (rect.width < 100 || rect.height < 100) return null;

            const winW = window.innerWidth || rect.width;
            const winH = window.innerHeight || rect.height;
            const cols = 10;
            const rows = 11;
            const isMobile = winW < 900;
            let marginX = 1.5;
            let marginY = 1.5;
            if (winW > 1250 && winH > 750 && !isMobile) {
                marginX = 2.5;
                marginY = 2.5;
            }
            const reservedW = isMobile ? 0 : 480;
            const reservedH = isMobile ? 100 : 0;
            const tileCss = Math.min(
                (winW - reservedW) * ((cols - marginX) / cols) / cols,
                (winH - reservedH) * ((rows - marginY) / rows) / rows
            );
            const gridW = cols * tileCss;
            const gridH = rows * tileCss;
            const gridLeft = rect.left + (rect.width - gridW) / 2;
            const gridTop = rect.top + (rect.height - gridH) / 2;

            return {
                left: gridLeft,
                top: gridTop,
                width: gridW,
                height: gridH,
                dpr: window.devicePixelRatio || 1.0,
                canvasWidth: rect.width,
                canvasHeight: rect.height
            };
        };

        function dismissCookieBanner() {
            try {
                if (window.location.hostname === 'id.blooket.com' || window.location.pathname.includes('/login')) {
                    const styleId = '__td2_login_style_fix';
                    if (!document.getElementById(styleId) && document.head) {
                        const st = document.createElement('style');
                        st.id = styleId;
                        st.textContent = '.cky-consent-container, .cky-overlay { display: none !important; }';
                        document.head.appendChild(st);
                    }
                }
                const cky = document.querySelector('.cky-btn-accept, button[data-cky-tag="accept-button"], button[aria-label="Accept All"]');
                if (cky && isVisible(cky)) {
                    cky.click();
                }
            } catch(e) {}
        }
        dismissCookieBanner();

        // Intercept map, difficulty selections, and target="_blank" links
        document.addEventListener('click', function(e) {
            try {
                const a = e.target.closest ? e.target.closest('a') : null;
                if (a && a.href && a.href.includes('blooket.com') && a.target === '_blank') {
                    a.target = '_self';
                }

                let target = e.target;
                let text = "";
                for (let i = 0; i < 4 && target; i++) {
                    text += " " + (target.innerText || target.getAttribute?.('alt') || "");
                    target = target.parentElement;
                }
                text = text.toLowerCase();

                let detectedMap = "";
                if (text.includes("sunny meadow")) detectedMap = "Sunny Meadow";
                else if (text.includes("abandoned mine")) detectedMap = "Abandoned Mine";
                else if (text.includes("crossroads")) detectedMap = "Crossroads";
                else if (text.includes("lost desert")) detectedMap = "Lost Desert";
                else if (text.includes("fractured factory")) detectedMap = "Fractured Factory";

                let detectedDiff = "";
                if (text.includes("nightmare")) detectedDiff = "nightmare";
                else if (text.includes("hard")) detectedDiff = "hard";
                else if (text.includes("normal")) detectedDiff = "normal";
                else if (text.includes("easy")) detectedDiff = "easy";

                if (detectedMap && detectedMap !== lastDetectedMap) {
                    lastDetectedMap = detectedMap;
                    window.AndroidBridge?.onMapSelected?.(detectedMap);
                }
                if (detectedDiff && detectedDiff !== lastDetectedDiff) {
                    lastDetectedDiff = detectedDiff;
                    window.AndroidBridge?.onDifficultySelected?.(detectedDiff);
                }
                if (detectedMap && detectedDiff) {
                    window.AndroidBridge?.onMapDifficultySelected?.(detectedMap, detectedDiff);
                }
            } catch(err) {}
        }, true);

        // Strictly verify gameplay has actually started (not setup/login/menu/dashboard)
        function checkGameRunning(url) {
            if (!url || url.includes('id.blooket.com') || url.includes('/login') || url.includes('/set/') || url.includes('/solo') || url.includes('dashboard.blooket.com')) {
                return false;
            }
            const canvas = document.querySelector('#phaser-game canvas');
            if (!canvas) return false;
            const rect = canvas.getBoundingClientRect();
            if (rect.width < 100 || rect.height < 100) return false;

            const hasHud = !!(
                document.getElementById('shop') ||
                document.getElementById('tdCoinsText') ||
                document.getElementById('mTdCoinsText')
            );
            if (!hasHud) return false;

            const bodyText = (document.body?.innerText || "").toLowerCase();
            if (bodyText.includes("choose a map") || bodyText.includes("choose a difficulty")) {
                return false;
            }
            return true;
        }

        function readIntFromElement(el) {
            if (!el) return null;
            const txt = (el.textContent || "").replace(/,/g, "").trim();
            const m = txt.match(/(\d+)/);
            if (!m) return null;
            const n = parseInt(m[1], 10);
            return isNaN(n) ? null : n;
        }

        function readLiveStats() {
            let round = 1;
            let coins = 50;
            let health = 100;

            // 1. Coins: mobile (#mTdCoinsText) or desktop (#tdCoinsText)
            const mCoins = document.querySelector('#mTdCoinsText div[class*="coinsText"]') || document.getElementById('mTdCoinsText');
            const dCoins = document.querySelector('#tdCoinsText div[class*="coinsText"]') || document.getElementById('tdCoinsText');
            const coinSource = (mCoins && isVisible(mCoins)) ? mCoins : dCoins;
            const parsedCoins = readIntFromElement(coinSource);
            if (parsedCoins !== null) coins = parsedCoins;

            // 2. Health: mobile (_mGameInfo_) or desktop (_healthText_)
            const mHealth = document.querySelector('div[class*="mGameInfo"] span');
            const dHealth = document.querySelector('span[class*="healthText"]');
            const healthSource = (mHealth && isVisible(mHealth)) ? mHealth : dHealth;
            const parsedHealth = readIntFromElement(healthSource);
            if (parsedHealth !== null) health = parsedHealth;

            // 3. Round: mobile (_mRound_) or desktop (_roundContainer_)
            const mRound = document.querySelector('div[class*="mRound"]');
            const dRound = document.querySelector('div[class*="roundContainer"]');
            const roundSource = (mRound && isVisible(mRound)) ? mRound : dRound;
            const roundText = (roundSource?.textContent || "").trim();
            const roundMatch = roundText.match(/Round\s*(\d+)/i);
            if (roundMatch) {
                const parsedRound = parseInt(roundMatch[1], 10);
                if (!isNaN(parsedRound)) round = parsedRound;
            }

            return { round, coins, health };
        }

        function detectQuestionModal() {
            const answerContainers = Array.from(document.querySelectorAll(
                'div[class*="answersHolder"] div[role="button"], div[class*="answersHolder"] button, div[class*="answerContainer"], div[class*="answersWrapper"] div[role="button"], div[class*="answersWrapper"] button'
            )).filter(isVisible);
            if (answerContainers.length >= 2) {
                const qEl = document.querySelector('div[class*="questionText"]');
                return {
                    hasQuestion: true,
                    prompt: (qEl?.innerText || "").trim()
                };
            }
            return { hasQuestion: false, prompt: "" };
        }

        setInterval(function() {
            try {
                dismissCookieBanner();
                const url = window.location.href;

                // Redirect landing dashboard routes to the target TD2 question set
                if (window.location.hostname === 'dashboard.blooket.com' &&
                    (window.location.pathname === '/' || window.location.pathname === '' || window.location.pathname === '/my-sets' || window.location.pathname === '/dashboard')
                ) {
                    window.location.href = "https://dashboard.blooket.com/set/673fa4d838aa224990209ef7";
                    return;
                }

                const isGameActive = checkGameRunning(url);
                const canvas = isGameActive ? document.querySelector('#phaser-game canvas') : null;

                let round = 1;
                let coins = 50;
                let health = 100;
                if (isGameActive) {
                    const stats = readLiveStats();
                    round = stats.round;
                    coins = stats.coins;
                    health = stats.health;
                }

                let screenPhase = "OTHER";
                if (url.includes('/login') || url.includes('id.blooket.com')) screenPhase = "LOGIN";
                else if (url.includes('/set/673fa4d838aa224990209ef7')) screenPhase = "SET_PAGE";
                else if (url.includes('/solo')) screenPhase = "SOLO_SELECT";
                else if (isGameActive) screenPhase = "IN_GAME";
                else if (url.includes('defense2.blooket.com')) screenPhase = "TD2_SETUP";
                else if (url.includes('dashboard.blooket.com')) screenPhase = "DASHBOARD";

                const qInfo = isGameActive ? detectQuestionModal() : { hasQuestion: false, prompt: "" };
                const canvasBounds = canvas ? window.__td2_getGridBounds(canvas) : null;

                if (window.AndroidBridge && window.AndroidBridge.onGameStateUpdated) {
                    window.AndroidBridge.onGameStateUpdated(JSON.stringify({
                        isActive: isGameActive,
                        screenPhase: screenPhase,
                        url: url,
                        round: round,
                        coins: coins,
                        health: health,
                        mapName: lastDetectedMap || "Sunny Meadow",
                        difficulty: lastDetectedDiff || "easy",
                        hasQuestion: qInfo.hasQuestion,
                        questionPrompt: qInfo.prompt,
                        canvasBounds: canvasBounds
                    }));
                }
            } catch (e) {
                console.error("Poller error:", e);
            }
        }, 250);
    })();
    """

    private fun resolveShopAltKey(blookName: String): String = when (blookName.trim().lowercase()) {
        "mega bot", "megabot" -> "megabot"
        "bird nest", "bird" -> "bird"
        else -> blookName.trim().lowercase().replace(" ", "")
    }

    fun answerQuestionJs(): String = """
    (function() {
        try {
            const isVisible = el => {
                if (!el) return false;
                const st = getComputedStyle(el);
                if (st.display === 'none' || st.visibility === 'hidden') return false;
                const r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0;
            };
            const answers = Array.from(document.querySelectorAll(
                'div[class*="answersHolder"] div[role="button"], div[class*="answersHolder"] button, div[class*="answerContainer"], div[class*="answersWrapper"] div[role="button"], div[class*="answersWrapper"] button'
            )).filter(isVisible);
            if (answers.length >= 2) {
                answers[0].click();
                setTimeout(function() {
                    const fb = Array.from(document.querySelectorAll('div[class*="feedback"], div[class*="feedbackContainer"], button[class*="nextButton"]')).find(isVisible);
                    if (fb) fb.click();
                }, 120);
                return true;
            }
            const fb = Array.from(document.querySelectorAll('div[class*="feedback"], div[class*="feedbackContainer"], button[class*="nextButton"]')).find(isVisible);
            if (fb) {
                fb.click();
                return true;
            }
        } catch(e) {}
        return false;
    })();
    """

    fun clickSoloButtonJs(): String = """
    (function() {
        try {
            const buttons = Array.from(document.querySelectorAll('button, a, div[role="button"]')).reverse();
            for (const btn of buttons) {
                const txt = (btn.innerText || "").trim().toLowerCase();
                if (txt === "play solo" || txt === "solo") {
                    if (btn.disabled || btn.getAttribute('disabled') !== null) {
                        return false;
                    }
                    if (btn.tagName === 'A' && btn.href) {
                        window.location.href = btn.href;
                        return true;
                    }
                    btn.click();
                    return true;
                }
            }
        } catch(e) {}
        return false;
    })();
    """

    fun clickTowerDefense2ModeJs(): String = """
    (function() {
        try {
            const cards = Array.from(document.querySelectorAll('div[class*="gameMode"], div[class*="modeCard"], div[role="button"], button, a'));
            for (const c of cards) {
                const txt = (c.innerText || "").trim().toLowerCase();
                if (txt.includes("tower defense 2")) {
                    c.click();
                    return true;
                }
            }
        } catch(e) {}
        return false;
    })();
    """

    fun selectBlookInShopJs(blookName: String): String {
        val targetKey = resolveShopAltKey(blookName)
        return """
        (function() {
            try {
                const target = "$targetKey";
                const isMobile = window.innerWidth <= 900;
                const rightPanel = document.getElementById('right');
                if (isMobile && rightPanel && !Array.from(rightPanel.classList).some(c => c.includes('mRightIn'))) {
                    const toggleBtn = document.querySelector('button[class*="mHealthRow"]');
                    if (toggleBtn) toggleBtn.click();
                }

                const shopItems = Array.from(document.querySelectorAll('#shop button, #shop div[role="button"]'));
                for (const item of shopItems) {
                    const alt = (item.querySelector('img')?.getAttribute('alt') || '').toLowerCase().replace(/\s+/g, '');
                    const txt = (item.innerText || '').toLowerCase().replace(/\s+/g, '');
                    if (alt === target || txt.includes(target)) {
                        const rect = item.getBoundingClientRect();
                        if (rect.width <= 0 || rect.height <= 0) continue;
                        item.click();
                        return true;
                    }
                }
            } catch(e) {}
            return false;
        })();
        """.trimIndent()
    }

    /**
     * On TD2 mobile (<900px), tapping a tower in the shop pops up the preview card inside _mModalIn_
     * containing `<button class="_mBuyButton_...">Buy</button>`. Clicking it enters placement mode
     * (`mobileIsPlacing = true`) and reveals the map underneath so the target tile can be tapped.
     */
    fun clickMobileEnterPlacementJs(): String = """
    (function() {
        try {
            const modal = document.querySelector('div[class*="mModalIn"]');
            if (!modal) return false;
            const buyBtn = modal.querySelector('button[class*="mBuyButton"]');
            if (!buyBtn) return false;
            buyBtn.click();
            return true;
        } catch(e) {}
        return false;
    })();
    """

    /**
     * On TD2 mobile (<900px), after tapping the target map tile in `mobileIsPlacing` mode,
     * the top bar renders `div[class*="mTopRowPlacement"]` with a `<button class="_mStartButton_...">Buy</button>`.
     */
    fun confirmMobilePlacementBuyJs(): String = """
    (function() {
        try {
            const topRowPlace = document.querySelector('div[class*="mTopRowPlacement"]');
            if (!topRowPlace) return false;
            const confirmBtn = Array.from(topRowPlace.querySelectorAll('button')).find(b =>
                (b.innerText || '').trim().toLowerCase() === 'buy'
            );
            if (!confirmBtn) return false;
            confirmBtn.click();
            return true;
        } catch(e) {}
        return false;
    })();
    """

    fun dispatchTileClickJs(row: Int, col: Int): String = """
    (function() {
        try {
            const canvas = document.querySelector('#phaser-game canvas') || document.querySelector('canvas');
            if (!canvas) return false;
            const gb = window.__td2_getGridBounds ? window.__td2_getGridBounds(canvas) : null;
            const left = gb ? gb.left : canvas.getBoundingClientRect().left;
            const top = gb ? gb.top : canvas.getBoundingClientRect().top;
            const width = gb ? gb.width : canvas.getBoundingClientRect().width;
            const height = gb ? gb.height : canvas.getBoundingClientRect().height;

            const clientX = left + ($col + 0.5) * (width / 10.0);
            const clientY = top + ($row + 0.5) * (height / 11.0);

            const down = new PointerEvent('pointerdown', {
                bubbles: true, cancelable: true, clientX: clientX, clientY: clientY,
                button: 0, isPrimary: true, pointerType: 'touch'
            });
            const up = new PointerEvent('pointerup', {
                bubbles: true, cancelable: true, clientX: clientX, clientY: clientY,
                button: 0, isPrimary: true, pointerType: 'touch'
            });
            const click = new MouseEvent('click', {
                bubbles: true, cancelable: true, clientX: clientX, clientY: clientY, button: 0
            });

            canvas.dispatchEvent(down);
            canvas.dispatchEvent(up);
            canvas.dispatchEvent(click);
            return true;
        } catch(e) {
            return false;
        }
    })();
    """

    fun closeMobileModalJs(): String = """
    (function() {
        try {
            const closeBtn = document.querySelector('div[class*="mModalIn"] button[class*="mCenterCloseButton"]');
            if (closeBtn) {
                closeBtn.click();
                return true;
            }
        } catch(e) {}
        return false;
    })();
    """

    fun clickUpgradeJs(): String = """
    (function() {
        try {
            const candidates = Array.from(document.querySelectorAll('#upgradeButton, button[class*="upgradeContainer"]'));
            for (const btn of candidates) {
                const rect = btn.getBoundingClientRect();
                if (rect.width <= 0 || rect.height <= 0 || btn.disabled) continue;
                const style = getComputedStyle(btn);
                if (style.display === 'none' || style.visibility === 'hidden') continue;
                const txt = (btn.innerText || "").trim().toLowerCase();
                if (txt.includes("upgrade")) {
                    btn.click();
                    return true;
                }
            }
        } catch(e) {}
        return false;
    })();
    """

    fun clickTargetModeJs(targetModeName: String): String {
        val target = targetModeName.trim().lowercase()
        return """
        (function() {
            try {
                const target = "$target";
                const dropdownBtn = document.querySelector('div[class*="mModalIn"] div[class*="targetButton"], div[class*="targetButton"]');
                if (!dropdownBtn) return false;
                dropdownBtn.click();
                const opts = Array.from(document.querySelectorAll('button[class*="targetOption"]'));
                for (const opt of opts) {
                    const txt = (opt.innerText || "").trim().toLowerCase();
                    if (txt === target) {
                        opt.click();
                        return true;
                    }
                }
            } catch(e) {}
            return false;
        })();
        """.trimIndent()
    }

    fun clickSellJs(): String = """
    (function() {
        try {
            const btn = document.querySelector('div[class*="mModalIn"] button[class*="sellButton"], button[class*="sellButton"]');
            if (!btn || btn.disabled) return false;
            const r = btn.getBoundingClientRect();
            if (r.width <= 0 || r.height <= 0) return false;
            btn.click();
            return true;
        } catch(e) {}
        return false;
    })();
    """

    fun clickNextRoundJs(): String = """
    (function() {
        try {
            const isVisible = el => {
                if (!el || el.disabled) return false;
                const st = getComputedStyle(el);
                if (st.display === 'none' || st.visibility === 'hidden') return false;
                const r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0;
            };

            // 1. Handle between-round modals first (Round Complete -> Next Round, Ghost Warning, Nightmare Tower Unlock)
            const unlockChoices = Array.from(document.querySelectorAll('div[class*="unlockableTowersRow"] button, div[class*="unlockableTowersRow"] > div')).filter(isVisible);
            if (unlockChoices.length > 0) {
                unlockChoices[0].click();
                return true;
            }

            const modalButtons = Array.from(document.querySelectorAll('button[class*="nextRoundButton"], div[class*="ghostContainer"] button'));
            for (const b of modalButtons) {
                if (isVisible(b)) {
                    b.click();
                    return true;
                }
            }

            // 2. Main Start button (#mNextRound on mobile, #nextRound on desktop)
            const startBtn = [document.getElementById('mNextRound'), document.getElementById('nextRound')].find(isVisible);
            if (startBtn) {
                startBtn.click();
                return true;
            }
        } catch(e) {}
        return false;
    })();
    """

    fun setSpeedMultiplierJs(speed: Float): String {
        val wantFast = speed >= 2.0f
        return """
        (function() {
            try {
                window.__td2_speed_multiplier = $speed;
                const desiredLabel = ${if (wantFast) "'x2'" else "'x1'"};
                const btns = Array.from(document.querySelectorAll('button[class*="mStartButton"], button[class*="startButton"]'));
                for (const b of btns) {
                    const st = getComputedStyle(b);
                    const r = b.getBoundingClientRect();
                    if (st.display === 'none' || r.width <= 0 || b.disabled) continue;
                    const txt = (b.innerText || "").trim().toLowerCase();
                    if (txt === desiredLabel) {
                        b.click();
                        return true;
                    }
                }
            } catch(e) {}
            return false;
        })();
        """.trimIndent()
    }
}
