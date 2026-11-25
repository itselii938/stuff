package com.eli.thekeyboard.ime

import android.view.inputmethod.EditorInfo
import com.eli.thekeyboard.layout.ImeActionType
import com.eli.thekeyboard.layout.InputVariationMode
import java.text.BreakIterator

/**
 * Pure text and EditorInfo helpers for grapheme-cluster deletion, word deletion,
 * selection case cycling, double-space period validation, and EditorInfo inspection.
 */
object TextOperator {

    data class EditorInspection(
        val variation: InputVariationMode,
        val actionType: ImeActionType,
        val actionId: Int,
        val performActionOnEnter: Boolean,
        val isPasswordOrNoSuggestions: Boolean,
        val isIncognito: Boolean
    )

    /**
     * Computes the exact number of UTF-16 code units in the last user-perceived character
     * (Extended Grapheme Cluster) of [textBeforeCursor] using [BreakIterator.getCharacterInstance].
     * Ensures surrogate pairs (😀) and complex ZWJ emojis (👨‍👩‍👧‍👦, 🏳️‍🌈) are deleted as a single unit.
     */
    fun lastGraphemeClusterLength(textBeforeCursor: CharSequence?): Int {
        if (textBeforeCursor.isNullOrEmpty()) return 1
        val str = textBeforeCursor.toString()
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(str)
        val end = bi.last()
        val prev = bi.previous()
        return if (prev != BreakIterator.DONE && end > prev) {
            end - prev
        } else {
            1
        }
    }

    /**
     * Computes the number of UTF-16 code units to delete for a "delete previous word" action
     * (including trailing whitespace before the cursor).
     */
    fun lastWordDeleteLength(textBeforeCursor: CharSequence?): Int {
        if (textBeforeCursor.isNullOrEmpty()) return 1
        val str = textBeforeCursor.toString()
        var idx = str.length
        // Skip trailing whitespace
        while (idx > 0 && str[idx - 1].isWhitespace()) {
            idx--
        }
        if (idx == 0) return str.length
        // If last non-space char is punctuation, delete consecutive punctuation
        if (!str[idx - 1].isLetterOrDigit()) {
            while (idx > 0 && !str[idx - 1].isLetterOrDigit() && !str[idx - 1].isWhitespace()) {
                idx--
            }
            return (str.length - idx).coerceAtLeast(1)
        }
        // Delete back to start of word
        while (idx > 0 && (str[idx - 1].isLetterOrDigit() || str[idx - 1] == '\'' || str[idx - 1] == '’')) {
            idx--
        }
        return (str.length - idx).coerceAtLeast(1)
    }

    /**
     * Cycles selected text through `lowercase` -> `Title Case` -> `UPPERCASE`.
     */
    fun cycleCase(selected: String): String {
        if (selected.isEmpty()) return selected
        val hasLetters = selected.any { it.isLetter() }
        if (!hasLetters) return selected
        val isAllLower = selected.all { !it.isLetter() || it.isLowerCase() }
        val isAllUpper = selected.all { !it.isLetter() || it.isUpperCase() }
        return when {
            isAllLower -> {
                selected.split(' ').joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { it.titlecase() }
                }
            }
            !isAllUpper -> selected.uppercase()
            else -> selected.lowercase()
        }
    }

    /**
     * Returns true if double-tapping Space should replace the trailing space with `". "` (or `"。"`).
     * Requires at least 2 characters before the cursor ending with `[letter/digit/closing-quote/paren] + ' '`.
     */
    fun shouldInsertDoubleSpacePeriod(textBeforeCursor: CharSequence?): Boolean {
        if (textBeforeCursor == null || textBeforeCursor.length < 2) return false
        val last = textBeforeCursor[textBeforeCursor.length - 1]
        val secondLast = textBeforeCursor[textBeforeCursor.length - 2]
        if (last != ' ') return false
        return secondLast.isLetterOrDigit() || secondLast in ")\"'”’）"
    }

    /**
     * Extracts the word immediately preceding the cursor (excluding trailing spaces) for context.
     */
    fun extractPreviousWord(textBeforeCursor: CharSequence?): String {
        if (textBeforeCursor.isNullOrEmpty()) return ""
        val trimmed = textBeforeCursor.toString().trimEnd()
        if (trimmed.isEmpty()) return ""
        val lastSpace = trimmed.indexOfLast { it.isWhitespace() || it in ".,!?;:，。！？；：()" }
        return if (lastSpace == -1) trimmed else trimmed.substring(lastSpace + 1)
    }

    /**
     * Parses [EditorInfo] into layout mode, action button type, and privacy flags.
     */
    fun inspectEditorInfo(info: EditorInfo?): EditorInspection {
        if (info == null) {
            return EditorInspection(
                variation = InputVariationMode.NORMAL,
                actionType = ImeActionType.ENTER,
                actionId = EditorInfo.IME_ACTION_NONE,
                performActionOnEnter = false,
                isPasswordOrNoSuggestions = false,
                isIncognito = false
            )
        }
        val inputType = info.inputType
        val cls = inputType and EditorInfo.TYPE_MASK_CLASS
        val variationBits = inputType and EditorInfo.TYPE_MASK_VARIATION
        val flags = inputType and EditorInfo.TYPE_MASK_FLAGS

        val variationMode = when (cls) {
            EditorInfo.TYPE_CLASS_PHONE -> InputVariationMode.PHONE
            EditorInfo.TYPE_CLASS_NUMBER -> {
                if ((flags and EditorInfo.TYPE_NUMBER_FLAG_DECIMAL) != 0) {
                    InputVariationMode.DECIMAL
                } else {
                    InputVariationMode.NUMBER
                }
            }
            EditorInfo.TYPE_CLASS_TEXT -> {
                when (variationBits) {
                    EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> InputVariationMode.EMAIL

                    EditorInfo.TYPE_TEXT_VARIATION_URI -> InputVariationMode.URL

                    EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
                    EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD -> InputVariationMode.PASSWORD

                    else -> InputVariationMode.NORMAL
                }
            }
            else -> InputVariationMode.NORMAL
        }

        val isNumberPassword = cls == EditorInfo.TYPE_CLASS_NUMBER &&
            variationBits == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD
        val isPassword = variationMode == InputVariationMode.PASSWORD || isNumberPassword
        val noSuggestionsFlag = (flags and EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        val isPasswordOrNoSuggestions = isPassword ||
            variationMode == InputVariationMode.EMAIL ||
            variationMode == InputVariationMode.URL ||
            noSuggestionsFlag

        val isIncognito = isPassword ||
            ((info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0)

        val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val isMultiLine = (flags and EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val rawAction = info.imeOptions and EditorInfo.IME_MASK_ACTION

        val (actionType, performAction) = if (noEnterAction || (isMultiLine && rawAction != EditorInfo.IME_ACTION_SEND)) {
            ImeActionType.ENTER to false
        } else {
            when (rawAction) {
                EditorInfo.IME_ACTION_SEARCH -> ImeActionType.SEARCH to true
                EditorInfo.IME_ACTION_SEND -> ImeActionType.SEND to true
                EditorInfo.IME_ACTION_NEXT -> ImeActionType.NEXT to true
                EditorInfo.IME_ACTION_DONE -> ImeActionType.DONE to true
                EditorInfo.IME_ACTION_GO -> ImeActionType.GO to true
                EditorInfo.IME_ACTION_PREVIOUS -> ImeActionType.PREVIOUS to true
                else -> ImeActionType.ENTER to false
            }
        }

        return EditorInspection(
            variation = variationMode,
            actionType = actionType,
            actionId = rawAction,
            performActionOnEnter = performAction,
            isPasswordOrNoSuggestions = isPasswordOrNoSuggestions,
            isIncognito = isIncognito
        )
    }
}
