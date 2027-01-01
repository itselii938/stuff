package com.eli.passwords

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews

class StuffAutofillService : AutofillService() {

    private data class ParsedFields(
        var usernameId: AutofillId? = null,
        var passwordId: AutofillId? = null,
        var webDomain: String? = null
    )

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val fields = ParsedFields()
        for (i in 0 until structure.windowNodeCount) {
            traverse(structure.getWindowNodeAt(i).rootViewNode, fields)
        }
        if (fields.usernameId == null && fields.passwordId == null) {
            callback.onSuccess(null)
            return
        }

        val repo = PasswordVaultRepository(applicationContext)
        val queryDomain = fields.webDomain ?: structure.activityComponent?.packageName
        val matches = runCatching { repo.findMatches(queryDomain) }.getOrDefault(emptyList())
        if (matches.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val response = FillResponse.Builder()
        for (entry in matches.take(5)) {
            val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_2).apply {
                setTextViewText(android.R.id.text1, "${entry.title} (${entry.username.ifBlank { "login" }})")
                setTextViewText(android.R.id.text2, "Stuff Passwords")
            }
            val ds = Dataset.Builder()
            fields.usernameId?.let { id ->
                if (entry.username.isNotBlank()) {
                    ds.setValue(id, AutofillValue.forText(entry.username), presentation)
                }
            }
            fields.passwordId?.let { id ->
                if (entry.password.isNotBlank()) {
                    ds.setValue(id, AutofillValue.forText(entry.password), presentation)
                }
            }
            runCatching { response.addDataset(ds.build()) }
        }

        val saveIds = listOfNotNull(fields.usernameId, fields.passwordId).toTypedArray()
        if (saveIds.isNotEmpty() && fields.passwordId != null) {
            response.setSaveInfo(
                SaveInfo.Builder(
                    SaveInfo.SAVE_DATA_TYPE_PASSWORD,
                    saveIds
                ).build()
            )
        }
        callback.onSuccess(response.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        val fields = ParsedFields()
        var userVal = ""
        var passVal = ""
        fun readValues(node: AssistStructure.ViewNode) {
            node.webDomain?.let { if (fields.webDomain == null) fields.webDomain = it }
            val hints = node.autofillHints?.joinToString(",")?.lowercase().orEmpty()
            val text = node.autofillValue?.takeIf { it.isText }?.textValue?.toString().orEmpty()
            if (isPasswordNode(node, hints) && text.isNotBlank()) passVal = text
            else if (isUsernameNode(node, hints) && text.isNotBlank()) userVal = text
            for (i in 0 until node.childCount) readValues(node.getChildAt(i))
        }
        for (i in 0 until structure.windowNodeCount) {
            readValues(structure.getWindowNodeAt(i).rootViewNode)
        }
        if (passVal.isNotBlank()) {
            val domain = fields.webDomain ?: structure.activityComponent?.packageName ?: "Saved Login"
            runCatching {
                PasswordVaultRepository(applicationContext).upsertAutofillSave(domain, userVal, passVal)
            }
        }
        callback.onSuccess()
    }

    private fun traverse(node: AssistStructure.ViewNode, out: ParsedFields) {
        node.webDomain?.let { if (out.webDomain == null) out.webDomain = it }
        val hints = node.autofillHints?.joinToString(",")?.lowercase().orEmpty()
        val id = node.autofillId
        if (id != null && node.autofillType != View.AUTOFILL_TYPE_NONE) {
            when {
                isPasswordNode(node, hints) && out.passwordId == null -> out.passwordId = id
                isUsernameNode(node, hints) && out.usernameId == null -> out.usernameId = id
            }
        }
        for (i in 0 until node.childCount) {
            traverse(node.getChildAt(i), out)
        }
    }

    private fun isPasswordNode(node: AssistStructure.ViewNode, hints: String): Boolean {
        if ("password" in hints) return true
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun isUsernameNode(node: AssistStructure.ViewNode, hints: String): Boolean {
        if ("username" in hints || "email" in hints) return true
        val hintText = node.hint?.lowercase().orEmpty()
        return "email" in hintText || "user" in hintText || "login" in hintText
    }
}
