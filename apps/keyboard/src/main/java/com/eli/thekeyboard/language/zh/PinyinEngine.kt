package com.eli.thekeyboard.language.zh

/**
 * Chinese Simplified Pinyin (简体拼音) Input Engine.
 *
 * Implements:
 * - 410+ Mandarin syllable DAG / greedy longest-match segmentation with manual `'` separator
 * - Initial abbreviations (简拼 e.g. `nh` -> `你好`, `wsm` -> `为什么`, `zm` -> `怎么`)
 * - Fuzzy Pinyin (模糊音: z/zh, c/ch, s/sh, an/ang, en/eng, in/ing, n/l)
 * - Multi-syllable phrase synthesis + partial candidate selection (picking a prefix Hanzi advances the syllable cursor)
 * - Chinese next-word bigram predictions & full-width punctuation mapping
 */
class PinyinEngine {

    data class Candidate(
        val text: String,
        val consumedPinyinLength: Int,
        val score: Int
    )

    data class SelectionStepResult(
        val committedText: String?,
        val remainingPinyin: String,
        val preEditDisplay: String
    )

    private var rawPinyin: String = ""
    private var partiallySelectedHanzi: String = ""
    private val userPhraseBoost = mutableMapOf<String, Int>()

    val isComposing: Boolean
        get() = rawPinyin.isNotEmpty() || partiallySelectedHanzi.isNotEmpty()

    fun getRawPinyin(): String = rawPinyin

    fun reset() {
        rawPinyin = ""
        partiallySelectedHanzi = ""
    }

    fun forgetCandidate(text: String) {
        userPhraseBoost.remove(text.trim())
    }

    fun clearLearned() {
        userPhraseBoost.clear()
    }

    fun appendChar(c: Char) {
        val lower = c.lowercaseChar()
        if (lower in 'a'..'z' || (lower == '\'' && rawPinyin.isNotEmpty() && !rawPinyin.endsWith('\''))) {
            rawPinyin += lower
        }
    }

    fun backspace(): Boolean {
        if (rawPinyin.isNotEmpty()) {
            rawPinyin = rawPinyin.dropLast(1)
            return true
        }
        if (partiallySelectedHanzi.isNotEmpty()) {
            partiallySelectedHanzi = partiallySelectedHanzi.dropLast(1)
            return true
        }
        return false
    }

    fun getPreEditDisplay(): String {
        if (rawPinyin.isEmpty() && partiallySelectedHanzi.isEmpty()) return ""
        val syllables = segmentSyllables(rawPinyin)
        return partiallySelectedHanzi + syllables.joinToString("'")
    }

    /**
     * Segments continuous Pinyin into valid Mandarin syllables + trailing partial prefix.
     */
    fun segmentSyllables(input: String): List<String> {
        if (input.isEmpty()) return emptyList()
        val parts = input.split('\'').filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        for (part in parts) {
            var i = 0
            while (i < part.length) {
                var matched: String? = null
                val maxLen = minOf(6, part.length - i)
                for (len in maxLen downTo 1) {
                    val sub = part.substring(i, i + len)
                    if (sub in VALID_SYLLABLES) {
                        // Lookahead check: avoid greedy cut like "xian" -> "xian" if followed by vowel ambiguity,
                        // or "chan" + "g" when "chang" is better; longest match already favors "chang".
                        // Handle "xi'an" style split when 'a'/'e'/'o' would strand an invalid consonant:
                        val rem = part.substring(i + len)
                        if (len > 1 && rem.isNotEmpty() && !startsWithValidSyllableOrInitial(rem)) {
                            val shorter = part.substring(i, i + len - 1)
                            val remWithLast = part.substring(i + len - 1)
                            if (shorter in VALID_SYLLABLES && startsWithValidSyllableOrInitial(remWithLast)) {
                                matched = shorter
                                break
                            }
                        }
                        matched = sub
                        break
                    }
                }
                if (matched != null) {
                    result.add(matched)
                    i += matched.length
                } else {
                    // Initial consonant or partial prefix (zh, ch, sh, or single consonant)
                    if (i + 2 <= part.length && part.substring(i, i + 2) in listOf("zh", "ch", "sh")) {
                        result.add(part.substring(i, i + 2))
                        i += 2
                    } else {
                        result.add(part.substring(i, i + 1))
                        i += 1
                    }
                }
            }
        }
        return result
    }

    private fun startsWithValidSyllableOrInitial(s: String): Boolean {
        if (s.isEmpty()) return true
        for (len in minOf(6, s.length) downTo 1) {
            if (s.substring(0, len) in VALID_SYLLABLES) return true
        }
        return s[0] in "bpmfdtnlgkhjqxrzcsyw"
    }

    /**
     * Generates ranked Chinese candidates for the current Pinyin buffer.
     */
    fun getCandidates(
        fuzzyPinyin: Boolean = true,
        previousCommittedText: String = "",
        blockedSuggestions: Set<String> = emptySet()
    ): List<Candidate> {
        val clean = rawPinyin.replace("'", "")
        if (clean.isEmpty()) {
            if (previousCommittedText.isNotEmpty()) {
                val lastChar = previousCommittedText.takeLast(2)
                val nextWords = (BIGRAM_MAP[lastChar] ?: BIGRAM_MAP[previousCommittedText.takeLast(1)])
                    ?.filter { it.lowercase() !in blockedSuggestions }
                if (!nextWords.isNullOrEmpty()) {
                    return nextWords.mapIndexed { idx, w -> Candidate(w, 0, 100 - idx) }
                }
            }
            return DEFAULT_IDLE_CANDIDATES
                .filter { it.lowercase() !in blockedSuggestions }
                .mapIndexed { idx, w -> Candidate(w, 0, 50 - idx) }
        }

        val candidates = LinkedHashMap<String, Candidate>()
        fun addCandidate(text: String, consumedLen: Int, baseScore: Int) {
            if (text.lowercase() in blockedSuggestions) return
            val count = userPhraseBoost[text] ?: 0
            // Require >= 2 selections for a gentle, capped boost so 1 random tap never hijacks candidates
            val boost = if (count >= 2) ((count - 1) * 12).coerceAtMost(80) else 0
            val score = baseScore + boost
            val existing = candidates[text]
            if (existing == null || score > existing.score) {
                candidates[text] = Candidate(text, consumedLen, score)
            }
        }

        val syllables = segmentSyllables(rawPinyin)
        val rawLength = rawPinyin.length

        // 1. Exact full-string phrase matches & initial abbreviations (简拼)
        PHRASE_LEXICON[clean]?.forEachIndexed { idx, phrase ->
            addCandidate(phrase, rawLength, 1000 - idx * 10)
        }
        JIANPIN_LEXICON[clean]?.forEachIndexed { idx, phrase ->
            addCandidate(phrase, rawLength, 960 - idx * 10)
        }

        // 2. Synthesize best full-length multi-syllable composition if >= 2 syllables
        if (syllables.size >= 2) {
            val synthesized = synthesizeSentence(syllables, fuzzyPinyin)
            if (synthesized.isNotEmpty()) {
                addCandidate(synthesized, rawLength, 920)
            }
        }

        // 3. Prefix phrase matches (e.g., first 2 or 3 syllables when 3+ typed)
        if (syllables.size >= 2) {
            val twoSyllableKey = syllables.take(2).joinToString("")
            val twoConsumed = consumedLengthForSyllables(rawPinyin, 2)
            PHRASE_LEXICON[twoSyllableKey]?.forEachIndexed { idx, phrase ->
                addCandidate(phrase, twoConsumed, 850 - idx * 8)
            }
        }

        // 4. Phrase prefix completions when user is mid-typing a phrase
        if (clean.length in 2..8) {
            var prefixMatches = 0
            for ((py, phrases) in PHRASE_LEXICON) {
                if (py != clean && py.startsWith(clean)) {
                    addCandidate(phrases.first(), rawLength, 700 - prefixMatches * 5)
                    prefixMatches++
                    if (prefixMatches >= 6) break
                }
            }
        }

        // 5. Single-character candidates for the first syllable (plus fuzzy variants)
        val firstSyl = syllables.firstOrNull() ?: clean
        val firstConsumed = consumedLengthForSyllables(rawPinyin, 1)
        val firstChars = lookupSyllableChars(firstSyl, fuzzyPinyin)
        firstChars.forEachIndexed { idx, ch ->
            val score = if (syllables.size == 1) 890 - idx * 5 else 780 - idx * 4
            addCandidate(ch, firstConsumed, score)
        }

        // 6. Always offer literal raw ASCII string as fallback
        addCandidate(clean, rawLength, 10)

        return candidates.values.sortedByDescending { it.score }
    }

    /**
     * Handles tapping a candidate at [index] or with [candidate].
     * If the candidate consumes all remaining Pinyin, returns the full committed string.
     * If it only consumes a prefix of the Pinyin, appends to [partiallySelectedHanzi] and continues.
     */
    fun selectCandidate(candidate: Candidate): SelectionStepResult {
        if (rawPinyin.isEmpty()) {
            // Next-word prediction tap
            return SelectionStepResult(
                committedText = candidate.text,
                remainingPinyin = "",
                preEditDisplay = ""
            )
        }
        val consumeCount = candidate.consumedPinyinLength.coerceIn(1, rawPinyin.length)
        val remaining = rawPinyin.substring(consumeCount).trimStart('\'')
        return if (remaining.isEmpty()) {
            val fullText = partiallySelectedHanzi + candidate.text
            userPhraseBoost[fullText] = (userPhraseBoost[fullText] ?: 0) + 1
            reset()
            SelectionStepResult(
                committedText = fullText,
                remainingPinyin = "",
                preEditDisplay = ""
            )
        } else {
            partiallySelectedHanzi += candidate.text
            rawPinyin = remaining
            SelectionStepResult(
                committedText = null,
                remainingPinyin = rawPinyin,
                preEditDisplay = getPreEditDisplay()
            )
        }
    }

    private fun consumedLengthForSyllables(raw: String, count: Int): Int {
        val syllables = segmentSyllables(raw)
        if (count >= syllables.size) return raw.length
        var idx = 0
        for (i in 0 until count) {
            while (idx < raw.length && raw[idx] == '\'') idx++
            idx += syllables[i].length
        }
        while (idx < raw.length && raw[idx] == '\'') idx++
        return idx.coerceAtMost(raw.length)
    }

    private fun synthesizeSentence(syllables: List<String>, fuzzy: Boolean): String {
        val sb = StringBuilder()
        var i = 0
        while (i < syllables.size) {
            var matchedPhrase: String? = null
            for (span in minOf(4, syllables.size - i) downTo 2) {
                val key = syllables.subList(i, i + span).joinToString("")
                val phrase = PHRASE_LEXICON[key]?.firstOrNull()
                if (phrase != null) {
                    matchedPhrase = phrase
                    i += span
                    break
                }
            }
            if (matchedPhrase != null) {
                sb.append(matchedPhrase)
            } else {
                val ch = lookupSyllableChars(syllables[i], fuzzy).firstOrNull() ?: syllables[i]
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun lookupSyllableChars(syllable: String, fuzzy: Boolean): List<String> {
        val direct = SYLLABLE_CHARS[syllable]
        val results = mutableListOf<String>()
        if (direct != null) {
            results.addAll(direct.map { it.toString() })
        }
        // Prefix match if syllable is incomplete (e.g. "zh", "sh", "ch", "x")
        if (results.isEmpty()) {
            for ((syl, chars) in SYLLABLE_CHARS) {
                if (syl.startsWith(syllable)) {
                    for (c in chars.take(6)) {
                        val s = c.toString()
                        if (s !in results) results.add(s)
                    }
                    if (results.size >= 18) break
                }
            }
        }
        if (fuzzy && syllable.length >= 2) {
            for (variant in generateFuzzyVariants(syllable)) {
                SYLLABLE_CHARS[variant]?.take(8)?.forEach { c ->
                    val s = c.toString()
                    if (s !in results) results.add(s)
                }
            }
        }
        return results
    }

    private fun generateFuzzyVariants(syl: String): List<String> {
        val variants = mutableSetOf<String>()
        when {
            syl.startsWith("zh") -> variants.add("z" + syl.removePrefix("zh"))
            syl.startsWith("z") -> variants.add("zh" + syl.removePrefix("z"))
            syl.startsWith("ch") -> variants.add("c" + syl.removePrefix("ch"))
            syl.startsWith("c") -> variants.add("ch" + syl.removePrefix("c"))
            syl.startsWith("sh") -> variants.add("s" + syl.removePrefix("sh"))
            syl.startsWith("s") -> variants.add("sh" + syl.removePrefix("s"))
            syl.startsWith("n") -> variants.add("l" + syl.removePrefix("n"))
            syl.startsWith("l") -> variants.add("n" + syl.removePrefix("l"))
        }
        val baseSet = variants.toList() + syl
        for (b in baseSet) {
            when {
                b.endsWith("ang") -> variants.add(b.removeSuffix("ang") + "an")
                b.endsWith("an") -> variants.add(b.removeSuffix("an") + "ang")
                b.endsWith("eng") -> variants.add(b.removeSuffix("eng") + "en")
                b.endsWith("en") -> variants.add(b.removeSuffix("en") + "eng")
                b.endsWith("ing") -> variants.add(b.removeSuffix("ing") + "in")
                b.endsWith("in") -> variants.add(b.removeSuffix("in") + "ing")
            }
        }
        variants.remove(syl)
        return variants.toList()
    }

    companion object {
        fun mapPunctuation(mark: String, precededByDigit: Boolean = false): String {
            if (precededByDigit && (mark == "." || mark == ",")) return mark
            return when (mark) {
                "," -> "，"
                "." -> "。"
                "?" -> "？"
                "!" -> "！"
                ":" -> "："
                ";" -> "；"
                "(" -> "（"
                ")" -> "）"
                "[" -> "【"
                "]" -> "】"
                "<" -> "《"
                ">" -> "》"
                "\\" -> "、"
                "$" -> "￥"
                "^" -> "……"
                "_" -> "——"
                else -> mark
            }
        }

        private val DEFAULT_IDLE_CANDIDATES = listOf("的", "了", "我", "是", "在", "你", "好", "有", "不", "这")

        private val BIGRAM_MAP = mapOf(
            "你" to listOf("好", "们", "在", "是", "的", "干嘛", "吃了吗"),
            "我" to listOf("们", "是", "在", "的", "也", "觉得", "喜欢", "想"),
            "他" to listOf("们", "是", "的", "在", "说"),
            "你好" to listOf("吗", "呀", "啊", "很高兴"),
            "谢谢" to listOf("你", "大家", "啦", "老板"),
            "今天" to listOf("天气", "晚上", "下午", "是", "有", "吃什么"),
            "明天" to listOf("见", "早上", "去", "有", "再说"),
            "现在" to listOf("在", "去", "开始", "可以", "几点"),
            "没有" to listOf("问题", "关系", "时间", "办法", "了"),
            "什么" to listOf("时候", "意思", "地方", "东西", "情况"),
            "怎么" to listOf("样", "办", "了", "回事", "去"),
            "可以" to listOf("的", "吗", "啊", "去", "试试")
        )

        private val JIANPIN_LEXICON: Map<String, List<String>> = mapOf(
            "nh" to listOf("你好", "男孩", "南海"),
            "xx" to listOf("谢谢", "学习", "消息", "小心", "学校"),
            "wsm" to listOf("为什么"),
            "zm" to listOf("怎么", "周末", "这么"),
            "zmy" to listOf("怎么样"),
            "sm" to listOf("什么", "说明"),
            "bzd" to listOf("不知道"),
            "mwt" to listOf("没问题"),
            "mgx" to listOf("没关系"),
            "dbq" to listOf("对不起"),
            "bky" to listOf("不可以", "不用客气"),
            "bkq" to listOf("不客气"),
            "wm" to listOf("我们", "外卖", "完美"),
            "nm" to listOf("你们", "那么"),
            "tm" to listOf("他们", "她们"),
            "jt" to listOf("今天", "家庭", "交通"),
            "mt" to listOf("明天", "每天"),
            "zt" to listOf("昨天", "状态", "主题"),
            "xz" to listOf("现在", "选择", "下载"),
            "zg" to listOf("中国", "这个"),
            "zgr" to listOf("中国人"),
            "bj" to listOf("北京", "比较", "笔记"),
            "sh" to listOf("上海", "生活", "时候", "社会"),
            "gz" to listOf("工作", "广州", "关注"),
            "sz" to listOf("深圳", "甚至", "设置"),
            "sj" to listOf("手机", "时间", "世界", "睡觉", "数据"),
            "dn" to listOf("电脑"),
            "wx" to listOf("微信", "微笑"),
            "py" to listOf("朋友", "拼音"),
            "xh" to listOf("喜欢", "笑话"),
            "gx" to listOf("高兴", "关系", "感谢", "更新"),
            "kx" to listOf("开心", "科学", "可惜"),
            "ky" to listOf("可以", "开源"),
            "zd" to listOf("知道", "真的", "自动"),
            "zjd" to listOf("真的"),
            "my" to listOf("没有", "满意"),
            "yj" to listOf("已经", "意见", "研究", "眼睛"),
            "ys" to listOf("意思", "医生", "颜色", "于是"),
            "df" to listOf("地方", "对方"),
            "wt" to listOf("问题"),
            "jy" to listOf("加油", "建议", "教育"),
            "hh" to listOf("哈哈", "好好"),
            "hd" to listOf("好的", "活动", "回答"),
            "zsh" to listOf("早上好"),
            "wsh" to listOf("晚上好"),
            "wan" to listOf("晚安", "完", "玩", "万")
        )

        private val PHRASE_LEXICON: Map<String, List<String>> = mapOf(
            "nihao" to listOf("你好", "你号"),
            "nihaoma" to listOf("你好吗"),
            "woaini" to listOf("我爱你"),
            "xiexie" to listOf("谢谢", "写写"),
            "xiexieni" to listOf("谢谢你"),
            "bukeqi" to listOf("不客气"),
            "duibuqi" to listOf("对不起"),
            "meiguanxi" to listOf("没关系"),
            "meiwenti" to listOf("没问题"),
            "zaijian" to listOf("再见", "在建"),
            "zaoshanghao" to listOf("早上好"),
            "wanshanghao" to listOf("晚上好"),
            "wanan" to listOf("晚安", "万安"),
            "women" to listOf("我们", "我门"),
            "nimen" to listOf("你们"),
            "tamen" to listOf("他们", "她们", "它们"),
            "dajia" to listOf("大家"),
            "ziji" to listOf("自己"),
            "shenme" to listOf("什么"),
            "zenme" to listOf("怎么"),
            "zenmeyang" to listOf("怎么样"),
            "zenmeban" to listOf("怎么办"),
            "weishenme" to listOf("为什么"),
            "yinwei" to listOf("因为"),
            "suoyi" to listOf("所以"),
            "danshi" to listOf("但是"),
            "ruguo" to listOf("如果"),
            "suiran" to listOf("虽然"),
            "erqie" to listOf("而且"),
            "huozhe" to listOf("或者"),
            "keyi" to listOf("可以", "刻意"),
            "bukeyi" to listOf("不可以"),
            "zhidao" to listOf("知道", "指导"),
            "buzhidao" to listOf("不知道"),
            "juede" to listOf("觉得"),
            "renwei" to listOf("认为"),
            "xiwang" to listOf("希望"),
            "xihuan" to listOf("喜欢"),
            "gaoxing" to listOf("高兴"),
            "kaixin" to listOf("开心"),
            "kuaile" to listOf("快乐"),
            "xingfu" to listOf("幸福"),
            "haode" to listOf("好的"),
            "shide" to listOf("是的"),
            "meiyou" to listOf("没有"),
            "yijing" to listOf("已经"),
            "xianzai" to listOf("现在"),
            "jintian" to listOf("今天"),
            "mingtian" to listOf("明天"),
            "zuotian" to listOf("昨天"),
            "mingtianjian" to listOf("明天见"),
            "shijian" to listOf("时间", "事件", "实践"),
            "shihou" to listOf("时候"),
            "difang" to listOf("地方"),
            "dongxi" to listOf("东西"),
            "wenti" to listOf("问题"),
            "yisi" to listOf("意思"),
            "pengyou" to listOf("朋友"),
            "jiaren" to listOf("家人"),
            "laoshi" to listOf("老师"),
            "xuesheng" to listOf("学生"),
            "tongshi" to listOf("同事"),
            "zhongguo" to listOf("中国"),
            "zhongguoren" to listOf("中国人"),
            "zhongwen" to listOf("中文"),
            "yingwen" to listOf("英文"),
            "hanwen" to listOf("韩文"),
            "hanyu" to listOf("汉语", "韩语"),
            "beijing" to listOf("北京", "背景"),
            "shanghai" to listOf("上海", "伤害"),
            "guangzhou" to listOf("广州"),
            "shenzhen" to listOf("深圳"),
            " gongzuo".trim() to listOf("工作"),
            "xuexi" to listOf("学习", "信息"),
            "shenghuo" to listOf("生活"),
            "xiuxi" to listOf("休息"),
            "shuijiao" to listOf("睡觉", "水饺"),
            "chifan" to listOf("吃饭"),
            "zaofan" to listOf("早饭"),
            "wufan" to listOf("午饭"),
            "wanfan" to listOf("晚饭"),
            "haochi" to listOf("好吃"),
            "haokan" to listOf("好看"),
            "haowan" to listOf("好玩"),
            "shouji" to listOf("手机", "收集"),
            "diannao" to listOf("电脑"),
            "jianpan" to listOf("键盘"),
            "shurufa" to listOf("输入法"),
            "wangluo" to listOf("网络"),
            "weixin" to listOf("微信"),
            "xiaoxi" to listOf("消息", "休息"),
            "dianhua" to listOf("电话"),
            "zhaopian" to listOf("照片"),
            "shipin" to listOf("视频", "食品"),
            "yinyue" to listOf("音乐"),
            "dianying" to listOf("电影"),
            "youxi" to listOf("游戏"),
            "tianqi" to listOf("天气"),
            "xiayu" to listOf("下雨"),
            "jiayou" to listOf("加油"),
            "zhenbang" to listOf("真棒"),
            "lihai" to listOf("厉害"),
            "zhende" to listOf("真的"),
            "dangran" to listOf("当然"),
            "mashang" to listOf("马上"),
            "yiqi" to listOf("一起"),
            "zheli" to listOf("这里"),
            "nali" to listOf("那里", "哪里"),
            "zenmelia" to listOf("怎么了"),
            "zenmele" to listOf("怎么了"),
            "hahaha" to listOf("哈哈哈"),
            "haha" to listOf("哈哈"),
            "hehe" to listOf("呵呵"),
            "zhege" to listOf("这个"),
            "nage" to listOf("那个"),
            "zhexie" to listOf("这些"),
            "naxie" to listOf("那些"),
            "yidian" to listOf("一点"),
            "yixia" to listOf("一下"),
            "yiyang" to listOf("一样"),
            "yiding" to listOf("一定"),
            "yizhi" to listOf("一直")
        )

        private val SYLLABLE_CHARS: Map<String, String> = mapOf(
            "a" to "啊阿呵吖嗄腌锕",
            "ai" to "爱矮挨哎碍癌艾唉哀蔼",
            "an" to "安按暗岸案俺鞍氨胺厂",
            "ang" to "昂肮盎",
            "ao" to "奥澳傲熬凹敖袄懊嚣",
            "ba" to "把吧八爸拔罢巴芭扒坝霸疤",
            "bai" to "百白摆败拜柏伯佰稗",
            "ban" to "办半班般板版搬伴扮斑绊瓣",
            "bang" to "帮棒绑傍榜膀蚌邦梆",
            "bao" to "包报保抱薄宝饱暴爆剥胞堡褒雹",
            "bei" to "被北倍杯背备悲辈碑贝卑臂狈",
            "ben" to "本奔笨苯夯贲",
            "beng" to "蹦崩绷甭泵迸",
            "bi" to "比笔必币碧壁避逼鼻臂彼鄙币弊",
            "bian" to "边变便遍编辩扁贬鞭辨辫",
            "biao" to "表标彪秒婊飙俵",
            "bie" to "别憋瘪蹩",
            "bin" to "宾滨濒彬斌鬓",
            "bing" to "并病兵冰饼丙秉柄屏",
            "bo" to "博波播伯玻脖剥薄卜驳泊搏",
            "bu" to "不步部布补捕卜簿哺堡",
            "ca" to "擦拆礤",
            "cai" to "才菜采财彩猜裁材踩蔡",
            "can" to "参餐残蚕惨灿掺",
            "cang" to "藏苍舱仓沧",
            "cao" to "草操吵曹槽糙",
            "ce" to "测策侧册厕",
            "cen" to "参岑涔",
            "ceng" to "曾层蹭噌",
            "cha" to "查茶差插察叉茬刹诧",
            "chai" to "拆柴差豺钗",
            "chan" to "产单铲缠阐颤馋蝉搀",
            "chang" to "长场常唱厂尝肠敞昌倡偿",
            "chao" to "超吵炒朝潮钞嘲巢",
            "che" to "车扯彻撤池尺",
            "chen" to "趁称陈沉晨尘臣衬辰",
            "cheng" to "成城程称乘盛撑诚呈承惩秤",
            "chi" to "吃尺迟池翅持齿赤斥痴耻匙",
            "chong" to "冲重虫充宠崇涌",
            "chou" to "抽愁臭仇丑稠绸酬筹踌",
            "chu" to "出初处除厨楚触础储畜矗",
            "chua" to "歘",
            "chuai" to "揣踹搋",
            "chuan" to "穿船传串川喘椽",
            "chuang" to "床窗创闯幢疮",
            "chui" to "吹垂锤炊椎槌",
            "chun" to "春纯唇蠢醇淳椿",
            "chuo" to "戳绰啜辍",
            "ci" to "次此词刺辞慈磁赐瓷雌",
            "cong" to "从聪丛匆葱囱",
            "cou" to "凑楱辏",
            "cu" to "粗促醋簇卒蹙",
            "cuan" to "窜篡蹿攒",
            "cui" to "催脆翠粹摧衰崔淬",
            "cun" to "存村寸蹲忖",
            "cuo" to "错措搓挫撮磋",
            "da" to "大打达答搭塔沓瘩",
            "dai" to "带代待袋戴贷呆歹逮怠",
            "dan" to "但单担蛋淡胆弹旦诞氮耽",
            "dang" to "当党挡档荡铛",
            "dao" to "到道导岛倒刀盗稻蹈悼",
            "de" to "的得地德底",
            "dei" to "得",
            "den" to "扽",
            "deng" to "等灯登邓瞪凳澄",
            "di" to "地第底低弟抵滴帝递敌堤笛",
            "dia" to "嗲",
            "dian" to "点电店典垫淀殿颠掂碘",
            "diao" to "掉钓雕调吊叼刁凋",
            "die" to "爹跌叠碟蝶谍牒",
            "ding" to "定顶订钉盯丁叮鼎锭",
            "diu" to "丢铥",
            "dong" to "动懂东冬洞冻董栋咚",
            "dou" to "都斗豆逗抖陡兜痘",
            "du" to "读度毒独堵肚渡赌睹杜镀",
            "duan" to "段短断端锻缎",
            "dui" to "对队堆兑敦",
            "dun" to "顿盾蹲吨钝炖囤遁",
            "duo" to "多朵躲夺度舵剁堕踱",
            "e" to "饿哦恶鹅额俄讹娥厄扼",
            "ei" to "诶",
            "en" to "恩摁嗯",
            "eng" to "鞥",
            "er" to "而二儿耳尔饵贰迩",
            "fa" to "发法罚乏伐阀筏珐",
            "fan" to "反饭翻犯范烦番凡繁泛贩",
            "fang" to "放房防方访仿纺芳妨坊",
            "fei" to "非飞肥费废肺沸匪吠菲",
            "fen" to "分份粉奋纷粪愤芬氛酚",
            "feng" to "风封丰峰疯逢缝蜂凤奉枫",
            "fo" to "佛",
            "fou" to "否缶",
            "fu" to "服福富父夫付负副扶府复幅腐浮符肤赴腹覆赋",
            "ga" to "尬嘎咖噶",
            "gai" to "该改盖概钙溉丐",
            "gan" to "敢干感赶甘肝杆秆柑竿",
            "gang" to "刚钢港缸纲岗扛杠",
            "gao" to "高搞告糕稿膏羔镐",
            "ge" to "个各歌哥格割隔阁革胳鸽搁",
            "gei" to "给",
            "gen" to "跟根哏亘艮",
            "geng" to "更耕颈梗耿庚羹埂",
            "gong" to "工公功共供攻宫弓恭拱贡巩",
            "gou" to "够狗沟钩购构苟垢勾",
            "gu" to "古股故顾姑骨谷固孤估雇辜菇",
            "gua" to "挂刮瓜寡卦褂",
            "guai" to "怪乖拐",
            "guan" to "关管馆观惯冠贯罐灌棺",
            "guang" to "光广逛胱",
            "gui" to "贵鬼归轨规柜桂瑰跪硅闺",
            "gun" to "滚棍辊",
            "guo" to "过国果锅裹郭涡",
            "ha" to "哈蛤虾呵",
            "hai" to "还海害孩嗨亥骇骸",
            "han" to "喊汉汗寒含旱韩函焊憾罕",
            "hang" to "行航巷杭夯",
            "hao" to "好号毫豪耗浩郝嚎壕",
            "he" to "和喝合河何盒荷核贺禾褐鹤",
            "hei" to "黑嘿",
            "hen" to "很恨狠痕",
            "heng" to "横衡哼恒亨",
            "hong" to "红哄洪虹宏鸿烘轰",
            "hou" to "后候厚猴吼喉侯",
            "hu" to "湖户呼虎壶互忽糊狐胡核弧蝴蝶",
            "hua" to "话花化画滑划华哗桦",
            "huai" to "坏怀淮槐踝",
            "huan" to "换还环欢缓患幻唤宦涣",
            "huang" to "黄慌皇荒晃谎凰璜磺",
            "hui" to "会回灰挥辉汇毁慧惠绘悔贿",
            "hun" to "混婚魂昏荤浑",
            "huo" to "活火或货获伙惑祸霍豁",
            "ji" to "几己机记级极急际集计及既济寄技即吉积击激迹鸡饥辑籍",
            "jia" to "家加假价架佳甲夹嫁稼驾嘉",
            "jian" to "见件间健建坚检简减剑肩艰兼监键箭渐浅践",
            "jiang" to "讲将江降奖疆蒋酱桨匠",
            "jiao" to "叫教交角脚较觉浇胶骄焦蕉椒嚼轿",
            "jie" to "姐接节街借界解结届洁皆截竭戒阶",
            "jin" to "进近今金尽紧斤仅禁劲津锦筋巾",
            "jing" to "经静京精景警净敬镜竟惊井颈晶境径",
            "jiong" to "窘炯迥",
            "jiu" to "就九酒久旧救究舅纠揪灸",
            "ju" to "句举巨局据距剧居聚拒具俱菊橘矩",
            "juan" to "卷捐圈倦绢眷鹃",
            "jue" to "觉决绝角掘嚼诀倔爵",
            "jun" to "军君均菌俊峻骏",
            "ka" to "卡咖喀咔",
            "kai" to "开凯慨楷揩",
            "kan" to "看砍侃刊堪勘坎槛",
            "kang" to "抗康扛糠慷亢",
            "kao" to "考靠烤拷铐",
            "ke" to "可课客刻科棵颗渴壳咳克磕",
            "kei" to "剋",
            "ken" to "肯啃恳垦",
            "keng" to "坑吭铿",
            "kong" to "空孔控恐腔",
            "kou" to "口扣抠寇叩",
            "ku" to "哭苦库裤酷枯窟",
            "kua" to "夸垮跨挎胯",
            "kuai" to "快块筷会狡",
            "kuan" to "宽款髋",
            "kuang" to "况矿狂框筐旷眶",
            "kui" to "亏愧奎窥葵魁馈盔",
            "kun" to "困昆捆坤",
            "kuo" to "扩括阔廓",
            "la" to "拉啦辣蜡腊喇垃蓝",
            "lai" to "来赖莱睐籁",
            "lan" to "蓝兰烂拦篮懒览缆滥婪",
            "lang" to "浪狼廊郎朗榔",
            "lao" to "老劳牢捞涝姥酪烙",
            "le" to "了乐勒肋",
            "lei" to "累类泪雷垒勒蕾儡",
            "leng" to "冷愣棱",
            "li" to "里理力离礼李立利历丽梨例粒狸黎璃励荔",
            "lia" to "俩",
            "lian" to "连脸练联恋怜莲帘镰链",
            "liang" to "两亮量辆凉粮梁良谅晾",
            "liao" to "了聊料疗辽僚撩缭燎",
            "lie" to "列裂猎劣烈咧",
            "lin" to "林临邻淋麟磷鳞吝赁",
            "ling" to "另领零铃灵龄岭凌玲菱",
            "liu" to "六留流刘柳溜硫瘤榴",
            "lo" to "咯",
            "long" to "龙笼聋隆拢垄珑",
            "lou" to "楼漏露搂陋娄篓",
            "lu" to "路露录鹿陆炉卢鲁芦颅碌",
            "lv" to "绿率旅律虑驴吕侣履缕",
            "luan" to "乱卵峦孪鸾",
            "lue" to "略掠",
            "lun" to "论轮伦沦仑抡",
            "luo" to "落罗络骆萝锣箩骡裸",
            "ma" to "吗妈马嘛麻骂抹码玛蚂",
            "mai" to "买卖麦迈埋脉",
            "man" to "满慢漫瞒曼蛮馒蔓",
            "mang" to "忙盲茫芒氓莽",
            "mao" to "猫毛帽冒贸矛貌茅锚",
            "me" to "么麽",
            "mei" to "没每美妹梅煤霉眉媒枚玫",
            "men" to "们门闷扪焖",
            "meng" to "梦猛蒙盟萌朦孟",
            "mi" to "米密迷蜜秘眯谜弥觅泌",
            "mian" to "面棉免眠绵缅勉腼",
            "miao" to "秒猫妙庙苗描瞄渺",
            "mie" to "灭蔑咩篾",
            "min" to "民敏皿闽悯抿",
            "ming" to "名明命鸣铭冥茗",
            "miu" to "谬",
            "mo" to "摸磨模末墨默莫漠抹魔沫膜",
            "mou" to "某谋牟眸",
            "mu" to "目母木亩幕牧慕墓穆姆牡",
            "na" to "那拿哪纳娜呐钠",
            "nai" to "奶耐奈乃氖",
            "nan" to "难男南楠喃",
            "nang" to "囊囔",
            "nao" to "脑闹恼挠瑙淖",
            "ne" to "呢哪呐",
            "nei" to "内哪馁",
            "nen" to "嫩恁",
            "neng" to "能弄",
            "ni" to "你泥拟逆呢妮腻匿溺",
            "nian" to "年念粘捻碾廿黏",
            "niang" to "娘酿",
            "niao" to "鸟尿袅",
            "nie" to "捏聂孽蹑镊镍",
            "nin" to "您恁",
            "ning" to "宁凝拧柠泞",
            "niu" to "牛扭纽钮拗",
            "nong" to "弄农浓脓",
            "nou" to "耨",
            "nu" to "怒努奴弩",
            "nv" to "女铝",
            "nuan" to "暖",
            "nue" to "虐疟",
            "nuo" to "诺挪懦糯娜",
            "o" to "哦噢喔",
            "ou" to "偶欧呕鸥藕区殴",
            "pa" to "怕爬趴啪帕琶葩",
            "pai" to "派排拍牌迫徘湃",
            "pan" to "盘判盼叛攀畔潘",
            "pang" to "旁胖乓螃庞",
            "pao" to "跑泡炮抛袍咆疱",
            "pei" to "陪配赔佩培沛胚",
            "pen" to "盆喷",
            "peng" to "朋碰捧棚蓬膨烹鹏",
            "pi" to "批皮披匹脾疲屁劈譬啤匹",
            "pian" to "片篇骗偏便扁翩",
            "piao" to "票飘漂瓢朴瞟",
            "pie" to "撇瞥苤",
            "pin" to "品贫聘拼频嫔",
            "ping" to "平瓶评苹凭萍屏乒",
            "po" to "破坡泼婆迫泊魄珀",
            "pou" to "剖裒",
            "pu" to "铺普葡朴仆扑蒲堡瀑曝",
            "qi" to "起七其期气奇齐器骑旗企妻戚岂祈启祺",
            "qia" to "恰掐洽卡",
            "qian" to "前钱千签浅欠牵潜迁谦遣谴铅",
            "qiang" to "强枪墙抢腔呛锵蔷",
            "qiao" to "桥瞧敲巧悄雀翘乔侨鞘",
            "qie" to "切且窃茄怯锲",
            "qin" to "亲琴侵勤钦擒寝芹",
            "qing" to "请轻清青情晴庆倾顷卿氢",
            "qiong" to "穷琼穹",
            "qiu" to "球秋求丘囚邱龟蚯",
            "qu" to "去取区趣曲驱屈娶渠躯",
            "quan" to "全劝圈拳犬泉券权痊",
            "que" to "却缺确雀瘸鹊炔",
            "qun" to "群裙麇",
            "ran" to "然染燃冉髯",
            "rang" to "让嚷壤攘瓤",
            "rao" to "绕扰饶娆",
            "re" to "热惹喏",
            "ren" to "人认任忍刃仁韧妊",
            "reng" to "仍扔",
            "ri" to "日",
            "rong" to "容绒融荣溶蓉冗戎",
            "rou" to "肉柔揉蹂",
            "ru" to "如入乳辱儒汝褥蠕",
            "ruan" to "软阮蠕",
            "rui" to "瑞锐蕊睿",
            "run" to "润闰",
            "ruo" to "若弱偌",
            "sa" to "撒洒萨卅",
            "sai" to "赛塞腮鳃",
            "san" to "三散伞叁",
            "sang" to "嗓丧桑",
            "sao" to "扫嫂骚臊",
            "se" to "色涩瑟塞",
            "sen" to "森",
            "seng" to "僧",
            "sha" to "杀沙傻纱刹砂鲨霎",
            "shai" to "晒筛色",
            "shan" to "山闪衫善扇删杉珊擅膳",
            "shang" to "上商伤尚赏裳晌",
            "shao" to "少烧哨勺稍梢韶芍",
            "she" to "社射蛇设舌舍涉摄赦",
            "shei" to "谁",
            "shen" to "什深身神伸审婶甚慎渗肾",
            "sheng" to "生声省升胜绳剩圣盛牲甥",
            "shi" to "是时十事市师石使史式识世实食室始示士势湿诗失狮施适",
            "shou" to "手受收首瘦售授兽寿守",
            "shu" to "书树数熟输叔舒鼠属术束述蜀薯曙",
            "shua" to "刷耍唰",
            "shuai" to "摔帅甩衰蟀",
            "shuan" to "拴栓涮",
            "shuang" to "双爽霜孀",
            "shui" to "水睡谁税",
            "shun" to "顺允瞬舜",
            "shuo" to "说硕烁朔勺",
            "si" to "四死丝撕私思司斯食寺似饲",
            "song" to "送松耸宋颂诵怂",
            "sou" to "搜艘擞嗽叟",
            "su" to "素速苏俗塑宿诉肃粟酥",
            "suan" to "算酸蒜",
            "sui" to "岁随碎虽穗遂髓祟",
            "sun" to "孙损笋隼",
            "suo" to "所缩锁索琐梭唆",
            "ta" to "他她它踏塔塌拓獭",
            "tai" to "太台抬态胎泰苔汰",
            "tan" to "谈弹毯探叹摊贪滩坛檀痰",
            "tang" to "汤糖躺堂趟烫塘唐棠膛",
            "tao" to "跑套讨逃桃掏淘涛萄",
            "te" to "特忑忒",
            "teng" to "疼腾藤誊",
            "ti" to "提题体替踢梯蹄啼惕屉",
            "tian" to "天田填甜添舔恬",
            "tiao" to "条跳挑调迢笤",
            "tie" to "铁贴帖餮",
            "ting" to "听停挺厅亭艇廷庭",
            "tong" to "同通痛铜桶筒童统桐瞳",
            "tou" to "头投偷透骰",
            "tu" to "土图兔涂吐突徒屠凸秃",
            "tuan" to "团湍疃",
            "tui" to "推腿退蜕颓褪",
            "tun" to "吞屯臀豚",
            "tuo" to "脱拖托妥陀驼椭唾",
            "wa" to "挖哇蛙娃瓦洼袜",
            "wai" to "外歪崴",
            "wan" to "完万晚碗玩弯湾丸挽顽腕",
            "wang" to "往望王忘网汪亡妄枉旺",
            "wei" to "为位未围喂微味尾维卫委威唯伟伪谓慰胃",
            "wen" to "问文闻稳温吻蚊纹瘟",
            "weng" to "翁嗡瓮",
            "wo" to "我握窝卧沃涡蜗斡",
            "wu" to "五无屋物舞午伍吴误雾污乌恶悟武侮",
            "xi" to "西洗细吸喜系习席戏惜希息悉析夕牺袭媳膝",
            "xia" to "下夏吓瞎虾匣霞辖峡狭",
            "xian" to "先现线县显险鲜闲贤仙嫌掀咸献弦",
            "xiang" to "想向象像香响箱乡相享项降详祥巷",
            "xiao" to "小笑校消效销晓孝肖削宵箫啸",
            "xie" to "写些谢鞋斜血胁谐携泄蟹歇",
            "xin" to "新心信辛欣薪锌寻衅",
            "xing" to "行星姓兴形醒幸性刑型杏腥",
            "xiong" to "熊胸兄雄凶匈汹",
            "xiu" to "修休袖秀羞锈嗅绣宿",
            "xu" to "许须需续虚序畜叙蓄恤絮",
            "xuan" to "选悬宣旋玄轩喧绚",
            "xue" to "学雪血靴穴削薛",
            "xun" to "寻训迅讯旬循询巡逊熏",
            "ya" to "呀压牙押鸭雅亚涯芽鸦衙",
            "yan" to "眼烟盐言演严沿厌燕颜研验延掩宴岩炎",
            "yang" to "样羊阳养洋仰央痒杨扬氧秧",
            "yao" to "要药摇咬腰邀耀谣遥窑尧",
            "ye" to "也夜业叶爷野页液椰咽哗",
            "yi" to "一以已衣意医易义益亿议依移艺仪疑役翼译椅蚁",
            "yin" to "因引印银音饮阴隐姻吟瘾",
            "ying" to "应影英营迎硬赢鹰映蝇盈樱",
            "yo" to "哟唷",
            "yong" to "用永拥勇涌泳庸佣踊",
            "you" to "有又由友右油游优幼忧邮诱犹幽",
            "yu" to "与于鱼雨语育遇玉域欲狱愈渔予羽誉宇豫",
            "yuan" to "远元原员圆院愿源缘怨猿苑",
            "yue" to "月越约跃阅乐岳悦曰钥",
            "yun" to "云运允晕孕匀韵陨蕴",
            "za" to "杂砸咋匝扎",
            "zai" to "在再灾载栽宰仔",
            "zan" to "咱赞暂攒簪",
            "zang" to "脏葬藏赃",
            "zao" to "早造澡糟枣灶燥躁藻",
            "ze" to "则责择泽侧咋",
            "zei" to "贼",
            "zen" to "怎谮",
            "zeng" to "增曾赠憎综",
            "zha" to "扎炸渣闸眨榨乍诈栅",
            "zhai" to "摘债宅窄斋寨",
            "zhan" to "站占战展沾粘毡瞻斩盏",
            "zhang" to "张章长丈帐涨掌障仗樟",
            "zhao" to "找着照招罩爪赵朝嘲沼",
            "zhe" to "这着者折哲浙遮蔗辙",
            "zhei" to "这",
            "zhen" to "真针阵镇震枕珍振侦诊",
            "zheng" to "正整争证政征挣症郑蒸睁",
            "zhi" to "只之知直指制支治织纸志质值职致智止枝汁脂蜘蛛",
            "zhong" to "中种重钟终众肿忠仲衷",
            "zhou" to "周州粥舟洲骤轴肘咒昼",
            "zhu" to "住主猪竹煮祝著助珠株筑柱嘱贮",
            "zhua" to "抓爪",
            "zhuai" to "拽转",
            "zhuan" to "转专砖赚撰篆",
            "zhuang" to "装撞庄壮状桩妆",
            "zhui" to "追坠缀锥赘",
            "zhun" to "准谆",
            "zhuo" to "捉桌着啄拙灼浊镯",
            "zi" to "字自子紫资姿滋仔咨询",
            "zong" to "总纵宗综棕踪鬃",
            "zou" to "走奏揍邹",
            "zu" to "组足族租祖阻卒诅",
            "zuan" to "钻纂攥",
            "zui" to "最嘴醉罪堆",
            "zun" to "尊遵樽",
            "zuo" to "做作坐座左昨佐琢"
        )

        val VALID_SYLLABLES: Set<String> = SYLLABLE_CHARS.keys
    }
}
