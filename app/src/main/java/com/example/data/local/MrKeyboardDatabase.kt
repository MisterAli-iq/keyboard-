package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ClipboardEntity::class,
        IraqiWordEntity::class,
        PersonalWordEntity::class,
        LearnedWordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MrKeyboardDatabase : RoomDatabase() {
    abstract fun clipboardDao(): ClipboardDao
    abstract fun iraqiWordDao(): IraqiWordDao
    abstract fun personalWordDao(): PersonalWordDao
    abstract fun learnedWordDao(): LearnedWordDao

    companion object {
        @Volatile
        private var INSTANCE: MrKeyboardDatabase? = null

        fun getInstance(context: Context): MrKeyboardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MrKeyboardDatabase::class.java,
                    "mr_keyboard_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
