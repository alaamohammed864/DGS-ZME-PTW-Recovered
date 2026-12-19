package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        AppPreferenceEntity::class,
        PermitEntity::class,
        GasTestEntity::class,
        JsaEntity::class,
        IncidentReportEntity::class,
        QuizAttemptEntity::class,
        AuditChainEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class PtwDatabase : RoomDatabase() {
    abstract fun ptwDao(): PtwDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `permits` (
                        `id` TEXT NOT NULL, `permitNo` TEXT NOT NULL, `typeCode` TEXT NOT NULL,
                        `areaId` INTEGER NOT NULL, `title` TEXT NOT NULL, `contractor` TEXT NOT NULL,
                        `source` TEXT NOT NULL, `durationHours` INTEGER NOT NULL, `statusCode` TEXT NOT NULL,
                        `checkedKeysCsv` TEXT NOT NULL, `signedBy` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `notes` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `gas_tests` (
                        `id` TEXT NOT NULL, `areaId` INTEGER NOT NULL, `permitNo` TEXT NOT NULL,
                        `o2Percent` REAL NOT NULL, `lelPercent` REAL NOT NULL, `h2sPpm` REAL NOT NULL,
                        `coPpm` REAL NOT NULL, `testerName` TEXT NOT NULL, `deviceId` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL, `levelCode` TEXT NOT NULL, `alertsJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `jsa_records` (
                        `id` TEXT NOT NULL, `title` TEXT NOT NULL, `areaId` INTEGER NOT NULL,
                        `permitNo` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `preparerName` TEXT NOT NULL,
                        `supervisorName` TEXT NOT NULL, `signaturePath` TEXT NOT NULL,
                        `supervisorSignaturePath` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `incident_reports` (
                        `id` TEXT NOT NULL, `areaId` INTEGER NOT NULL, `typeCode` TEXT NOT NULL,
                        `description` TEXT NOT NULL, `reporter` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `quiz_attempts` (
                        `id` TEXT NOT NULL, `level` TEXT NOT NULL, `traineeName` TEXT NOT NULL,
                        `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `percent` INTEGER NOT NULL,
                        `passed` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL, `certificateId` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )"""
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `audit_chain` (
                        `id` TEXT NOT NULL, `seq` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL,
                        `actorName` TEXT NOT NULL, `actorRole` TEXT NOT NULL, `action` TEXT NOT NULL,
                        `target` TEXT NOT NULL, `detail` TEXT NOT NULL, `prevHash` TEXT NOT NULL,
                        `hash` TEXT NOT NULL, PRIMARY KEY(`id`)
                    )"""
                )
            }
        }
    }
}
