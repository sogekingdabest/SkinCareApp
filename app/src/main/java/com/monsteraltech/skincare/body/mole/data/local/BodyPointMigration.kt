package com.monsteraltech.skincare.body.mole.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Añade el lado y el punto. Los lunares que ya existían quedan sin situar: su posición no se deduce. */
object BodyPointMigration {
    val FROM_3_TO_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE moles ADD COLUMN bodySide TEXT NOT NULL DEFAULT 'unspecified'")
            db.execSQL("ALTER TABLE moles ADD COLUMN bodyPointX REAL")
            db.execSQL("ALTER TABLE moles ADD COLUMN bodyPointY REAL")
        }
    }
}
