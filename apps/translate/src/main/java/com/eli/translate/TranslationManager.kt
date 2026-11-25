package com.eli.translate

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await

class TranslationManager {

    private val modelManager = RemoteModelManager.getInstance()
    private var translator: Translator? = null
    private var currentSourceLang: String? = null
    private var currentTargetLang: String? = null

    suspend fun isModelDownloaded(languageCode: String): Boolean {
        val model = TranslateRemoteModel.Builder(languageCode).build()
        return modelManager.isModelDownloaded(model).await()
    }

    fun downloadModel(languageCode: String): Task<Void> {
        val model = TranslateRemoteModel.Builder(languageCode).build()
        val conditions = DownloadConditions.Builder()
            .build()
        return modelManager.download(model, conditions)
    }

    fun getTranslator(sourceLang: String, targetLang: String): Translator {
        if (translator != null && currentSourceLang == sourceLang && currentTargetLang == targetLang) {
            return translator!!
        }

        // Close previous translator to free memory
        translator?.close()

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceLang)
            .setTargetLanguage(targetLang)
            .build()
        
        val newTranslator = Translation.getClient(options)
        translator = newTranslator
        currentSourceLang = sourceLang
        currentTargetLang = targetLang
        
        return newTranslator
    }

    fun close() {
        translator?.close()
        translator = null
    }
}
