package com.eli.sms

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class SmsLocalStateStore(
    private val stateFile: File
) {
    constructor(context: Context) : this(File(context.filesDir, "sms_local_state.json"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    @Volatile
    private var cachedState: SmsLocalState? = null

    fun load(): SmsLocalState = synchronized(lock) {
        cachedState?.let { return it }
        val loaded = if (stateFile.exists()) {
            runCatching {
                json.decodeFromString<SmsLocalState>(stateFile.readText(Charsets.UTF_8))
            }.getOrDefault(SmsLocalState())
        } else {
            SmsLocalState()
        }
        cachedState = loaded
        loaded
    }

    private fun save(state: SmsLocalState) {
        cachedState = state
        runCatching {
            stateFile.parentFile?.mkdirs()
            val tmpFile = File(stateFile.parentFile, "${stateFile.name}.tmp")
            tmpFile.writeText(json.encodeToString(state), Charsets.UTF_8)
            if (!tmpFile.renameTo(stateFile)) {
                stateFile.writeText(json.encodeToString(state), Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    fun isPinned(threadId: Long): Boolean = threadId in load().pinnedThreadIds

    fun togglePin(threadId: Long): Boolean = synchronized(lock) {
        val cur = load()
        val pinned = threadId !in cur.pinnedThreadIds
        val nextSet = if (pinned) cur.pinnedThreadIds + threadId else cur.pinnedThreadIds - threadId
        save(cur.copy(pinnedThreadIds = nextSet))
        pinned
    }

    fun isArchived(threadId: Long): Boolean = threadId in load().archivedThreadIds

    fun setArchived(threadId: Long, archived: Boolean) = synchronized(lock) {
        val cur = load()
        val nextSet = if (archived) cur.archivedThreadIds + threadId else cur.archivedThreadIds - threadId
        save(cur.copy(archivedThreadIds = nextSet))
    }

    fun isBlocked(address: String): Boolean {
        val norm = SmsFormatting.normalizePhoneForComparison(address).ifBlank { address.trim() }
        if (norm.isEmpty()) return false
        return norm in load().blockedAddresses
    }

    fun setBlocked(address: String, blocked: Boolean) = synchronized(lock) {
        val norm = SmsFormatting.normalizePhoneForComparison(address).ifBlank { address.trim() }
        if (norm.isEmpty()) return@synchronized
        val cur = load()
        val nextSet = if (blocked) cur.blockedAddresses + norm else cur.blockedAddresses - norm
        save(cur.copy(blockedAddresses = nextSet))
    }

    fun getDraft(key: String): String? = load().drafts[key]

    fun setDraft(key: String, text: String) = synchronized(lock) {
        val cur = load()
        val trimmed = text
        val nextDrafts = if (trimmed.isBlank()) {
            cur.drafts - key
        } else {
            cur.drafts + (key to trimmed)
        }
        if (nextDrafts != cur.drafts) {
            save(cur.copy(drafts = nextDrafts))
        }
    }

    fun clearDraft(key: String) = synchronized(lock) {
        val cur = load()
        if (key in cur.drafts) {
            save(cur.copy(drafts = cur.drafts - key))
        }
    }

    fun getSettings(): SmsSettings = load().settings

    fun updateSettings(transform: (SmsSettings) -> SmsSettings): SmsSettings = synchronized(lock) {
        val cur = load()
        val updated = transform(cur.settings)
        if (updated != cur.settings) {
            save(cur.copy(settings = updated))
        }
        updated
    }

    fun getBlockedAddresses(): Set<String> = load().blockedAddresses

    fun isBinned(threadId: Long): Boolean = threadId in load().binnedThreadIds

    fun moveToBin(threadId: Long, nowMs: Long = System.currentTimeMillis()) = synchronized(lock) {
        val cur = load()
        save(
            cur.copy(
                binnedThreadIds = cur.binnedThreadIds + (threadId to nowMs),
                archivedThreadIds = cur.archivedThreadIds - threadId,
                pinnedThreadIds = cur.pinnedThreadIds - threadId
            )
        )
    }

    fun restoreFromBin(threadId: Long) = synchronized(lock) {
        val cur = load()
        if (threadId in cur.binnedThreadIds) {
            save(cur.copy(binnedThreadIds = cur.binnedThreadIds - threadId))
        }
    }

    fun getBinnedThreadIds(): Set<Long> = load().binnedThreadIds.keys

    fun expiredBinnedThreadIds(nowMs: Long = System.currentTimeMillis(), days: Int = 30): List<Long> {
        val cutoff = nowMs - days * 86_400_000L
        return load().binnedThreadIds.filterValues { it <= cutoff }.keys.toList()
    }

    fun isMuted(threadId: Long): Boolean = threadId in load().mutedThreadIds

    fun toggleMute(threadId: Long): Boolean = synchronized(lock) {
        val cur = load()
        val muted = threadId !in cur.mutedThreadIds
        val nextSet = if (muted) cur.mutedThreadIds + threadId else cur.mutedThreadIds - threadId
        save(cur.copy(mutedThreadIds = nextSet))
        muted
    }

    fun isLocked(threadId: Long): Boolean = threadId in load().lockedThreadIds

    fun toggleLock(threadId: Long): Boolean = synchronized(lock) {
        val cur = load()
        val locked = threadId !in cur.lockedThreadIds
        val nextSet = if (locked) cur.lockedThreadIds + threadId else cur.lockedThreadIds - threadId
        save(cur.copy(lockedThreadIds = nextSet))
        locked
    }

    fun getReactionsMap(): Map<String, List<String>> = load().messageReactions

    fun addReaction(messageKey: String, emoji: String): Map<String, List<String>> = synchronized(lock) {
        val cur = load()
        val existing = cur.messageReactions[messageKey].orEmpty()
        if (emoji in existing) return@synchronized cur.messageReactions
        val nextMap = cur.messageReactions + (messageKey to existing + emoji)
        save(cur.copy(messageReactions = nextMap))
        nextMap
    }

    fun removeReaction(messageKey: String, emoji: String): Map<String, List<String>> = synchronized(lock) {
        val cur = load()
        val existing = cur.messageReactions[messageKey].orEmpty()
        if (emoji !in existing) return@synchronized cur.messageReactions
        val updatedList = existing - emoji
        val nextMap = if (updatedList.isEmpty()) cur.messageReactions - messageKey
        else cur.messageReactions + (messageKey to updatedList)
        save(cur.copy(messageReactions = nextMap))
        nextMap
    }

    fun toggleReaction(messageKey: String, emoji: String): Map<String, List<String>> = synchronized(lock) {
        val cur = load()
        val existing = cur.messageReactions[messageKey].orEmpty()
        val updatedList = if (emoji in existing) existing - emoji else existing + emoji
        val nextMap = if (updatedList.isEmpty()) {
            cur.messageReactions - messageKey
        } else {
            cur.messageReactions + (messageKey to updatedList)
        }
        save(cur.copy(messageReactions = nextMap))
        nextMap
    }

    fun getScheduledMessages(): List<ScheduledSmsItem> = load().scheduledMessages

    fun addScheduledMessage(item: ScheduledSmsItem): List<ScheduledSmsItem> = synchronized(lock) {
        val cur = load()
        val next = (cur.scheduledMessages + item).sortedBy { it.scheduledAtMs }
        save(cur.copy(scheduledMessages = next))
        next
    }

    fun removeScheduledMessage(id: String): List<ScheduledSmsItem> = synchronized(lock) {
        val cur = load()
        val next = cur.scheduledMessages.filterNot { it.id == id }
        if (next != cur.scheduledMessages) {
            save(cur.copy(scheduledMessages = next))
        }
        next
    }
}
