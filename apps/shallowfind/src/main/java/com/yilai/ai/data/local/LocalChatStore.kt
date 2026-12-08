package com.yilai.ai.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.yilai.ai.bluetooth.BleProtocol
import java.io.File
import java.util.UUID

data class LocalStoredMessage(
    val id: String,
    val role: String,
    val content: String,
    val reasoning: String = "",
    val modelLabel: String = "",
    val timestamp: Double = 0.0,
    val isRead: Boolean = false,
)

/**
 * On-device SQLite persistence for Local Model conversations and messages.
 *
 * Stored under `filesDir/local_chats/` (excluded from Android Auto Backup) so local chats work
 * 100% offline without mutating or mixing with cloud/BLE server chat histories.
 */
class LocalChatStore(context: Context) {
    private val dbFile: File = File(File(context.filesDir, DIR_NAME).apply { mkdirs() }, DB_NAME)
    private val helper = DbHelper(context.applicationContext, dbFile.absolutePath)

    @Synchronized
    fun listChatSummaries(): List<BleProtocol.ChatSummary> {
        val db = helper.readableDatabase
        val cursor = db.rawQuery(
            """
            SELECT c.id, c.title, c.created_at, c.updated_at, COUNT(m.id) AS msg_count
            FROM local_chats c
            LEFT JOIN local_messages m ON m.chat_id = c.id
            GROUP BY c.id
            ORDER BY c.updated_at DESC
            """.trimIndent(),
            null,
        )
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        BleProtocol.ChatSummary(
                            id = c.getString(0),
                            title = c.getString(1),
                            createdAt = c.getDouble(2),
                            updatedAt = c.getDouble(3),
                            messageCount = c.getInt(4),
                        ),
                    )
                }
            }
        }
    }

    @Synchronized
    fun createChat(title: String? = null, modelId: String? = null): BleProtocol.ChatSummary {
        val now = nowEpochSeconds()
        val id = "local_${UUID.randomUUID()}"
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_CHAT_TITLE
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("id", id)
            put("title", cleanTitle)
            put("model_id", modelId ?: "")
            put("created_at", now)
            put("updated_at", now)
        }
        db.insertOrThrow("local_chats", null, values)
        return BleProtocol.ChatSummary(
            id = id,
            title = cleanTitle,
            createdAt = now,
            updatedAt = now,
            messageCount = 0,
        )
    }

    @Synchronized
    fun getChat(chatId: String): BleProtocol.StoredChat? {
        val db = helper.readableDatabase
        val summary = db.rawQuery(
            "SELECT id, title, created_at, updated_at FROM local_chats WHERE id = ? LIMIT 1",
            arrayOf(chatId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            BleProtocol.ChatSummary(
                id = c.getString(0),
                title = c.getString(1),
                createdAt = c.getDouble(2),
                updatedAt = c.getDouble(3),
                messageCount = 0,
            )
        }
        val messages = getLocalMessagesInternal(db, chatId).map { m ->
            BleProtocol.StoredMessage(
                id = m.id,
                role = m.role,
                content = m.content,
                timestamp = m.timestamp,
                isRead = m.isRead,
            )
        }
        return BleProtocol.StoredChat(
            id = summary.id,
            title = summary.title,
            createdAt = summary.createdAt,
            updatedAt = summary.updatedAt,
            messages = messages,
        )
    }

    @Synchronized
    fun getLocalMessages(chatId: String): List<LocalStoredMessage> =
        getLocalMessagesInternal(helper.readableDatabase, chatId)

    /**
     * Makes sure a chat row exists under this exact id. Cloud chats live on the server first, so
     * mirroring one locally has to reuse the server's id instead of minting a new one.
     */
    @Synchronized
    fun ensureChat(chatId: String, title: String? = null) {
        if (chatId.isBlank()) return
        val db = helper.writableDatabase
        if (chatExists(db, chatId)) return
        val now = nowEpochSeconds()
        val values = ContentValues().apply {
            put("id", chatId)
            put("title", title?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_CHAT_TITLE)
            put("model_id", "")
            put("created_at", now)
            put("updated_at", now)
        }
        runCatching { db.insertOrThrow("local_chats", null, values) }
    }

    @Synchronized
    fun appendTurn(
        chatId: String?,
        userPrompt: String,
        assistantReply: String,
        reasoning: String,
        modelLabel: String,
        modelId: String?,
        userPrompts: List<String> = emptyList(),
        userIsRead: Boolean = false,
    ): String {
        val promptsToSave = if (userPrompts.isNotEmpty()) {
            userPrompts.filter { it.isNotBlank() }
        } else if (userPrompt.isNotBlank()) {
            listOf(userPrompt)
        } else {
            emptyList()
        }
        val titleHint = promptsToSave.lastOrNull() ?: userPrompt
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val now = nowEpochSeconds()
            val resolvedChatId = chatId?.takeIf { chatExists(db, it) } ?: run {
                val created = insertChatInTx(db, suggestTitle(titleHint), modelId, now)
                created
            }

            // Update auto-title if chat was still "New chat".
            val currentTitle = queryChatTitle(db, resolvedChatId)
            val updatedTitle = if (currentTitle.isNullOrBlank() || currentTitle == DEFAULT_CHAT_TITLE) {
                suggestTitle(titleHint)
            } else {
                currentTitle
            }

            val existing = getLocalMessagesInternal(db, resolvedChatId)
            val lastAsstSeq = existing.indexOfLast { it.role == "assistant" }
            val existingTrailingUsers = existing.drop(lastAsstSeq + 1).count { it.role == "user" }
            val toInsert = if (userPrompts.isNotEmpty()) {
                promptsToSave.drop(existingTrailingUsers)
            } else {
                promptsToSave
            }
            var t = now
            for (up in toInsert) {
                insertMessageInTx(
                    db = db,
                    chatId = resolvedChatId,
                    role = "user",
                    content = up,
                    reasoning = "",
                    modelLabel = "",
                    timestamp = t,
                    isRead = userIsRead || assistantReply.isNotBlank(),
                )
                t += 0.0005
            }
            if (userIsRead || assistantReply.isNotBlank()) {
                db.execSQL(
                    "UPDATE local_messages SET is_read = 1 WHERE chat_id = ? AND role = 'user'",
                    arrayOf(resolvedChatId),
                )
            }
            if (assistantReply.isNotBlank() || reasoning.isNotBlank()) {
                insertMessageInTx(
                    db = db,
                    chatId = resolvedChatId,
                    role = "assistant",
                    content = assistantReply,
                    reasoning = reasoning,
                    modelLabel = modelLabel,
                    timestamp = now + 0.001,
                    isRead = true,
                )
            }

            val updateChat = ContentValues().apply {
                put("title", updatedTitle)
                put("updated_at", now + 0.001)
                if (!modelId.isNullOrBlank()) put("model_id", modelId)
            }
            db.update("local_chats", updateChat, "id = ?", arrayOf(resolvedChatId))
            db.setTransactionSuccessful()
            return resolvedChatId
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteChat(chatId: String): Boolean {
        val db = helper.writableDatabase
        val rows = db.delete("local_chats", "id = ?", arrayOf(chatId))
        return rows > 0
    }

    @Synchronized
    fun deleteAll() {
        val db = helper.writableDatabase
        db.delete("local_messages", null, null)
        db.delete("local_chats", null, null)
    }

    private fun getLocalMessagesInternal(db: SQLiteDatabase, chatId: String): List<LocalStoredMessage> {
        val cursor = db.rawQuery(
            """
            SELECT id, role, content, reasoning, model_label, timestamp, is_read
            FROM local_messages
            WHERE chat_id = ?
            ORDER BY seq ASC
            """.trimIndent(),
            arrayOf(chatId),
        )
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        LocalStoredMessage(
                            id = c.getString(0),
                            role = c.getString(1),
                            content = c.getString(2),
                            reasoning = c.getString(3) ?: "",
                            modelLabel = c.getString(4) ?: "",
                            timestamp = c.getDouble(5),
                            isRead = c.getInt(6) != 0,
                        ),
                    )
                }
            }
        }
    }

    private fun chatExists(db: SQLiteDatabase, chatId: String): Boolean =
        db.rawQuery("SELECT 1 FROM local_chats WHERE id = ? LIMIT 1", arrayOf(chatId)).use {
            it.moveToFirst()
        }

    private fun queryChatTitle(db: SQLiteDatabase, chatId: String): String? =
        db.rawQuery("SELECT title FROM local_chats WHERE id = ? LIMIT 1", arrayOf(chatId)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun insertChatInTx(
        db: SQLiteDatabase,
        title: String,
        modelId: String?,
        now: Double,
    ): String {
        val id = "local_${UUID.randomUUID()}"
        val values = ContentValues().apply {
            put("id", id)
            put("title", title)
            put("model_id", modelId ?: "")
            put("created_at", now)
            put("updated_at", now)
        }
        db.insertOrThrow("local_chats", null, values)
        return id
    }

    private fun insertMessageInTx(
        db: SQLiteDatabase,
        chatId: String,
        role: String,
        content: String,
        reasoning: String,
        modelLabel: String,
        timestamp: Double,
        isRead: Boolean = false,
    ) {
        val values = ContentValues().apply {
            put("id", UUID.randomUUID().toString())
            put("chat_id", chatId)
            put("role", role)
            put("content", content)
            put("reasoning", reasoning)
            put("model_label", modelLabel)
            put("timestamp", timestamp)
            put("is_read", if (isRead) 1 else 0)
        }
        db.insertOrThrow("local_messages", null, values)
    }

    private fun suggestTitle(prompt: String): String {
        val singleLine = prompt
            .replace(Regex("""\[Attached file[^\]]*\][\s\S]*"""), "")
            .replace('\n', ' ')
            .trim()
        if (singleLine.isEmpty()) return DEFAULT_CHAT_TITLE
        return if (singleLine.length <= 44) singleLine else singleLine.take(41).trimEnd() + "..."
    }

    private fun nowEpochSeconds(): Double = System.currentTimeMillis() / 1000.0

    private class DbHelper(
        context: Context,
        dbPath: String,
    ) : SQLiteOpenHelper(context, dbPath, null, DB_VERSION) {
        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE local_chats (
                    id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    model_id TEXT NOT NULL DEFAULT '',
                    created_at REAL NOT NULL,
                    updated_at REAL NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE local_messages (
                    seq INTEGER PRIMARY KEY AUTOINCREMENT,
                    id TEXT NOT NULL,
                    chat_id TEXT NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    reasoning TEXT NOT NULL DEFAULT '',
                    model_label TEXT NOT NULL DEFAULT '',
                    timestamp REAL NOT NULL,
                    is_read INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(chat_id) REFERENCES local_chats(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_local_messages_chat_seq ON local_messages(chat_id, seq)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                runCatching {
                    db.execSQL("ALTER TABLE local_messages ADD COLUMN is_read INTEGER NOT NULL DEFAULT 0")
                }
            }
        }
    }

    companion object {
        private const val DIR_NAME = "local_chats"
        private const val DB_NAME = "local_chats.db"
        private const val DB_VERSION = 2
        private const val DEFAULT_CHAT_TITLE = "New chat"
    }
}
