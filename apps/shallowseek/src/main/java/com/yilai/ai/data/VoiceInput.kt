package com.yilai.ai.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/** On-device and online dictation for the assistant entry point. */
object VoiceInput {

    private const val TAG = "VoiceInput"
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun listen(
        context: Context,
        onPartial: (String) -> Unit = {},
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { listen(context, onPartial, onResult, onError) }
            return
        }

        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val recognitionIntent = Intent(RecognitionService.SERVICE_INTERFACE)
        val availableServices = pm.queryIntentServices(recognitionIntent, PackageManager.MATCH_ALL)
        Log.d(TAG, "queryIntentServices found: ${availableServices.map { "${it.serviceInfo.packageName}/${it.serviceInfo.name}" }}")

        // Known candidate components on Android/Samsung devices
        val candidateComponents = listOfNotNull(
            availableServices.firstOrNull()?.let {
                ComponentName(it.serviceInfo.packageName, it.serviceInfo.name)
            },
            ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"),
            ComponentName("com.google.android.tts", "com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService"),
            ComponentName("com.samsung.android.intellivoiceservice", "com.samsung.android.intellivoiceservice.asr.SpeechRecognizerService")
        )

        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying previous recogniser", e)
        }

        var newRecognizer: SpeechRecognizer? = null
        if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
            try {
                newRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                Log.d(TAG, "Created default SpeechRecogniser")
            } catch (e: Exception) {
                Log.w(TAG, "createSpeechRecogniser default failed", e)
            }
        }

        if (newRecognizer == null) {
            for (component in candidateComponents) {
                try {
                    Log.d(TAG, "Trying SpeechRecogniser with component: $component")
                    newRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext, component)
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "Failed creating recogniser for $component", e)
                }
            }
        }

        if (newRecognizer == null) {
            Log.e(TAG, "No SpeechRecognizer could be created")
            onError("Speech recognition is not available on this device")
            return
        }

        try {
            recognizer = newRecognizer
            newRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Log.d(TAG, "onReadyForSpeech")
                }

                override fun onBeginningOfSpeech() {
                    Log.d(TAG, "onBeginningOfSpeech")
                }

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    Log.d(TAG, "onEndOfSpeech")
                }

                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed"
                        SpeechRecognizer.ERROR_NETWORK -> "Network error"
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recogniser is busy"
                        SpeechRecognizer.ERROR_SERVER -> "Server error"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                        else -> "Speech recognition error ($error)"
                    }
                    Log.e(TAG, "SpeechRecognizer.onError: $error ($message)")
                    onError(message)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    Log.d(TAG, "onResults: text='$text', all=$matches")
                    if (text.isBlank()) {
                        onError("Didn't catch that")
                    } else {
                        onResult(text)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let {
                            Log.d(TAG, "onPartialResults: '$it'")
                            onPartial(it)
                        }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            newRecognizer.startListening(intent)
            Log.d(TAG, "Started listening with intent: $intent")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start speech recognition", e)
            onError("Unable to start speech recognition: ${e.message ?: "Unknown error"}")
        }
    }

    fun stop() {
        mainHandler.post {
            try {
                recognizer?.stopListening()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping recogniser", e)
            }
        }
    }

    fun release() {
        mainHandler.post {
            try {
                recognizer?.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing recogniser", e)
            }
            recognizer = null
        }
    }
}
