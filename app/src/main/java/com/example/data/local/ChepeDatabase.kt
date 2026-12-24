package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ChepeDatabase : RoomDatabase() {
    abstract fun chepeDao(): ChepeDao

    companion object {
        @Volatile
        private var instance: ChepeDatabase? = null

        fun getInstance(context: Context): ChepeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ChepeDatabase::class.java,
                    "chepe_ia_database"
                ).build().also { instance = it }
            }
    }
}
