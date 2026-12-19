package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PtwDao {
    // Reactive Flows
    @Query("SELECT * FROM equipment_edits ORDER BY origIndex ASC")
    fun observeEquipmentEdits(): Flow<List<EquipmentEditEntity>>

    @Query("SELECT * FROM equipment_added ORDER BY id ASC")
    fun observeEquipmentAdded(): Flow<List<EquipmentAddedEntity>>

    @Query("SELECT * FROM equipment_deleted ORDER BY origIndex ASC")
    fun observeEquipmentDeleted(): Flow<List<EquipmentDeletedEntity>>

    @Query("SELECT * FROM model_overrides ORDER BY eqIndex ASC")
    fun observeModelOverrides(): Flow<List<ModelOverrideEntity>>

    @Query("SELECT * FROM register_logs ORDER BY id ASC")
    fun observeRegisterLogs(): Flow<List<RegisterLogEntity>>

    @Query("SELECT * FROM calibration_points ORDER BY sortOrder ASC, id ASC")
    fun observeCalibrationPoints(): Flow<List<CalibrationPointEntity>>

    @Query("SELECT * FROM track_points ORDER BY id ASC")
    fun observeTrackPoints(): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM checked_checklists")
    fun observeCheckedChecklists(): Flow<List<CheckedChecklistEntity>>

    @Query("SELECT * FROM app_preferences")
    fun observePreferences(): Flow<List<AppPreferenceEntity>>

    // One-shot reads
    @Query("SELECT * FROM equipment_edits ORDER BY origIndex ASC")
    suspend fun getAllEquipmentEdits(): List<EquipmentEditEntity>

    @Query("SELECT * FROM equipment_added ORDER BY id ASC")
    suspend fun getAllEquipmentAdded(): List<EquipmentAddedEntity>

    @Query("SELECT * FROM equipment_deleted ORDER BY origIndex ASC")
    suspend fun getAllEquipmentDeleted(): List<EquipmentDeletedEntity>

    @Query("SELECT * FROM model_overrides ORDER BY eqIndex ASC")
    suspend fun getAllModelOverrides(): List<ModelOverrideEntity>

    @Query("SELECT * FROM register_logs ORDER BY id ASC")
    suspend fun getAllRegisterLogs(): List<RegisterLogEntity>

    @Query("SELECT * FROM calibration_points ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllCalibrationPoints(): List<CalibrationPointEntity>

    @Query("SELECT * FROM track_points ORDER BY id ASC")
    suspend fun getAllTrackPoints(): List<TrackPointEntity>

    @Query("SELECT * FROM checked_checklists")
    suspend fun getAllCheckedChecklists(): List<CheckedChecklistEntity>

    @Query("SELECT prefValue FROM app_preferences WHERE prefKey = :key LIMIT 1")
    suspend fun getPreference(key: String): String?

    // Suspend mutations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPreference(pref: AppPreferenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquipmentEdits(items: List<EquipmentEditEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquipmentAdded(items: List<EquipmentAddedEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquipmentDeleted(items: List<EquipmentDeletedEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModelOverrides(items: List<ModelOverrideEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRegisterLogs(items: List<RegisterLogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCalibrationPoints(items: List<CalibrationPointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackPoints(items: List<TrackPointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCheckedChecklists(items: List<CheckedChecklistEntity>)

    @Query("DELETE FROM equipment_edits")
    suspend fun clearEquipmentEdits()

    @Query("DELETE FROM equipment_added")
    suspend fun clearEquipmentAdded()

    @Query("DELETE FROM equipment_deleted")
    suspend fun clearEquipmentDeleted()

    @Query("DELETE FROM model_overrides")
    suspend fun clearModelOverrides()

    @Query("DELETE FROM register_logs")
    suspend fun clearRegisterLogs()

    @Query("DELETE FROM calibration_points")
    suspend fun clearCalibrationPoints()

    @Query("DELETE FROM track_points")
    suspend fun clearTrackPoints()

    @Query("DELETE FROM checked_checklists")
    suspend fun clearCheckedChecklists()

    @Transaction
    suspend fun replaceRegisterOverlay(
        edits: List<EquipmentEditEntity>,
        added: List<EquipmentAddedEntity>,
        deleted: List<EquipmentDeletedEntity>,
        overrides: List<ModelOverrideEntity>,
        logs: List<RegisterLogEntity>
    ) {
        clearEquipmentEdits()
        clearEquipmentAdded()
        clearEquipmentDeleted()
        clearModelOverrides()
        clearRegisterLogs()
        if (edits.isNotEmpty()) insertEquipmentEdits(edits)
        if (added.isNotEmpty()) insertEquipmentAdded(added)
        if (deleted.isNotEmpty()) insertEquipmentDeleted(deleted)
        if (overrides.isNotEmpty()) insertModelOverrides(overrides)
        if (logs.isNotEmpty()) insertRegisterLogs(logs)
    }

    @Transaction
    suspend fun replaceCalibrationPoints(items: List<CalibrationPointEntity>) {
        clearCalibrationPoints()
        if (items.isNotEmpty()) insertCalibrationPoints(items)
    }

    @Transaction
    suspend fun replaceTrackPoints(items: List<TrackPointEntity>) {
        clearTrackPoints()
        if (items.isNotEmpty()) insertTrackPoints(items)
    }

    @Transaction
    suspend fun replaceCheckedChecklists(items: List<CheckedChecklistEntity>) {
        clearCheckedChecklists()
        if (items.isNotEmpty()) insertCheckedChecklists(items)
    }
}
