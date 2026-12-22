package com.monsteraltech.skincare.body.mole.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [MoleEntity::class, AnalysisEntity::class],
    version = 4,
    exportSchema = true
)
@TypeConverters(BodyRegionConverters::class)
abstract class SkinCareDatabase : RoomDatabase() {
    abstract fun moleDao(): MoleDao

    companion object {
        /** Todas, para que la app y las pruebas actualicen siempre por el mismo camino. */
        val MIGRATIONS = arrayOf(
            ObservationMigration.FROM_1_TO_2, BodyRegionMigration.FROM_2_TO_3, BodyPointMigration.FROM_3_TO_4
        )
    }
}
