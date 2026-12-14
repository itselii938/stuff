package com.yilai.ai.bluetooth

import com.yilai.ai.bluetooth.BleProtocol.AccountDevice
import com.yilai.ai.bluetooth.BleProtocol.AuthResponse
import com.yilai.ai.bluetooth.BleProtocol.ChatMessagePayload
import com.yilai.ai.bluetooth.BleProtocol.ChatSummary
import com.yilai.ai.bluetooth.BleProtocol.RemoteModelOption
import com.yilai.ai.bluetooth.BleProtocol.StoredChat
import com.yilai.ai.bluetooth.BleProtocol.UsageLimits
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the chat UI needs from a backend, so the same screens work whether the phone is talking to the
 * Mac over Bluetooth or to the `/ai` service over the internet.
 *
 * Both implementations expose identical flow names on purpose: switching transports must not change a
 * single line of UI code.
 */
interface AiTransport {

    val connectionState: StateFlow<LMStudioBleClient.ConnectionStatus>
    val isGenerating: StateFlow<Boolean>
    val pendingTokenCount: StateFlow<Int>
    val availableModels: StateFlow<List<String>>
    val remoteModelCatalog: StateFlow<List<RemoteModelOption>>
        get() = EMPTY_MODEL_CATALOG
    val connectedDeviceName: StateFlow<String?>
    val chatSummaries: StateFlow<List<ChatSummary>>
    val streamedTokens: SharedFlow<String>
    val reasoning: StateFlow<String>
    val banner: StateFlow<String?>
    val usage: StateFlow<UsageLimits?>
    val serverError: SharedFlow<String>
    val sessionExpired: SharedFlow<String>
    val turnPersisted: SharedFlow<String>
    val outputStarted: SharedFlow<Unit>

    fun onTokenConsumed()

    /**
     * Whether the machine behind this transport can reach the model provider. `null` = unknown
     * (not connected yet, or a transport that cannot tell). `false` means cloud turns have to go
     * through the worker app instead.
     */
    val upstreamOnline: StateFlow<Boolean?>

    fun startScanAndConnect()
    fun disconnect()
    fun close()

    suspend fun login(username: String, password: String): AuthResponse?
    suspend fun register(username: String, password: String): AuthResponse?
    suspend fun logout(token: String?)

    suspend fun requestChatList(token: String): List<ChatSummary>?
    suspend fun createChat(token: String, title: String? = null): ChatSummary?
    suspend fun requestMessages(token: String, chatId: String): StoredChat?
    suspend fun deleteChat(token: String, chatId: String): Boolean

    suspend fun requestDevices(token: String): List<AccountDevice>?
    suspend fun signOutDevice(token: String, deviceId: String): Boolean
    suspend fun renameDevice(token: String, deviceId: String, alias: String): String? = null

    fun resetReasoning()
    fun requestUsage(token: String?)
    fun fetchAvailableModels()
    fun fetchRemoteModelCatalog(token: String?, deviceId: String?, hasWorker: Boolean) = Unit

    fun sendPrompt(
        prompt: String,
        systemPrompt: String? = null,
        model: String? = null,
        provider: String? = null,
        messages: List<ChatMessagePayload>? = null,
        temperature: Double? = null,
        maxTokens: Int? = null,
        token: String? = null,
        chatId: String? = null,
        memoryEnabled: Boolean? = null,
        thinkingLevel: String? = "low",
        imageBase64: String? = null,
        imageMediaType: String? = null,
        imageLabel: String? = null,
        apiKey: String? = null,
        context: String? = null,
        tempChat: Boolean? = null,
        textingMode: Boolean? = null,
        peerDeviceId: String? = null,
        hasWorker: Boolean? = null,
    ): Boolean

    fun cancelGeneration()
    fun showBanner(text: String, seconds: Long = 5)
    fun dismissBanner()

    companion object {
        private val EMPTY_MODEL_CATALOG: StateFlow<List<RemoteModelOption>> =
            kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }
}
