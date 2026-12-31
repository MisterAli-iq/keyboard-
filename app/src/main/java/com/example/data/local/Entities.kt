package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "clipboard_items",
    indices = [Index(value = ["text"], unique = true)]
)
data class ClipboardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

@Entity(
    tableName = "iraqi_words",
    indices = [Index(value = ["normalizedWord"])]
)
data class IraqiWordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val normalizedWord: String,
    val meaning: String = "",
    val category: String = "يومية",
    val isFavorite: Boolean = false,
    val frequency: Int = 500,
    val isUserAdded: Boolean = false
)

@Entity(
    tableName = "personal_words",
    indices = [Index(value = ["normalizedWord"])]
)
data class PersonalWordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val normalizedWord: String,
    val shortcut: String = "",
    val category: String = "كلمات شخصية",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "learned_words",
    primaryKeys = ["normalizedWord", "language"]
)
data class LearnedWordEntity(
    val word: String,
    val normalizedWord: String,
    val language: String,
    val frequency: Int = 1,
    val lastUsed: Long = System.currentTimeMillis()
)
