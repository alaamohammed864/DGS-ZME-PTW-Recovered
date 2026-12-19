package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "equipment_edits")
data class EquipmentEditEntity(
    @PrimaryKey val origIndex: Int,
    val pos: String,
    val tag: String,
    val desc: String,
    val areaId: Int
)

@Entity(tableName = "equipment_added")
data class EquipmentAddedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pos: String,
    val tag: String,
    val desc: String,
    val areaId: Int
)

@Entity(tableName = "equipment_deleted")
data class EquipmentDeletedEntity(
    @PrimaryKey val origIndex: Int
)

@Entity(tableName = "model_overrides")
data class ModelOverrideEntity(
    @PrimaryKey val eqIndex: Int,
    val a: Float,
    val b: Float,
    val rot: Float
)

@Entity(tableName = "register_logs")
data class RegisterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: String,
    val action: String,
    val pos: String,
    val detail: String,
    val reason: String
)

@Entity(tableName = "calibration_points")
data class CalibrationPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wx: Double,
    val wy: Double,
    val lat: Double,
    val lon: Double,
    val sortOrder: Int
)

@Entity(tableName = "track_points")
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val accMeters: Int
)

@Entity(tableName = "checked_checklists")
data class CheckedChecklistEntity(
    @PrimaryKey val itemKey: String
)

@Entity(tableName = "app_preferences")
data class AppPreferenceEntity(
    @PrimaryKey val prefKey: String,
    val prefValue: String
)
