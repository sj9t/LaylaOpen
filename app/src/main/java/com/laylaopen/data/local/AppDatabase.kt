package com.laylaopen.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CharacterEntity::class,
        SessionEntity::class,
        MessageEntity::class,
        PersonaEntity::class,
        MemoryEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun characterDao(): CharacterDao
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun personaDao(): PersonaDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        fun create(context: Context): AppDatabase =
            // Never silently wipe user chats on an upgrade. Future schema changes must come with
            // explicit Migration objects; version 1 is the initial, stable schema.
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "laylaopen.db")
                .build()
    }
}
