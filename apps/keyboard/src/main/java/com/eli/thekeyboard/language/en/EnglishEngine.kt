package com.eli.thekeyboard.language.en

import android.content.res.AssetManager
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * English On-Device Prediction, Spatial-Proximity Autocorrect & Monotonic-Alignment Glide-Typing Engine.
 */
class EnglishEngine {

    data class PredictionResult(
        val suggestions: List<String>,
        val autoCommitTarget: String?
    )

    @Volatile
    private var externalValidWords: Set<String> = emptySet()

    private val userWordCounts = mutableMapOf<String, Int>()
    private val userBigramCounts = mutableMapOf<String, MutableMap<String, Int>>()

    /**
     * Loads the bundled ~198k clean English valid-word set from assets off the UI thread.
     * Prevents valid everyday words (e.g. "far", "blue") from ever being falsely autocorrected.
     */
    fun loadValidWords(assets: AssetManager) {
        if (externalValidWords.isNotEmpty()) return
        runCatching {
            val loaded = HashSet<String>(200_000)
            assets.open("en_valid_words.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val w = line.trim()
                    if (w.isNotEmpty()) loaded.add(w)
                }
            }
            externalValidWords = loaded
        }
    }

    /**
     * Records a committed word with conservative frequency counting so a single occurrence
     * (e.g. typing "i am blue" once) does NOT hijack next-word predictions.
     */
    fun recordCommittedWord(word: String, previousWord: String = "", incognito: Boolean = false) {
        if (incognito) return
        val clean = word.trim()
        if (clean.length < 2) return
        val lower = clean.lowercase()
        userWordCounts[lower] = (userWordCounts[lower] ?: 0) + 1

        val prevLower = previousWord.trim().lowercase()
        if (prevLower.isNotEmpty() && prevLower != lower) {
            val map = userBigramCounts.getOrPut(prevLower) { mutableMapOf() }
            map[clean] = (map[clean] ?: 0) + 1
        }
    }

    fun forgetWord(word: String) {
        val clean = word.trim()
        val lower = clean.lowercase()
        userWordCounts.remove(lower)
        userBigramCounts.remove(lower)
        for (entry in userBigramCounts.values) {
            entry.entries.removeIf { it.key.equals(clean, ignoreCase = true) }
        }
    }

    fun clearLearned() {
        userWordCounts.clear()
        userBigramCounts.clear()
    }

    fun isKnownValidWord(word: String, personalDictionary: Set<String> = emptySet()): Boolean {
        val lower = word.lowercase()
        if (lower in WORD_RANK || lower in externalValidWords) return true
        if (personalDictionary.any { it.equals(word, ignoreCase = true) }) return true
        return false
    }

    fun getPredictions(
        composing: String,
        previousWord: String = "",
        personalDictionary: Set<String> = emptySet(),
        shortcuts: Map<String, String> = emptyMap(),
        blockedSuggestions: Set<String> = emptySet(),
        autoCorrectEnabled: Boolean = true
    ): PredictionResult {
        val raw = composing.trim()
        if (raw.isEmpty()) {
            val prevLower = previousWord.trim().lowercase()
            val staticNext = BIGRAMS[prevLower].orEmpty()
                .filter { it.lowercase() !in blockedSuggestions }

            // Only surface a user-learned bigram after it has been typed >= 3 times,
            // and only outrank core static bigrams if typed >= 5 times.
            val learnedEntries = userBigramCounts[prevLower].orEmpty().entries
                .filter { it.value >= 3 && it.key.lowercase() !in blockedSuggestions }
                .sortedByDescending { it.value }

            val highFreqLearned = learnedEntries.filter { it.value >= 5 }.map { it.key }
            val moderateLearned = learnedEntries.filter { it.value in 3..4 }.map { it.key }

            val merged = (highFreqLearned + staticNext + moderateLearned + DEFAULT_NEXT_WORDS)
                .filter { it.lowercase() !in blockedSuggestions }
                .distinct()
                .take(3)
            return PredictionResult(suggestions = merged, autoCommitTarget = null)
        }

        val lower = raw.lowercase()

        // 1. Check user text shortcuts (e.g. "omw" -> "On my way!")
        val shortcutMatch = shortcuts[lower]
        if (shortcutMatch != null && shortcutMatch.lowercase() !in blockedSuggestions) {
            return PredictionResult(
                suggestions = listOf(shortcutMatch, raw).distinct(),
                autoCommitTarget = if (autoCorrectEnabled) shortcutMatch else null
            )
        }

        // 2. Check exact contraction or indisputable typo replacement (e.g. "dont" -> "don't", "teh" -> "the", "i" -> "I")
        val directCorrection = DIRECT_CORRECTIONS[lower]
            ?.takeIf { it.lowercase() !in blockedSuggestions }
            ?.let { applyCasePattern(raw, it) }

        val candidates = LinkedHashMap<String, Double>()
        fun addCandidate(word: String, score: Double) {
            if (word.lowercase() in blockedSuggestions) return
            val cased = applyCasePattern(raw, word)
            val prevScore = candidates[cased]
            if (prevScore == null || score > prevScore) {
                candidates[cased] = score
            }
        }

        if (directCorrection != null) {
            addCandidate(directCorrection, 2200.0)
        }

        // 3. Personal dictionary prefix and fuzzy matches
        for (userWord in personalDictionary) {
            val uLower = userWord.lowercase()
            if (uLower in blockedSuggestions) continue
            if (uLower == lower) {
                addCandidate(userWord, 2000.0)
            } else if (uLower.startsWith(lower)) {
                addCandidate(userWord, 1480.0 - (uLower.length - lower.length) * 15.0)
            } else if (abs(uLower.length - lower.length) <= 1 && weightedEditDistance(lower, uLower) <= 1.1) {
                addCandidate(userWord, 1380.0)
            }
        }

        // 4. Exact dictionary match check against BOTH frequency lexicon AND full ~198k valid English dictionary!
        val isExactKnown = isKnownValidWord(lower, personalDictionary)
        if (isExactKnown) {
            val rank = WORD_RANK[lower] ?: 1500
            val count = (userWordCounts[lower] ?: 0).coerceAtMost(10)
            val boost = if (count >= 3) (count - 2) * 12.0 else 0.0
            addCandidate(raw, 1950.0 - rank * 0.2 + boost)
        }

        // 5. Prefix completions (from frequency-ranked LEXICON)
        if (lower.length >= 2) {
            var prefixCount = 0
            for (i in LEXICON.indices) {
                val w = LEXICON[i]
                if (w != lower && w.startsWith(lower) && w !in blockedSuggestions) {
                    val lenDiff = w.length - lower.length
                    val count = (userWordCounts[w] ?: 0).coerceAtMost(10)
                    val boost = if (count >= 3) (count - 2) * 10.0 else 0.0
                    val score = 1280.0 - i * 0.35 - lenDiff * 20.0 + boost
                    addCandidate(w, score)
                    prefixCount++
                    if (prefixCount >= 8) break
                }
            }
        }

        // 6. Spatial-proximity weighted edit distance for genuine typos (ONLY when word is NOT already valid!)
        if (!isExactKnown && lower.length in 2..14) {
            val maxScan = LEXICON.size
            for (i in 0 until maxScan) {
                val w = LEXICON[i]
                if (w == lower || w in blockedSuggestions) continue
                if (abs(w.length - lower.length) > 1) continue
                if (w[0] != lower[0] && !areKeysAdjacent(w[0], lower[0]) &&
                    !(w.length >= 2 && lower.length >= 2 && w[0] == lower[1] && w[1] == lower[0])
                ) continue

                val dist = weightedEditDistance(lower, w)
                if (dist <= 1.25) {
                    val rankScore = (maxScan - i) * 0.25
                    val count = (userWordCounts[w] ?: 0).coerceAtMost(10)
                    val boost = if (count >= 3) (count - 2) * 10.0 else 0.0
                    val score = 1380.0 - dist * 340.0 + rankScore + boost
                    addCandidate(w, score)
                }
            }
        }

        val sorted = candidates.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { it.lowercase() != lower }

        // Only auto-commit on Space/Punctuation if it's a direct contraction/typo OR the typed word is NOT a valid English word
        val topCorrection = when {
            directCorrection != null -> directCorrection
            !isExactKnown && lower.length >= 3 && sorted.isNotEmpty() -> {
                val best = sorted.first()
                val bestDist = weightedEditDistance(lower, best.lowercase())
                if (bestDist <= 1.05) best else null
            }
            else -> null
        }

        val finalSuggestions = buildList {
            if (autoCorrectEnabled && topCorrection != null && topCorrection != raw) {
                add(topCorrection)
                add(raw)
                sorted.firstOrNull { it != topCorrection && it != raw }?.let { add(it) }
            } else {
                add(raw)
                for (cand in sorted) {
                    if (size >= 3) break
                    if (cand !in this) add(cand)
                }
            }
        }.take(3)

        return PredictionResult(
            suggestions = finalSuggestions,
            autoCommitTarget = if (autoCorrectEnabled) topCorrection else null
        )
    }

    /**
     * High-accuracy Glide / Swipe-to-Type Decoder using Monotonic Sequence-to-Path Alignment
     * + Reverse Corner Coverage + Frequency Priors.
     *
     * Both [rawPoints] and [keyCenters] MUST be in the same coordinate space (root window pixels).
     */
    fun decodeGlidePath(
        rawPoints: List<Offset>,
        keyCenters: Map<Char, Offset>,
        shiftState: Int = 0,
        personalDictionary: Set<String> = emptySet(),
        blockedSuggestions: Set<String> = emptySet()
    ): List<String> {
        if (rawPoints.size < 3 || keyCenters.size < 20) return emptyList()
        val startPt = rawPoints.first()
        val endPt = rawPoints.last()

        val keySpacing = estimateKeySpacing(keyCenters)
        val anchorRadius = keySpacing * 1.45f

        val startChars = keyCenters.entries
            .map { it.key to hypot(it.value.x - startPt.x, it.value.y - startPt.y) }
            .sortedBy { it.second }
            .take(3)
            .filter { it.second <= anchorRadius }
            .map { it.first }
            .toSet()

        val endChars = keyCenters.entries
            .map { it.key to hypot(it.value.x - endPt.x, it.value.y - endPt.y) }
            .sortedBy { it.second }
            .take(3)
            .filter { it.second <= anchorRadius }
            .map { it.first }
            .toSet()

        if (startChars.isEmpty() || endChars.isEmpty()) return emptyList()

        // Resample swipe path to equidistant points & extract directional corners/inflections
        val resampledPath = resamplePath(rawPoints, SAMPLE_COUNT)
        val corners = extractCorners(resampledPath)
        val totalPathLength = pathLength(rawPoints)

        data class ScoredWord(val word: String, val cost: Float)
        val matches = mutableListOf<ScoredWord>()

        val candidatePool = buildList(LEXICON.size + personalDictionary.size) {
            LEXICON.forEachIndexed { idx, w -> add(w to idx) }
            personalDictionary.forEach { w ->
                val l = w.lowercase()
                if (l.all { it in 'a'..'z' } && l !in WORD_RANK) {
                    add(l to 250)
                }
            }
        }

        for ((word, rank) in candidatePool) {
            if (word.length < 2 || word in blockedSuggestions) continue
            val firstChar = word.first()
            val lastChar = word.last()
            if (firstChar !in startChars || lastChar !in endChars) continue

            // Collapse consecutive duplicate letters (e.g. "hello" -> "helo", "book" -> "bok")
            val collapsed = collapseDuplicates(word)
            val wordKeyPoints = collapsed.mapNotNull { ch -> keyCenters[ch] }
            if (wordKeyPoints.size != collapsed.length || wordKeyPoints.size < 2) continue

            val idealLen = pathLength(wordKeyPoints)
            // Length sanity filter
            if (idealLen > totalPathLength * 2.1f + keySpacing * 0.8f ||
                totalPathLength > idealLen * 2.4f + keySpacing * 1.8f
            ) {
                continue
            }

            // 1. Anchor distances (start & end keys)
            val startDist = hypot(startPt.x - wordKeyPoints.first().x, startPt.y - wordKeyPoints.first().y)
            val endDist = hypot(endPt.x - wordKeyPoints.last().x, endPt.y - wordKeyPoints.last().y)

            // 2. Monotonic Sequence-to-Path DP Alignment:
            // Maps each letter key k in 0..m-1 to a monotonic index t_k in 0..N-1 along resampledPath
            val forwardAlignCost = monotonicAlignCost(wordKeyPoints, resampledPath)

            // 3. Reverse Corner Coverage:
            // Every sharp corner / inflection on the user's swipe should be near SOME key in the candidate word
            var cornerCost = 0f
            if (corners.isNotEmpty()) {
                for (corner in corners) {
                    var minD = Float.MAX_VALUE
                    for (kp in wordKeyPoints) {
                        val d = hypot(corner.x - kp.x, corner.y - kp.y)
                        if (d < minD) minD = d
                    }
                    cornerCost += minD
                }
                cornerCost /= corners.size
            }

            // 4. Length ratio & frequency tie-breaker
            val lenDiffCost = abs(idealLen - totalPathLength) * 0.14f
            val freqPenalty = (rank.toFloat() / LEXICON.size.coerceAtLeast(1)) * (keySpacing * 0.35f)

            val totalCost = (startDist * 1.35f) +
                (endDist * 1.35f) +
                (forwardAlignCost * 1.45f) +
                (cornerCost * 0.95f) +
                lenDiffCost +
                freqPenalty

            matches.add(ScoredWord(word, totalCost))
        }

        return matches
            .sortedBy { it.cost }
            .take(3)
            .map { scored ->
                val base = DIRECT_CORRECTIONS[scored.word] ?: scored.word
                when (shiftState) {
                    2 -> base.uppercase()
                    1 -> base.replaceFirstChar { it.uppercase() }
                    else -> base
                }
            }
    }

    /**
     * Dynamic Programming monotonic alignment of [wordKeys] onto [path] points.
     * Returns the average Euclidean distance of each key to its optimal monotonically-ordered path point.
     */
    private fun monotonicAlignCost(wordKeys: List<Offset>, path: List<Offset>): Float {
        val m = wordKeys.size
        val n = path.size
        if (m <= 2) return 0f
        var prevRow = FloatArray(n) { Float.POSITIVE_INFINITY }
        prevRow[0] = hypot(wordKeys[0].x - path[0].x, wordKeys[0].y - path[0].y)

        for (k in 1 until m) {
            val currRow = FloatArray(n) { Float.POSITIVE_INFINITY }
            val keyPt = wordKeys[k]
            var runningMin = Float.POSITIVE_INFINITY
            for (t in 0 until n) {
                if (prevRow[t] < runningMin) runningMin = prevRow[t]
                if (runningMin < Float.POSITIVE_INFINITY) {
                    val d = hypot(keyPt.x - path[t].x, keyPt.y - path[t].y)
                    currRow[t] = runningMin + d
                }
            }
            prevRow = currRow
        }
        return prevRow[n - 1] / m
    }

    /**
     * Finds points along the resampled path where the swipe direction bends sharply (user turned at a letter).
     */
    private fun extractCorners(pts: List<Offset>): List<Offset> {
        if (pts.size < 5) return emptyList()
        val corners = mutableListOf<Offset>()
        for (i in 2 until pts.size - 2 step 2) {
            val v1x = pts[i].x - pts[i - 2].x
            val v1y = pts[i].y - pts[i - 2].y
            val v2x = pts[i + 2].x - pts[i].x
            val v2y = pts[i + 2].y - pts[i].y
            val l1 = hypot(v1x, v1y)
            val l2 = hypot(v2x, v2y)
            if (l1 > 4f && l2 > 4f) {
                val cosAngle = (v1x * v2x + v1y * v2y) / (l1 * l2)
                if (cosAngle < 0.55f) { // Turn sharper than ~56 degrees
                    corners.add(pts[i])
                }
            }
        }
        return corners
    }

    private fun collapseDuplicates(word: String): String {
        val sb = StringBuilder(word.length)
        var prev = '\u0000'
        for (ch in word) {
            if (ch != prev) {
                sb.append(ch)
                prev = ch
            }
        }
        return sb.toString()
    }

    private fun estimateKeySpacing(keyCenters: Map<Char, Offset>): Float {
        val q = keyCenters['q']
        val w = keyCenters['w']
        if (q != null && w != null) {
            val d = abs(w.x - q.x)
            if (d > 10f) return d
        }
        return 72f
    }

    private fun pathLength(pts: List<Offset>): Float {
        var len = 0f
        for (i in 1 until pts.size) {
            len += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        }
        return len
    }

    private fun resamplePath(pts: List<Offset>, n: Int): List<Offset> {
        if (pts.size == 1) return List(n) { pts.first() }
        val totalLen = pathLength(pts)
        if (totalLen < 1f) return List(n) { pts.first() }

        val step = totalLen / (n - 1)
        val out = ArrayList<Offset>(n)
        out.add(pts.first())

        var acc = 0f
        var i = 1
        var prev = pts.first()
        while (i < pts.size && out.size < n - 1) {
            val curr = pts[i]
            val seg = hypot(curr.x - prev.x, curr.y - prev.y)
            if (acc + seg >= step && seg > 0.0001f) {
                val ratio = (step - acc) / seg
                val nx = prev.x + ratio * (curr.x - prev.x)
                val ny = prev.y + ratio * (curr.y - prev.y)
                val interpolated = Offset(nx, ny)
                out.add(interpolated)
                prev = interpolated
                acc = 0f
            } else {
                acc += seg
                prev = curr
                i++
            }
        }
        while (out.size < n) {
            out.add(pts.last())
        }
        return out
    }

    private fun applyCasePattern(source: String, target: String): String {
        if (source.isEmpty() || target.isEmpty()) return target
        if (target == "I" || target.startsWith("I'") || target.startsWith("I’")) return target
        return when {
            source.length > 1 && source.all { !it.isLetter() || it.isUpperCase() } -> target.uppercase()
            source[0].isUpperCase() -> target.replaceFirstChar { it.uppercase() }
            else -> target
        }
    }

    fun weightedEditDistance(a: String, b: String): Double {
        val n = a.length
        val m = b.length
        val dp = Array(n + 1) { DoubleArray(m + 1) { 99.0 } }
        for (i in 0..n) dp[i][0] = i * 0.9
        for (j in 0..m) dp[0][j] = j * 0.9

        for (i in 1..n) {
            for (j in 1..m) {
                val ca = a[i - 1]
                val cb = b[j - 1]
                val subCost = when {
                    ca == cb -> 0.0
                    areKeysAdjacent(ca, cb) -> 0.45
                    else -> 1.0
                }
                var best = minOf(
                    dp[i - 1][j] + 0.85,
                    dp[i][j - 1] + 0.85,
                    dp[i - 1][j - 1] + subCost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + 0.55)
                }
                dp[i][j] = best
            }
        }
        return dp[n][m]
    }

    private fun areKeysAdjacent(a: Char, b: Char): Boolean {
        val pa = QWERTY_COORDS[a.lowercaseChar()] ?: return false
        val pb = QWERTY_COORDS[b.lowercaseChar()] ?: return false
        return hypot(pa.first - pb.first, pa.second - pb.second) <= 1.35
    }

    companion object {
        private const val SAMPLE_COUNT = 28

        private val QWERTY_COORDS: Map<Char, Pair<Double, Double>> = mapOf(
            'q' to (0.0 to 0.0), 'w' to (1.0 to 0.0), 'e' to (2.0 to 0.0), 'r' to (3.0 to 0.0),
            't' to (4.0 to 0.0), 'y' to (5.0 to 0.0), 'u' to (6.0 to 0.0), 'i' to (7.0 to 0.0),
            'o' to (8.0 to 0.0), 'p' to (9.0 to 0.0),
            'a' to (0.5 to 1.0), 's' to (1.5 to 1.0), 'd' to (2.5 to 1.0), 'f' to (3.5 to 1.0),
            'g' to (4.5 to 1.0), 'h' to (5.5 to 1.0), 'j' to (6.5 to 1.0), 'k' to (7.5 to 1.0),
            'l' to (8.5 to 1.0),
            'z' to (1.5 to 2.0), 'x' to (2.5 to 2.0), 'c' to (3.5 to 2.0), 'v' to (4.5 to 2.0),
            'b' to (5.5 to 2.0), 'n' to (6.5 to 2.0), 'm' to (7.5 to 2.0)
        )

        private val DEFAULT_NEXT_WORDS = listOf("I", "the", "you")

        private val DIRECT_CORRECTIONS: Map<String, String> = mapOf(
            "i" to "I",
            "im" to "I'm",
            "ive" to "I've",
            "id" to "I'd",
            "ill" to "I'll",
            "dont" to "don't",
            "cant" to "can't",
            "wont" to "won't",
            "didnt" to "didn't",
            "doesnt" to "doesn't",
            "isnt" to "isn't",
            "arent" to "aren't",
            "wasnt" to "wasn't",
            "werent" to "weren't",
            "hasnt" to "hasn't",
            "havent" to "haven't",
            "hadnt" to "hadn't",
            "wouldnt" to "wouldn't",
            "couldnt" to "couldn't",
            "shouldnt" to "shouldn't",
            "youre" to "you're",
            "youve" to "you've",
            "youll" to "you'll",
            "youd" to "you'd",
            "theyre" to "they're",
            "theyve" to "they've",
            "theyll" to "they'll",
            "weve" to "we've",
            "hes" to "he's",
            "shes" to "she's",
            "thats" to "that's",
            "whats" to "what's",
            "wheres" to "where's",
            "whos" to "who's",
            "hows" to "how's",
            "lets" to "let's",
            "aint" to "ain't",
            "yall" to "y'all",
            "teh" to "the",
            "hte" to "the",
            "adn" to "and",
            "nad" to "and",
            "taht" to "that",
            "wiht" to "with",
            "whit" to "with",
            "waht" to "what",
            "hwat" to "what",
            "recieve" to "receive",
            "definately" to "definitely",
            "seperate" to "separate",
            "occured" to "occurred",
            "becuase" to "because",
            "beacuse" to "because",
            "untill" to "until",
            "tommorow" to "tomorrow",
            "tomorow" to "tomorrow",
            "freind" to "friend",
            "wierd" to "weird",
            "thier" to "their",
            "truely" to "truly",
            "alot" to "a lot"
        )

        private val BIGRAMS: Map<String, List<String>> = mapOf(
            "i" to listOf("am", "have", "think", "will", "want", "can"),
            "am" to listOf("going", "not", "here", "so", "in", "good"),
            "i'm" to listOf("going", "not", "so", "in", "on", "here"),
            "is" to listOf("a", "the", "not", "it", "this", "that"),
            "was" to listOf("a", "the", "not", "just", "going", "so"),
            "were" to listOf("you", "not", "going", "in", "all"),
            "you" to listOf("are", "can", "have", "know", "want", "too"),
            "are" to listOf("you", "we", "they", "not", "going"),
            "we" to listOf("are", "can", "have", "will", "should"),
            "they" to listOf("are", "have", "will", "were", "can"),
            "it" to listOf("is", "was", "will", "can", "would"),
            "this" to listOf("is", "was", "one", "week", "morning"),
            "that" to listOf("is", "was", "would", "I", "you"),
            "my" to listOf("phone", "home", "friend", "way", "name"),
            "your" to listOf("phone", "name", "time", "day", "way"),
            "how" to listOf("are", "is", "about", "much", "many"),
            "what" to listOf("is", "are", "do", "time", "about"),
            "thank" to listOf("you", "goodness", "god"),
            "thanks" to listOf("for", "so", "a"),
            "see" to listOf("you", "if", "what", "how"),
            "on" to listOf("the", "my", "a", "it"),
            "in" to listOf("the", "a", "my", "this"),
            "to" to listOf("the", "be", "go", "get", "see", "do"),
            "for" to listOf("the", "you", "a", "your", "me"),
            "of" to listOf("the", "a", "course", "my", "it"),
            "have" to listOf("a", "to", "been", "you", "fun"),
            "good" to listOf("morning", "night", "luck", "job", "idea"),
            "let" to listOf("me", "us", "it"),
            "let's" to listOf("go", "see", "do", "get"),
            "going" to listOf("to", "home", "out", "on"),
            "want" to listOf("to", "a", "it", "you"),
            "need" to listOf("to", "a", "help", "some"),
            "don't" to listOf("know", "think", "have", "want", "worry"),
            "just" to listOf("got", "want", "need", "saw", "like"),
            "very" to listOf("good", "much", "nice", "well", "happy"),
            "so" to listOf("much", "good", "far", "many", "sorry")
        )

        val LEXICON: List<String> = listOf(
            // Core top frequency English words
            "the", "be", "to", "of", "and", "a", "in", "that", "have", "i",
            "it", "for", "not", "on", "with", "he", "as", "you", "do", "at",
            "this", "but", "his", "by", "from", "they", "we", "say", "her", "she",
            "or", "an", "will", "my", "one", "all", "would", "there", "their", "what",
            "so", "up", "out", "if", "about", "who", "get", "which", "go", "me",
            "when", "make", "can", "like", "time", "no", "just", "him", "know", "take",
            "people", "into", "year", "your", "good", "some", "could", "them", "see", "other",
            "than", "then", "now", "look", "only", "come", "its", "over", "think", "also",
            "back", "after", "use", "two", "how", "our", "work", "first", "well", "way",
            "even", "new", "want", "because", "any", "these", "give", "day", "most", "us",
            "is", "are", "was", "were", "been", "has", "had", "did", "does", "done",
            "am", "being", "made", "said", "got", "went", "came", "took", "gave", "saw",
            "knew", "found", "thought", "told", "felt", "left", "kept", "put", "set", "let",
            // Everyday conversational & common words
            "hello", "hi", "hey", "bye", "thanks", "thank", "please", "sorry", "yes", "yeah",
            "okay", "ok", "sure", "maybe", "great", "awesome", "nice", "cool", "love", "happy",
            "right", "wrong", "here", "where", "why", "much", "many", "more", "very", "really",
            "still", "never", "always", "sometimes", "often", "again", "today", "tomorrow", "yesterday", "tonight",
            "morning", "afternoon", "evening", "night", "week", "weekend", "month", "world", "home", "house",
            "far", "near", "close", "open", "fast", "slow", "high", "low", "big", "small",
            "long", "short", "wide", "tall", "old", "young", "hot", "cold", "warm", "wet",
            "dry", "hard", "soft", "easy", "dark", "light", "bright", "loud", "quiet", "clean",
            "dirty", "full", "empty", "heavy", "free", "busy", "ready", "safe", "strong", "weak",
            "kind", "mean", "rich", "poor", "sick", "fine", "bad", "sad", "mad", "glad",
            "fun", "funny", "cute", "pretty", "ugly", "smart", "dumb", "real", "fake", "true",
            "false", "best", "better", "worse", "worst", "same", "different", "next", "last", "early",
            "late", "soon", "ago", "later", "already", "almost", "enough", "quite", "probably", "actually",
            // Colors
            "blue", "red", "green", "yellow", "orange", "purple", "pink", "black", "white", "gray",
            "grey", "brown", "gold", "silver",
            // Numbers & quantities
            "zero", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "hundred",
            "thousand", "million", "half", "both", "few", "each", "every", "another", "several", "many",
            // Family, people, animals
            "man", "woman", "boy", "girl", "kid", "kids", "child", "children", "baby", "mom",
            "dad", "mother", "father", "brother", "sister", "son", "daughter", "husband", "wife", "friend",
            "friends", "family", "guy", "person", "team", "group", "boss", "teacher", "student", "doctor",
            "dog", "cat", "bird", "fish", "horse", "cow", "pig", "bear", "lion", "tiger",
            "wolf", "fox", "duck", "chicken", "mouse", "rabbit", "monkey", "panda", "pet", "animal",
            // Food & drink
            "food", "water", "coffee", "tea", "milk", "juice", "beer", "wine", "drink", "eat",
            "ate", "breakfast", "lunch", "dinner", "snack", "pizza", "burger", "bread", "rice", "noodles",
            "pasta", "salad", "soup", "meat", "beef", "pork", "egg", "eggs", "cheese", "butter",
            "apple", "banana", "cake", "cookie", "ice", "cream", "sugar", "salt", "sweet", "spicy",
            // Places, travel, nature
            "place", "room", "bed", "door", "window", "wall", "floor", "table", "chair", "kitchen",
            "school", "office", "store", "shop", "market", "park", "beach", "city", "town", "country",
            "street", "road", "bridge", "car", "bus", "train", "plane", "bike", "boat", "ship",
            "trip", "travel", "drive", "ride", "walk", "run", "fly", "swim", "sun", "moon",
            "star", "sky", "cloud", "rain", "snow", "wind", "fire", "earth", "sea", "ocean",
            "river", "lake", "tree", "flower", "grass", "rock", "hill", "mountain", "weather", "air",
            // Body & health
            "head", "face", "eye", "eyes", "ear", "nose", "mouth", "hair", "hand", "hands",
            "arm", "leg", "foot", "feet", "heart", "mind", "body", "blood", "pain", "hurt",
            "sleep", "wake", "dream", "tired", "hungry", "thirsty", "health", "gym", "workout",
            // Tech & keyboard
            "phone", "call", "text", "message", "email", "number", "name", "word", "words", "letter",
            "app", "apps", "android", "google", "samsung", "system", "screen", "button", "settings", "update",
            "version", "computer", "laptop", "tablet", "keyboard", "mouse", "cursor", "space", "spacebar", "slide",
            "swipe", "glide", "type", "typing", "click", "tap", "drag", "scroll", "zoom", "resize",
            "stretch", "squeeze", "internet", "wifi", "online", "offline", "website", "link", "file", "folder",
            "video", "music", "song", "photo", "picture", "camera", "game", "book", "movie", "show",
            "code", "coding", "bug", "bugs", "fix", "fixed", "fixing", "test", "testing", "data",
            // Verbs & actions
            "help", "need", "start", "stop", "play", "watch", "read", "write", "send", "check",
            "find", "tell", "ask", "answer", "talk", "speak", "listen", "hear", "heard", "wait",
            "meet", "met", "leave", "stay", "keep", "hold", "held", "turn", "move", "live",
            "change", "try", "tried", "feel", "seem", "mean", "meant", "might", "should", "must",
            "buy", "bought", "sell", "sold", "pay", "paid", "spend", "spent", "cost", "price",
            "money", "cash", "card", "bank", "job", "win", "won", "lose", "lost", "fall",
            "fell", "cut", "hit", "break", "broke", "build", "built", "catch", "caught", "choose",
            "draw", "wear", "wore", "bring", "brought", "begin", "began", "finish", "finished", "forget",
            "forgot", "remember", "believe", "understand", "learn", "learned", "study", "teach", "grow", "grew",
            "hide", "push", "pull", "throw", "drop", "pick", "save", "saved", "remove", "removed",
            "delete", "deleted", "add", "added", "edit", "copy", "paste", "share", "search", "login",
            "happen", "happened", "continue", "follow", "create", "stand", "sit", "sat", "laugh", "cry",
            "smile", "kiss", "hug", "fight", "kill", "die", "died", "born", "miss", "missed",
            "hope", "wish", "care", "worry", "trust", "hate", "enjoy", "prefer", "agree", "decide",
            // Abstract nouns & connectors
            "thing", "things", "something", "anything", "nothing", "everything", "someone", "anyone", "everyone", "nobody",
            "problem", "question", "idea", "point", "reason", "result", "part", "side", "case", "fact",
            "state", "power", "service", "company", "business", "program", "project", "design", "plan", "goal",
            "order", "list", "note", "notes", "story", "news", "history", "art", "science", "math",
            "truth", "lie", "joke", "luck", "chance", "choice", "change", "level", "rate", "speed",
            "size", "shape", "color", "sound", "voice", "noise", "smell", "taste", "touch", "sense",
            "minute", "minutes", "hour", "hours", "second", "seconds", "moment", "age", "life", "death",
            "war", "peace", "law", "rule", "rules", "right", "rights", "freedom", "future", "past",
            "together", "around", "between", "through", "without", "within", "before", "during", "until", "since",
            "under", "above", "behind", "across", "against", "towards", "away", "inside", "outside", "else",
            "however", "though", "although", "whether", "while", "unless", "instead", "especially", "usually", "definitely",
            "simply", "quickly", "slowly", "easily", "exactly", "clearly", "directly", "finally", "recently", "suddenly",
            "bar", "jar", "box", "bag", "cup", "hat", "key", "map", "pen", "top", "end", "bit", "lot", "set", "fit"
        ).distinct()

        private val WORD_RANK: Map<String, Int> = LEXICON.withIndex().associate { (i, w) -> w.lowercase() to i }
    }
}
