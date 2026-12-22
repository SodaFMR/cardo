package io.github.sodafmr.cardo.actions.store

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

/** What the user called an alarm or a timer, or the task of a reminder and its list. [id] is the one of its clock entry. */
@Entity(tableName = "label")
data class Label(@PrimaryKey val id: Long, val text: String, val list: String? = null)

@Entity(tableName = "note")
data class Note(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val createdAt: Long)

@Dao
interface LabelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(label: Label)

    @Query("SELECT * FROM label WHERE id = :id")
    suspend fun get(id: Long): Label?

    @Query("SELECT * FROM label")
    suspend fun all(): List<Label>

    @Query("SELECT * FROM label")
    fun observe(): Flow<List<Label>>

    @Query("DELETE FROM label WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface NoteDao {
    @Insert
    suspend fun add(note: Note): Long

    @Query("UPDATE note SET text = :text WHERE id = :id")
    suspend fun update(id: Long, text: String)

    @Query("DELETE FROM note WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("SELECT * FROM note ORDER BY createdAt DESC, id DESC")
    suspend fun all(): List<Note>

    @Query("SELECT * FROM note ORDER BY createdAt DESC, id DESC")
    fun observe(): Flow<List<Note>>
}

/** Everything with words in it, in storage that only opens once the phone has been unlocked. */
@Database(entities = [Label::class, Note::class], version = 1)
abstract class CardoDatabase : RoomDatabase() {
    abstract fun labels(): LabelDao

    abstract fun notes(): NoteDao

    companion object {
        @Volatile private var instance: CardoDatabase? = null

        /** Only after the first unlock. */
        fun get(context: Context): CardoDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, CardoDatabase::class.java, "cardo.db").build().also { instance = it }
            }

        /** For tests, which each have a phone of their own. */
        internal fun close() =
            synchronized(this) {
                instance?.close()
                instance = null
            }
    }
}
