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

@Entity(tableName = "permits")
data class PermitEntity(
    @PrimaryKey val id: String,
    val permitNo: String,
    val typeCode: String,
    val areaId: Int,
    val title: String,
    val contractor: String,
    val source: String,
    val durationHours: Int,
    val statusCode: String,
    val checkedKeysCsv: String,
    val signedBy: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val notes: String
)

@Entity(tableName = "gas_tests")
data class GasTestEntity(
    @PrimaryKey val id: String,
    val areaId: Int,
    val permitNo: String,
    val o2Percent: Double,
    val lelPercent: Double,
    val h2sPpm: Double,
    val coPpm: Double,
    val testerName: String,
    val deviceId: String,
    val timestampMs: Long,
    val levelCode: String,
    val alertsJson: String
)

@Entity(tableName = "jsa_records")
data class JsaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val areaId: Int,
    val permitNo: String,
    val stepsJson: String,
    val preparerName: String,
    val supervisorName: String,
    val signaturePath: String,
    val supervisorSignaturePath: String,
    val createdAtMs: Long
)

@Entity(tableName = "incident_reports")
data class IncidentReportEntity(
    @PrimaryKey val id: String,
    val areaId: Int,
    val typeCode: String,
    val description: String,
    val reporter: String,
    val timestampMs: Long
)

@Entity(tableName = "quiz_attempts")
data class QuizAttemptEntity(
    @PrimaryKey val id: String,
    val level: String,
    val traineeName: String,
    val score: Int,
    val total: Int,
    val percent: Int,
    val passed: Boolean,
    val timestampMs: Long,
    val certificateId: String
)

@Entity(tableName = "audit_chain")
data class AuditChainEntity(
    @PrimaryKey val id: String,
    val seq: Long,
    val timestampMs: Long,
    val actorName: String,
    val actorRole: String,
    val action: String,
    val target: String,
    val detail: String,
    val prevHash: String,
    val hash: String
)

