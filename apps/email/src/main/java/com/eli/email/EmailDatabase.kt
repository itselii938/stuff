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
    val isStarred: Boolean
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
    suspend fun deleteAccount(id: Long)

    @Query("SELECT * FROM email_messages WHERE accountId = :accountId AND folder = :folder ORDER BY dateMs DESC, uid DESC")
    fun observeFolder(accountId: Long, folder: String): Flow<List<EmailMessageEntity>>

    @Query("SELECT * FROM email_messages WHERE accountId = :accountId AND isStarred = 1 ORDER BY dateMs DESC")
    fun observeStarred(accountId: Long): Flow<List<EmailMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<EmailMessageEntity>)

    @Query("UPDATE email_messages SET isRead = :read WHERE key = :key")
    suspend fun setRead(key: String, read: Boolean)

    @Query("UPDATE email_messages SET isStarred = :starred WHERE key = :key")
    suspend fun setStarred(key: String, starred: Boolean)

    @Query("DELETE FROM email_messages WHERE key = :key")
    suspend fun deleteMessage(key: String)
}

@Database(entities = [EmailAccountEntity::class, EmailMessageEntity::class], version = 1, exportSchema = false)
abstract class EmailDatabase : RoomDatabase() {
    abstract fun dao(): EmailDao

    companion object {
        @Volatile
        private var INSTANCE: EmailDatabase? = null

        fun get(context: Context): EmailDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                EmailDatabase::class.java,
                "stuff_email.db"
            ).build().also { INSTANCE = it }
        }
    }
}
