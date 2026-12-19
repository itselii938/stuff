package com.eli.email

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "email_accounts")
data class EmailAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val email: String,
    val encryptedPassword: String,
    val imapHost: String,
    val imapPort: Int,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpStartTls: Boolean
)

@Entity(tableName = "email_messages")
data class EmailMessageEntity(
    @PrimaryKey val key: String, // "$accountId:$folder:$uid"
    val accountId: Long,
    val folder: String,
    val uid: Long,
    val fromAddr: String,
    val toAddr: String,
    val subject: String,
    val snippet: String,
    val body: String,
    val dateMs: Long,
    val isRead: Boolean,
    val isStarred: Boolean,
    val previousFolder: String = "",
    val ccAddr: String = "",
    val attachmentsJson: String = ""
)

@Entity(tableName = "email_drafts")
data class EmailDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val toAddr: String,
    val ccAddr: String = "",
    val subject: String,
    val body: String,
    val attachmentsJson: String = "",
    val updatedAt: Long
)

@Dao
interface EmailDao {
    @Query("SELECT * FROM email_accounts ORDER BY id ASC")
    fun observeAccounts(): Flow<List<EmailAccountEntity>>

    @Query("SELECT * FROM email_accounts ORDER BY id ASC")
    suspend fun getAccounts(): List<EmailAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: EmailAccountEntity): Long

    @Query("DELETE FROM email_accounts WHERE id = :id")
    suspend fun deleteAccountRow(id: Long)

    @Query("DELETE FROM email_messages WHERE accountId = :accountId")
    suspend fun deleteMessagesForAccount(accountId: Long)

    @Query("DELETE FROM email_drafts WHERE accountId = :accountId")
    suspend fun deleteDraftsForAccount(accountId: Long)

    @Transaction
    suspend fun deleteAccount(id: Long) {
        deleteMessagesForAccount(id)
        deleteDraftsForAccount(id)
        deleteAccountRow(id)
    }

    @Query("SELECT * FROM email_messages WHERE accountId = :accountId AND folder = :folder ORDER BY dateMs DESC, uid DESC")
    fun observeFolder(accountId: Long, folder: String): Flow<List<EmailMessageEntity>>

    @Query("SELECT * FROM email_messages WHERE accountId = :accountId AND isStarred = 1 AND folder != 'Trash' ORDER BY dateMs DESC")
    fun observeStarred(accountId: Long): Flow<List<EmailMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<EmailMessageEntity>)

    @Query("UPDATE email_messages SET isRead = :read WHERE key = :key")
    suspend fun setRead(key: String, read: Boolean)

    @Query("UPDATE email_messages SET isStarred = :starred WHERE key = :key")
    suspend fun setStarred(key: String, starred: Boolean)

    @Query("UPDATE email_messages SET folder = 'Trash', previousFolder = :previousFolder WHERE key = :key")
    suspend fun moveToTrash(key: String, previousFolder: String)

    @Query("UPDATE email_messages SET folder = :targetFolder, previousFolder = '' WHERE key = :key")
    suspend fun restoreFromTrash(key: String, targetFolder: String)

    @Query("DELETE FROM email_messages WHERE key = :key")
    suspend fun deleteMessage(key: String)

    @Query("SELECT * FROM email_drafts WHERE accountId = :accountId ORDER BY updatedAt DESC")
    fun observeDrafts(accountId: Long): Flow<List<EmailDraftEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDraft(draft: EmailDraftEntity): Long

    @Query("DELETE FROM email_drafts WHERE id = :id")
    suspend fun deleteDraft(id: Long)
}

@Database(
    entities = [EmailAccountEntity::class, EmailMessageEntity::class, EmailDraftEntity::class],
    version = 2,
    exportSchema = false
)
abstract class EmailDatabase : RoomDatabase() {
    abstract fun dao(): EmailDao

    companion object {
        @Volatile
        private var INSTANCE: EmailDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE email_messages ADD COLUMN previousFolder TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE email_messages ADD COLUMN ccAddr TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE email_messages ADD COLUMN attachmentsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS email_drafts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        accountId INTEGER NOT NULL,
                        toAddr TEXT NOT NULL,
                        ccAddr TEXT NOT NULL DEFAULT '',
                        subject TEXT NOT NULL,
                        body TEXT NOT NULL,
                        attachmentsJson TEXT NOT NULL DEFAULT '',
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun get(context: Context): EmailDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                EmailDatabase::class.java,
                "stuff_email.db"
            ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
        }
    }
}
