package com.comicjunction.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ManhwaEntity::class],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun manhwaDao(): ManhwaDao

    companion object {
        private const val DB_NAME = "comic_junction_private.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    // Explicit Migration(n, n + 1) required on every schema bump to protect user data.
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
