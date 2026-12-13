package com.framecraft.ai.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [ProjectEntity::class, SceneEntity::class],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FrameCraftDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        fun create(context: Context): FrameCraftDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                FrameCraftDatabase::class.java,
                "framecraft_ai.db"
            ).build()
    }
}
