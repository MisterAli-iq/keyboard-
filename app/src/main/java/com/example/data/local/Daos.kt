package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipboardDao {
    @Query("SELECT * FROM clipboard_items ORDER BY isPinned DESC, timestamp DESC")
    fun observeAll(): Flow<List<ClipboardEntity>>

    @Query("SELECT * FROM clipboard_items ORDER BY isPinned DESC, timestamp DESC")
    suspend fun getAllSnapshot(): List<ClipboardEntity>

    @Query("SELECT * FROM clipboard_items WHERE text = :text LIMIT 1")
    suspend fun findByText(text: String): ClipboardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ClipboardEntity): Long

    @Update
    suspend fun update(item: ClipboardEntity)

    @Query("DELETE FROM clipboard_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM clipboard_items WHERE isPinned = 0")
    suspend fun clearUnpinned()

    @Query("DELETE FROM clipboard_items")
    suspend fun clearAll()
}

@Dao
interface IraqiWordDao {
    @Query("SELECT * FROM iraqi_words ORDER BY isFavorite DESC, frequency DESC, word ASC")
    fun observeAll(): Flow<List<IraqiWordEntity>>

    @Query("SELECT * FROM iraqi_words ORDER BY frequency DESC")
    suspend fun getAllSnapshot(): List<IraqiWordEntity>

    @Query("SELECT COUNT(*) FROM iraqi_words")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(words: List<IraqiWordEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(word: IraqiWordEntity): Long

    @Update
    suspend fun update(word: IraqiWordEntity)

    @Query("DELETE FROM iraqi_words WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PersonalWordDao {
    @Query("SELECT * FROM personal_words ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PersonalWordEntity>>

    @Query("SELECT * FROM personal_words")
    suspend fun getAllSnapshot(): List<PersonalWordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(word: PersonalWordEntity): Long

    @Update
    suspend fun update(word: PersonalWordEntity)

    @Query("DELETE FROM personal_words WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface LearnedWordDao {
    @Query("SELECT * FROM learned_words ORDER BY frequency DESC, lastUsed DESC LIMIT 5000")
    fun observeAll(): Flow<List<LearnedWordEntity>>

    @Query("SELECT * FROM learned_words WHERE language = :language ORDER BY frequency DESC, lastUsed DESC LIMIT 500")
    fun observeByLanguage(language: String): Flow<List<LearnedWordEntity>>

    @Query("SELECT * FROM learned_words ORDER BY frequency DESC, lastUsed DESC LIMIT 5000")
    suspend fun getAllSnapshot(): List<LearnedWordEntity>

    @Query("SELECT * FROM learned_words WHERE normalizedWord = :normalized AND language = :language LIMIT 1")
    suspend fun find(normalized: String, language: String): LearnedWordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LearnedWordEntity)

    @Query("DELETE FROM learned_words WHERE normalizedWord = :normalized")
    suspend fun deleteByNormalized(normalized: String)

    @Query("DELETE FROM learned_words")
    suspend fun clearAll()
}
