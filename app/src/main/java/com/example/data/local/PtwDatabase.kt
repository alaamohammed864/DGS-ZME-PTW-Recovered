package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        EquipmentEditEntity::class,
        EquipmentAddedEntity::class,
        EquipmentDeletedEntity::class,
        ModelOverrideEntity::class,
        RegisterLogEntity::class,
        CalibrationPointEntity::class,
        TrackPointEntity::class,
        CheckedChecklistEntity::class,
        AppPreferenceEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PtwDatabase : RoomDatabase() {
    abstract fun ptwDao(): PtwDao
}
