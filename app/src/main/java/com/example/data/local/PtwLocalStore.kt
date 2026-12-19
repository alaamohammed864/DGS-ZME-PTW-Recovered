package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.CalibrationPoint
import com.example.data.EquipmentRecord
import com.example.data.GeoPrefs
import com.example.data.ModelOverride
import com.example.data.PlantMath
import com.example.data.PlantRepository
import com.example.data.RegisterChangeLog
import com.example.data.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Room-backed Repository for all user-authored local data (equipment register overlay,
 * GPS calibration points, track history, checklist states, geo prefs, and UI language).
 * Automatically runs a one-time idempotent migration from legacy SharedPreferences.
 */
class PtwLocalStore(
    private val context: Context,
    private val dao: PtwDao
) {
    private val legacyPrefs: SharedPreferences =
        context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    private val migrationMutex = Mutex()

    companion object {
        const val LEGACY_PREFS_NAME = "dgs_zme_ptw_prefs"
        private const val KEY_MIGRATED_V1 = "migration_shared_prefs_to_room_v1"
        private const val KEY_REF_SEEDED = "ptw_ref_resthouse_v1"
        private const val KEY_GEO_HI = "geo_hi"
        private const val KEY_GEO_RESUME = "geo_resume"
        private const val KEY_GEO_ALERT = "geo_alert"
        private const val KEY_GEO_VIB = "geo_vib"
        private const val KEY_GEO_CONFIRM = "geo_hz_confirm"
        private const val KEY_GEO_CLEAR = "geo_hz_clear"
        private const val KEY_WIND_ON = "geo_wind_on"
        private const val KEY_WIND_DEG = "geo_wind_deg"
        const val KEY_APP_LANG = "app_lang"
    }

    val calibrationFlow: Flow<List<CalibrationPoint>> =
        dao.observeCalibrationPoints().map { list ->
            list.map { CalibrationPoint(it.wx, it.wy, it.lat, it.lon) }
        }

    val trackFlow: Flow<List<TrackPoint>> =
        dao.observeTrackPoints().map { list ->
            list.map { TrackPoint(it.timeMs, it.lat, it.lon, it.accMeters) }
        }

    val checkedItemsFlow: Flow<Set<String>> =
        dao.observeCheckedChecklists().map { list -> list.map { it.itemKey }.toSet() }

    val appLanguageFlow: Flow<String> =
        dao.observePreferences().map { prefs ->
            prefs.firstOrNull { it.prefKey == KEY_APP_LANG }?.prefValue ?: "ar"
        }

    val geoPrefsFlow: Flow<GeoPrefs> =
        dao.observePreferences().map { list ->
            val map = list.associate { it.prefKey to it.prefValue }
            GeoPrefs(
                highAccuracy = map[KEY_GEO_HI]?.toBooleanStrictOrNull() ?: true,
                autoResume = map[KEY_GEO_RESUME]?.toBooleanStrictOrNull() ?: false,
                hazardAlertNotification = map[KEY_GEO_ALERT]?.toBooleanStrictOrNull() ?: true,
                hazardVibrate = map[KEY_GEO_VIB]?.toBooleanStrictOrNull() ?: true,
                hazardConfirmCount = map[KEY_GEO_CONFIRM]?.toIntOrNull()?.coerceIn(1, 5) ?: 2,
                hazardClearCount = map[KEY_GEO_CLEAR]?.toIntOrNull()?.coerceIn(1, 6) ?: 3,
                windOverlayEnabled = map[KEY_WIND_ON]?.toBooleanStrictOrNull() ?: true,
                windFromDeg = map[KEY_WIND_DEG]?.toFloatOrNull() ?: 315f
            )
        }

    val registerOverlayFlow: Flow<PlantRepository.RegisterOverlay> = combine(
        dao.observeEquipmentEdits(),
        dao.observeEquipmentAdded(),
        dao.observeEquipmentDeleted(),
        dao.observeModelOverrides(),
        dao.observeRegisterLogs()
    ) { edits, added, deleted, overrides, logs ->
        PlantRepository.RegisterOverlay(
            edited = edits.associate {
                it.origIndex to EquipmentRecord(it.origIndex, it.pos, it.tag, it.desc, it.areaId)
            }.toMutableMap(),
            added = added.mapIndexed { idx, it ->
                EquipmentRecord(-1, it.pos, it.tag, it.desc, it.areaId, isAdded = true, addedIdx = idx)
            }.toMutableList(),
            deleted = deleted.map { it.origIndex }.toMutableSet(),
            modelOverrides = overrides.associate {
                it.eqIndex to ModelOverride(it.a, it.b, it.rot)
            }.toMutableMap(),
            logs = logs.map {
                RegisterChangeLog(it.timestamp, it.action, it.pos, it.detail, it.reason)
            }.toMutableList()
        )
    }

    /**
     * One-time automatic migration from legacy SharedPreferences (`dgs_zme_ptw_prefs`) into Room.
     */
    suspend fun ensureMigratedFromLegacyPrefs() = withContext(Dispatchers.IO) {
        migrationMutex.withLock {
            if (dao.getPreference(KEY_MIGRATED_V1) == "true") return@withLock

            // 1. Equipment register overlay
            legacyPrefs.getString("ptw_reg", null)?.let { raw ->
                try {
                    val o = JSONObject(raw)
                    val edits = mutableListOf<EquipmentEditEntity>()
                    o.optJSONObject("e")?.let { eObj ->
                        for (k in eObj.keys()) {
                            val eo = eObj.getJSONObject(k)
                            edits.add(
                                EquipmentEditEntity(
                                    origIndex = k.toInt(),
                                    pos = eo.getString("pos"),
                                    tag = eo.getString("tag"),
                                    desc = eo.getString("desc"),
                                    areaId = eo.getInt("area")
                                )
                            )
                        }
                    }
                    val added = mutableListOf<EquipmentAddedEntity>()
                    o.optJSONArray("add")?.let { aArr ->
                        for (i in 0 until aArr.length()) {
                            val ao = aArr.getJSONObject(i)
                            added.add(
                                EquipmentAddedEntity(
                                    pos = ao.getString("pos"),
                                    tag = ao.getString("tag"),
                                    desc = ao.getString("desc"),
                                    areaId = ao.getInt("area")
                                )
                            )
                        }
                    }
                    val deleted = mutableListOf<EquipmentDeletedEntity>()
                    o.optJSONArray("del")?.let { dArr ->
                        for (i in 0 until dArr.length()) {
                            deleted.add(EquipmentDeletedEntity(dArr.getInt(i)))
                        }
                    }
                    val overrides = mutableListOf<ModelOverrideEntity>()
                    o.optJSONObject("m")?.let { mObj ->
                        for (k in mObj.keys()) {
                            val mo = mObj.getJSONObject(k)
                            overrides.add(
                                ModelOverrideEntity(
                                    eqIndex = k.toInt(),
                                    a = mo.getDouble("a").toFloat(),
                                    b = mo.getDouble("b").toFloat(),
                                    rot = mo.getDouble("r").toFloat()
                                )
                            )
                        }
                    }
                    val logs = mutableListOf<RegisterLogEntity>()
                    o.optJSONArray("log")?.let { lArr ->
                        for (i in 0 until lArr.length()) {
                            val lo = lArr.getJSONObject(i)
                            logs.add(
                                RegisterLogEntity(
                                    timestamp = lo.getString("t"),
                                    action = lo.getString("act"),
                                    pos = lo.getString("pos"),
                                    detail = lo.getString("det"),
                                    reason = lo.getString("why")
                                )
                            )
                        }
                    }
                    if (edits.isNotEmpty() || added.isNotEmpty() || deleted.isNotEmpty() ||
                        overrides.isNotEmpty() || logs.isNotEmpty()
                    ) {
                        dao.replaceRegisterOverlay(edits, added, deleted, overrides, logs)
                    }
                } catch (_: Exception) {
                    // Ignore malformed legacy payload without crashing migration
                }
            }

            // 2. Calibration points
            legacyPrefs.getString("ptw_cal", null)?.let { raw ->
                try {
                    val arr = JSONArray(raw)
                    val pts = List(arr.length()) { i ->
                        val o = arr.getJSONObject(i)
                        CalibrationPointEntity(
                            wx = o.getDouble("wx"),
                            wy = o.getDouble("wy"),
                            lat = o.getDouble("lat"),
                            lon = o.getDouble("lon"),
                            sortOrder = i
                        )
                    }
                    if (pts.isNotEmpty()) dao.replaceCalibrationPoints(pts)
                } catch (_: Exception) {
                }
            }

            // 3. Track points
            legacyPrefs.getString("ptw_trk", null)?.let { raw ->
                try {
                    val arr = JSONArray(raw)
                    val trk = List(arr.length()) { i ->
                        val a = arr.getJSONArray(i)
                        TrackPointEntity(
                            timeMs = a.getLong(0),
                            lat = a.getDouble(1),
                            lon = a.getDouble(2),
                            accMeters = a.getInt(3)
                        )
                    }
                    if (trk.isNotEmpty()) dao.replaceTrackPoints(trk)
                } catch (_: Exception) {
                }
            }

            // 4. Geo preferences
            if (legacyPrefs.contains(KEY_GEO_HI)) {
                dao.insertPreference(AppPreferenceEntity(KEY_GEO_HI, legacyPrefs.getBoolean(KEY_GEO_HI, true).toString()))
            }
            if (legacyPrefs.contains(KEY_GEO_RESUME)) {
                dao.insertPreference(AppPreferenceEntity(KEY_GEO_RESUME, legacyPrefs.getBoolean(KEY_GEO_RESUME, false).toString()))
            }
            if (legacyPrefs.contains(KEY_GEO_ALERT)) {
                dao.insertPreference(AppPreferenceEntity(KEY_GEO_ALERT, legacyPrefs.getBoolean(KEY_GEO_ALERT, true).toString()))
            }
            if (legacyPrefs.contains(KEY_GEO_VIB)) {
                dao.insertPreference(AppPreferenceEntity(KEY_GEO_VIB, legacyPrefs.getBoolean(KEY_GEO_VIB, true).toString()))
            }
            if (legacyPrefs.contains(KEY_REF_SEEDED)) {
                dao.insertPreference(AppPreferenceEntity(KEY_REF_SEEDED, legacyPrefs.getBoolean(KEY_REF_SEEDED, false).toString()))
            }

            // 5. Checked checklists
            legacyPrefs.getStringSet("ptw_ck_checked", null)?.let { set ->
                if (set.isNotEmpty()) {
                    dao.replaceCheckedChecklists(set.map { CheckedChecklistEntity(it) })
                }
            }

            dao.insertPreference(AppPreferenceEntity(KEY_MIGRATED_V1, "true"))
        }
    }

    suspend fun loadRegisterOverlay(): PlantRepository.RegisterOverlay = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val edits = dao.getAllEquipmentEdits()
        val added = dao.getAllEquipmentAdded()
        val deleted = dao.getAllEquipmentDeleted()
        val overrides = dao.getAllModelOverrides()
        val logs = dao.getAllRegisterLogs()
        PlantRepository.RegisterOverlay(
            edited = edits.associate {
                it.origIndex to EquipmentRecord(it.origIndex, it.pos, it.tag, it.desc, it.areaId)
            }.toMutableMap(),
            added = added.mapIndexed { idx, it ->
                EquipmentRecord(-1, it.pos, it.tag, it.desc, it.areaId, isAdded = true, addedIdx = idx)
            }.toMutableList(),
            deleted = deleted.map { it.origIndex }.toMutableSet(),
            modelOverrides = overrides.associate {
                it.eqIndex to ModelOverride(it.a, it.b, it.rot)
            }.toMutableMap(),
            logs = logs.map {
                RegisterChangeLog(it.timestamp, it.action, it.pos, it.detail, it.reason)
            }.toMutableList()
        )
    }

    suspend fun saveRegisterOverlay(ov: PlantRepository.RegisterOverlay) = withContext(Dispatchers.IO) {
        dao.replaceRegisterOverlay(
            edits = ov.edited.entries.map { (k, v) ->
                EquipmentEditEntity(k, v.pos, v.tag, v.desc, v.areaId)
            },
            added = ov.added.map {
                EquipmentAddedEntity(pos = it.pos, tag = it.tag, desc = it.desc, areaId = it.areaId)
            },
            deleted = ov.deleted.map { EquipmentDeletedEntity(it) },
            overrides = ov.modelOverrides.entries.map { (k, v) ->
                ModelOverrideEntity(k, v.a, v.b, v.rot)
            },
            logs = ov.logs.takeLast(200).map {
                RegisterLogEntity(
                    timestamp = it.timestamp,
                    action = it.action,
                    pos = it.pos,
                    detail = it.detail,
                    reason = it.reason
                )
            }
        )
    }

    suspend fun loadCalibration(): List<CalibrationPoint> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val parsed = dao.getAllCalibrationPoints().map {
            CalibrationPoint(it.wx, it.wy, it.lat, it.lon)
        }
        val seeded = dao.getPreference(KEY_REF_SEEDED)?.toBooleanStrictOrNull() ?: false
        val isFarOff = parsed.isNotEmpty() && parsed.all {
            PlantMath.distanceMeters(
                PlantMath.DEFAULT_REFERENCE_POINT.lat,
                PlantMath.DEFAULT_REFERENCE_POINT.lon,
                it.lat,
                it.lon
            ) > 20_000.0
        }
        if (parsed.isEmpty() || (!seeded && isFarOff)) {
            val defaultCal = listOf(PlantMath.DEFAULT_REFERENCE_POINT)
            saveCalibration(defaultCal)
            dao.insertPreference(AppPreferenceEntity(KEY_REF_SEEDED, "true"))
            return@withContext defaultCal
        }
        if (!seeded) {
            dao.insertPreference(AppPreferenceEntity(KEY_REF_SEEDED, "true"))
        }
        parsed
    }

    suspend fun saveCalibration(cal: List<CalibrationPoint>) = withContext(Dispatchers.IO) {
        dao.replaceCalibrationPoints(
            cal.mapIndexed { idx, c ->
                CalibrationPointEntity(wx = c.wx, wy = c.wy, lat = c.lat, lon = c.lon, sortOrder = idx)
            }
        )
    }

    suspend fun loadTrack(): List<TrackPoint> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllTrackPoints().map { TrackPoint(it.timeMs, it.lat, it.lon, it.accMeters) }
    }

    suspend fun saveTrack(trk: List<TrackPoint>) = withContext(Dispatchers.IO) {
        dao.replaceTrackPoints(
            trk.takeLast(10_000).map {
                TrackPointEntity(timeMs = it.timeMs, lat = it.lat, lon = it.lon, accMeters = it.accMeters)
            }
        )
    }

    suspend fun loadGeoPrefs(): GeoPrefs = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        GeoPrefs(
            highAccuracy = dao.getPreference(KEY_GEO_HI)?.toBooleanStrictOrNull() ?: true,
            autoResume = dao.getPreference(KEY_GEO_RESUME)?.toBooleanStrictOrNull() ?: false,
            hazardAlertNotification = dao.getPreference(KEY_GEO_ALERT)?.toBooleanStrictOrNull() ?: true,
            hazardVibrate = dao.getPreference(KEY_GEO_VIB)?.toBooleanStrictOrNull() ?: true,
            hazardConfirmCount = dao.getPreference(KEY_GEO_CONFIRM)?.toIntOrNull()?.coerceIn(1, 5) ?: 2,
            hazardClearCount = dao.getPreference(KEY_GEO_CLEAR)?.toIntOrNull()?.coerceIn(1, 6) ?: 3,
            windOverlayEnabled = dao.getPreference(KEY_WIND_ON)?.toBooleanStrictOrNull() ?: true,
            windFromDeg = dao.getPreference(KEY_WIND_DEG)?.toFloatOrNull() ?: 315f
        )
    }

    suspend fun saveGeoPrefs(g: GeoPrefs) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_HI, g.highAccuracy.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_RESUME, g.autoResume.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_ALERT, g.hazardAlertNotification.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_VIB, g.hazardVibrate.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_CONFIRM, g.hazardConfirmCount.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_CLEAR, g.hazardClearCount.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_WIND_ON, g.windOverlayEnabled.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_WIND_DEG, g.windFromDeg.toString()))
    }

    suspend fun loadCheckedItems(): Set<String> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllCheckedChecklists().map { it.itemKey }.toSet()
    }

    suspend fun saveCheckedItems(items: Set<String>) = withContext(Dispatchers.IO) {
        dao.replaceCheckedChecklists(items.map { CheckedChecklistEntity(it) })
    }

    suspend fun loadAppLanguage(): String = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getPreference(KEY_APP_LANG) ?: "ar"
    }

    suspend fun saveAppLanguage(lang: String) = withContext(Dispatchers.IO) {
        val normalized = if (lang == "en") "en" else "ar"
        dao.insertPreference(AppPreferenceEntity(KEY_APP_LANG, normalized))
    }

    // ------------------------------------------------------------------
    // Phase (د): Permits, Gas Tests, JSA, Emergency & Quiz Attempts
    // ------------------------------------------------------------------

    suspend fun loadPermits(): List<com.example.core.safety.PermitSafetyEngine.PermitRecord> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllPermits().map { e ->
            com.example.core.safety.PermitSafetyEngine.PermitRecord(
                id = e.id,
                permitNo = e.permitNo,
                type = com.example.core.safety.PermitSafetyEngine.PermitType.fromCode(e.typeCode),
                areaId = e.areaId,
                title = e.title,
                contractor = e.contractor,
                source = e.source,
                durationHours = e.durationHours,
                status = com.example.core.safety.PermitSafetyEngine.PermitStatus.fromCode(e.statusCode),
                checkedKeys = e.checkedKeysCsv.split(",").filter { it.isNotBlank() }.toSet(),
                signedBy = e.signedBy,
                createdAtMs = e.createdAtMs,
                updatedAtMs = e.updatedAtMs,
                notes = e.notes
            )
        }
    }

    suspend fun upsertPermit(p: com.example.core.safety.PermitSafetyEngine.PermitRecord) = withContext(Dispatchers.IO) {
        dao.upsertPermit(
            PermitEntity(
                id = p.id,
                permitNo = p.permitNo,
                typeCode = p.type.code,
                areaId = p.areaId,
                title = p.title,
                contractor = p.contractor,
                source = p.source,
                durationHours = p.durationHours,
                statusCode = p.status.code,
                checkedKeysCsv = p.checkedKeys.joinToString(","),
                signedBy = p.signedBy,
                createdAtMs = p.createdAtMs,
                updatedAtMs = p.updatedAtMs,
                notes = p.notes
            )
        )
    }

    suspend fun deletePermit(id: String) = withContext(Dispatchers.IO) {
        dao.deletePermitById(id)
    }

    suspend fun loadGasTests(): List<com.example.core.safety.PermitSafetyEngine.GasTestRecord> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllGasTests().map { e ->
            val alerts = mutableListOf<String>()
            runCatching {
                val arr = JSONArray(e.alertsJson)
                for (i in 0 until arr.length()) alerts.add(arr.getString(i))
            }
            val lvl = runCatching {
                com.example.core.safety.PermitSafetyEngine.GasLevel.valueOf(e.levelCode)
            }.getOrDefault(com.example.core.safety.PermitSafetyEngine.GasLevel.SAFE)
            com.example.core.safety.PermitSafetyEngine.GasTestRecord(
                id = e.id,
                areaId = e.areaId,
                permitNo = e.permitNo,
                o2Percent = e.o2Percent,
                lelPercent = e.lelPercent,
                h2sPpm = e.h2sPpm,
                coPpm = e.coPpm,
                testerName = e.testerName,
                deviceId = e.deviceId,
                timestampMs = e.timestampMs,
                level = lvl,
                alerts = alerts
            )
        }
    }

    suspend fun upsertGasTest(g: com.example.core.safety.PermitSafetyEngine.GasTestRecord) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        g.alerts.forEach { arr.put(it) }
        dao.upsertGasTest(
            GasTestEntity(
                id = g.id,
                areaId = g.areaId,
                permitNo = g.permitNo,
                o2Percent = g.o2Percent,
                lelPercent = g.lelPercent,
                h2sPpm = g.h2sPpm,
                coPpm = g.coPpm,
                testerName = g.testerName,
                deviceId = g.deviceId,
                timestampMs = g.timestampMs,
                levelCode = g.level.code,
                alertsJson = arr.toString()
            )
        )
    }

    suspend fun deleteGasTest(id: String) = withContext(Dispatchers.IO) {
        dao.deleteGasTestById(id)
    }

    suspend fun loadJsaRecords(): List<com.example.core.safety.PermitSafetyEngine.JsaRecord> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllJsaRecords().map { e ->
            val steps = mutableListOf<com.example.core.safety.PermitSafetyEngine.JsaStep>()
            runCatching {
                val arr = JSONArray(e.stepsJson)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    steps.add(
                        com.example.core.safety.PermitSafetyEngine.JsaStep(
                            task = o.optString("task"),
                            hazard = o.optString("hazard"),
                            control = o.optString("control"),
                            riskLevel = o.optString("risk", "MED")
                        )
                    )
                }
            }
            com.example.core.safety.PermitSafetyEngine.JsaRecord(
                id = e.id,
                title = e.title,
                areaId = e.areaId,
                permitNo = e.permitNo,
                steps = steps,
                preparerName = e.preparerName,
                supervisorName = e.supervisorName,
                signatureSvgPath = e.signaturePath,
                supervisorSignaturePath = e.supervisorSignaturePath,
                createdAtMs = e.createdAtMs
            )
        }
    }

    suspend fun upsertJsa(j: com.example.core.safety.PermitSafetyEngine.JsaRecord) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        j.steps.forEach { st ->
            arr.put(
                JSONObject()
                    .put("task", st.task)
                    .put("hazard", st.hazard)
                    .put("control", st.control)
                    .put("risk", st.riskLevel)
            )
        }
        dao.upsertJsa(
            JsaEntity(
                id = j.id,
                title = j.title,
                areaId = j.areaId,
                permitNo = j.permitNo,
                stepsJson = arr.toString(),
                preparerName = j.preparerName,
                supervisorName = j.supervisorName,
                signaturePath = j.signatureSvgPath,
                supervisorSignaturePath = j.supervisorSignaturePath,
                createdAtMs = j.createdAtMs
            )
        )
    }

    suspend fun deleteJsa(id: String) = withContext(Dispatchers.IO) {
        dao.deleteJsaById(id)
    }

    suspend fun loadEmergencyContacts(): List<com.example.core.safety.PermitSafetyEngine.EmergencyContact> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val raw = dao.getPreference("emergency_contacts_v1")
            ?: return@withContext com.example.core.safety.PermitSafetyEngine.DEFAULT_EMERGENCY_CONTACTS
        return@withContext runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                com.example.core.safety.PermitSafetyEngine.EmergencyContact(
                    id = o.getString("id"),
                    roleAr = o.getString("roleAr"),
                    roleEn = o.getString("roleEn"),
                    phone = o.getString("phone"),
                    isPlaceholder = o.optBoolean("isPlaceholder", false)
                )
            }
        }.getOrDefault(com.example.core.safety.PermitSafetyEngine.DEFAULT_EMERGENCY_CONTACTS)
    }

    suspend fun saveEmergencyContacts(list: List<com.example.core.safety.PermitSafetyEngine.EmergencyContact>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("roleAr", c.roleAr)
                    .put("roleEn", c.roleEn)
                    .put("phone", c.phone)
                    .put("isPlaceholder", c.isPlaceholder)
            )
        }
        dao.insertPreference(AppPreferenceEntity("emergency_contacts_v1", arr.toString()))
    }

    suspend fun loadIncidentReports(): List<com.example.core.safety.PermitSafetyEngine.IncidentReport> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllIncidentReports().map {
            com.example.core.safety.PermitSafetyEngine.IncidentReport(
                id = it.id,
                areaId = it.areaId,
                typeCode = it.typeCode,
                description = it.description,
                reporter = it.reporter,
                timestampMs = it.timestampMs
            )
        }
    }

    suspend fun upsertIncidentReport(r: com.example.core.safety.PermitSafetyEngine.IncidentReport) = withContext(Dispatchers.IO) {
        dao.upsertIncidentReport(
            IncidentReportEntity(
                id = r.id,
                areaId = r.areaId,
                typeCode = r.typeCode,
                description = r.description,
                reporter = r.reporter,
                timestampMs = r.timestampMs
            )
        )
    }

    suspend fun loadQuizAttempts(): List<com.example.core.safety.PermitSafetyEngine.QuizAttemptRecord> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllQuizAttempts().map {
            com.example.core.safety.PermitSafetyEngine.QuizAttemptRecord(
                id = it.id,
                level = it.level,
                traineeName = it.traineeName,
                score = it.score,
                total = it.total,
                percent = it.percent,
                passed = it.passed,
                timestampMs = it.timestampMs,
                certificateId = it.certificateId
            )
        }
    }

    suspend fun upsertQuizAttempt(a: com.example.core.safety.PermitSafetyEngine.QuizAttemptRecord) = withContext(Dispatchers.IO) {
        dao.upsertQuizAttempt(
            QuizAttemptEntity(
                id = a.id,
                level = a.level,
                traineeName = a.traineeName,
                score = a.score,
                total = a.total,
                percent = a.percent,
                passed = a.passed,
                timestampMs = a.timestampMs,
                certificateId = a.certificateId
            )
        )
    }

    // ------------------------------------------------------------------
    // Phase (هـ): Hash-Chain Audit Log, Security Config, Sync & Backup
    // ------------------------------------------------------------------

    data class StoredSecurityConfig(
        val pinHash: com.example.core.security.SecurityEngine.PinHashRecord?,
        val actorName: String,
        val deviceId: String,
        val trustedPublicKeySpkiB64: String,
        val syncEndpointUrl: String,
        val lastSyncMs: Long,
        val datasetVersion: String,
        val syncConflictsJson: String
    )

    suspend fun loadAuditChain(): List<com.example.core.security.SecurityEngine.AuditChainEntry> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        dao.getAllAuditChain().map {
            com.example.core.security.SecurityEngine.AuditChainEntry(
                id = it.id,
                seq = it.seq,
                timestampMs = it.timestampMs,
                actorName = it.actorName,
                actorRole = it.actorRole,
                action = it.action,
                target = it.target,
                detail = it.detail,
                prevHash = it.prevHash,
                hash = it.hash
            )
        }
    }

    suspend fun appendAuditEntry(
        actorName: String,
        actorRole: com.example.core.security.SecurityEngine.AppRole,
        action: String,
        target: String,
        detail: String
    ): com.example.core.security.SecurityEngine.AuditChainEntry = withContext(Dispatchers.IO) {
        val current = loadAuditChain()
        val now = System.currentTimeMillis()
        val id = "aud_${current.size + 1}_$now"
        val entry = com.example.core.security.SecurityEngine.appendAuditEntry(
            existing = current,
            id = id,
            actorName = actorName,
            actorRole = actorRole,
            action = action,
            target = target,
            detail = detail,
            timestampMs = now
        )
        dao.appendAuditEntry(
            AuditChainEntity(
                id = entry.id,
                seq = entry.seq,
                timestampMs = entry.timestampMs,
                actorName = entry.actorName,
                actorRole = entry.actorRole,
                action = entry.action,
                target = entry.target,
                detail = entry.detail,
                prevHash = entry.prevHash,
                hash = entry.hash
            )
        )
        entry
    }

    suspend fun loadSecurityConfig(): StoredSecurityConfig = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val rawPin = dao.getPreference("sec_pin_hash_v1")
        val pinRec = rawPin?.let {
            runCatching {
                val o = JSONObject(it)
                com.example.core.security.SecurityEngine.PinHashRecord(
                    saltB64 = o.getString("saltB64"),
                    hashB64 = o.getString("hashB64"),
                    iterations = o.optInt("iterations", com.example.core.security.SecurityEngine.PBKDF2_ITERATIONS)
                )
            }.getOrNull()
        }
        var deviceId = dao.getPreference("sec_device_id_v1").orEmpty()
        if (deviceId.isBlank()) {
            deviceId = "android-" + java.util.UUID.randomUUID().toString().take(8)
            dao.insertPreference(AppPreferenceEntity("sec_device_id_v1", deviceId))
        }
        StoredSecurityConfig(
            pinHash = pinRec,
            actorName = dao.getPreference("sec_actor_name_v1") ?: "",
            deviceId = deviceId,
            trustedPublicKeySpkiB64 = dao.getPreference("sec_trusted_pub_v1") ?: "",
            syncEndpointUrl = dao.getPreference("sec_sync_url_v1") ?: "",
            lastSyncMs = dao.getPreference("sec_last_sync_v1")?.toLongOrNull() ?: 0L,
            datasetVersion = dao.getPreference("sec_dataset_ver_v1") ?: "1.0.0",
            syncConflictsJson = dao.getPreference("sec_sync_conflicts_v1") ?: "[]"
        )
    }

    suspend fun savePinHash(record: com.example.core.security.SecurityEngine.PinHashRecord) = withContext(Dispatchers.IO) {
        val obj = JSONObject()
            .put("saltB64", record.saltB64)
            .put("hashB64", record.hashB64)
            .put("iterations", record.iterations)
        dao.insertPreference(AppPreferenceEntity("sec_pin_hash_v1", obj.toString()))
    }

    suspend fun saveActorName(name: String) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity("sec_actor_name_v1", name.trim()))
    }

    suspend fun saveTrustedPublicKey(spkiB64: String) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity("sec_trusted_pub_v1", spkiB64.trim()))
    }

    suspend fun saveSyncConfig(url: String, lastSyncMs: Long? = null, conflictsJson: String? = null) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity("sec_sync_url_v1", url.trim()))
        if (lastSyncMs != null) {
            dao.insertPreference(AppPreferenceEntity("sec_last_sync_v1", lastSyncMs.toString()))
        }
        if (conflictsJson != null) {
            dao.insertPreference(AppPreferenceEntity("sec_sync_conflicts_v1", conflictsJson))
        }
    }

    suspend fun saveRemoteDatasetVersion(version: String, payloadJson: String) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity("sec_dataset_ver_v1", version.trim()))
        dao.insertPreference(AppPreferenceEntity("sec_remote_dataset_json_v1", payloadJson))
    }

    suspend fun exportBackupPayloadJson(): String = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val root = JSONObject()
        root.put("schemaVersion", "1.0.0")
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("permits", JSONArray().apply {
            dao.getAllPermits().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("permitNo", it.permitNo).put("typeCode", it.typeCode)
                        .put("areaId", it.areaId).put("title", it.title).put("contractor", it.contractor)
                        .put("source", it.source).put("durationHours", it.durationHours).put("statusCode", it.statusCode)
                        .put("checkedKeysCsv", it.checkedKeysCsv).put("signedBy", it.signedBy)
                        .put("createdAtMs", it.createdAtMs).put("updatedAtMs", it.updatedAtMs).put("notes", it.notes)
                )
            }
        })
        root.put("gasTests", JSONArray().apply {
            dao.getAllGasTests().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("areaId", it.areaId).put("permitNo", it.permitNo)
                        .put("o2Percent", it.o2Percent).put("lelPercent", it.lelPercent)
                        .put("h2sPpm", it.h2sPpm).put("coPpm", it.coPpm)
                        .put("testerName", it.testerName).put("deviceId", it.deviceId)
                        .put("timestampMs", it.timestampMs).put("levelCode", it.levelCode).put("alertsJson", it.alertsJson)
                )
            }
        })
        root.put("jsaRecords", JSONArray().apply {
            dao.getAllJsaRecords().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("title", it.title).put("areaId", it.areaId)
                        .put("permitNo", it.permitNo).put("stepsJson", it.stepsJson)
                        .put("preparerName", it.preparerName).put("supervisorName", it.supervisorName)
                        .put("signaturePath", it.signaturePath).put("supervisorSignaturePath", it.supervisorSignaturePath)
                        .put("createdAtMs", it.createdAtMs)
                )
            }
        })
        root.put("incidentReports", JSONArray().apply {
            dao.getAllIncidentReports().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("areaId", it.areaId).put("typeCode", it.typeCode)
                        .put("description", it.description).put("reporter", it.reporter).put("timestampMs", it.timestampMs)
                )
            }
        })
        root.put("quizAttempts", JSONArray().apply {
            dao.getAllQuizAttempts().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("level", it.level).put("traineeName", it.traineeName)
                        .put("score", it.score).put("total", it.total).put("percent", it.percent)
                        .put("passed", it.passed).put("timestampMs", it.timestampMs).put("certificateId", it.certificateId)
                )
            }
        })
        root.put("checkedItems", JSONArray().apply {
            dao.getAllCheckedChecklists().forEach { put(it.itemKey) }
        })
        root.put("auditChain", JSONArray().apply {
            dao.getAllAuditChain().forEach {
                put(
                    JSONObject()
                        .put("id", it.id).put("seq", it.seq).put("timestampMs", it.timestampMs)
                        .put("actorName", it.actorName).put("actorRole", it.actorRole)
                        .put("action", it.action).put("target", it.target).put("detail", it.detail)
                        .put("prevHash", it.prevHash).put("hash", it.hash)
                )
            }
        })
        root.toString()
    }

    suspend fun importBackupPayloadJson(plaintextJson: String): Int = withContext(Dispatchers.IO) {
        val root = JSONObject(plaintextJson)
        var restoredCount = 0
        root.optJSONArray("permits")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                dao.upsertPermit(
                    PermitEntity(
                        id = o.getString("id"),
                        permitNo = o.optString("permitNo"),
                        typeCode = o.optString("typeCode", "GENERAL"),
                        areaId = o.optInt("areaId", 1),
                        title = o.optString("title"),
                        contractor = o.optString("contractor"),
                        source = o.optString("source"),
                        durationHours = o.optInt("durationHours", 8),
                        statusCode = o.optString("statusCode", "DRAFT"),
                        checkedKeysCsv = o.optString("checkedKeysCsv"),
                        signedBy = o.optString("signedBy"),
                        createdAtMs = o.optLong("createdAtMs"),
                        updatedAtMs = o.optLong("updatedAtMs"),
                        notes = o.optString("notes")
                    )
                )
                restoredCount++
            }
        }
        root.optJSONArray("gasTests")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                dao.upsertGasTest(
                    GasTestEntity(
                        id = o.getString("id"),
                        areaId = o.optInt("areaId", 1),
                        permitNo = o.optString("permitNo"),
                        o2Percent = o.optDouble("o2Percent", 20.9),
                        lelPercent = o.optDouble("lelPercent", 0.0),
                        h2sPpm = o.optDouble("h2sPpm", 0.0),
                        coPpm = o.optDouble("coPpm", 0.0),
                        testerName = o.optString("testerName"),
                        deviceId = o.optString("deviceId"),
                        timestampMs = o.optLong("timestampMs"),
                        levelCode = o.optString("levelCode", "SAFE"),
                        alertsJson = o.optString("alertsJson", "[]")
                    )
                )
                restoredCount++
            }
        }
        root.optJSONArray("jsaRecords")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                dao.upsertJsa(
                    JsaEntity(
                        id = o.getString("id"),
                        title = o.optString("title"),
                        areaId = o.optInt("areaId", 1),
                        permitNo = o.optString("permitNo"),
                        stepsJson = o.optString("stepsJson", "[]"),
                        preparerName = o.optString("preparerName"),
                        supervisorName = o.optString("supervisorName"),
                        signaturePath = o.optString("signaturePath"),
                        supervisorSignaturePath = o.optString("supervisorSignaturePath"),
                        createdAtMs = o.optLong("createdAtMs")
                    )
                )
                restoredCount++
            }
        }
        root.optJSONArray("incidentReports")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                dao.upsertIncidentReport(
                    IncidentReportEntity(
                        id = o.getString("id"),
                        areaId = o.optInt("areaId", 1),
                        typeCode = o.optString("typeCode", "NEAR_MISS"),
                        description = o.optString("description"),
                        reporter = o.optString("reporter"),
                        timestampMs = o.optLong("timestampMs")
                    )
                )
                restoredCount++
            }
        }
        root.optJSONArray("quizAttempts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                dao.upsertQuizAttempt(
                    QuizAttemptEntity(
                        id = o.getString("id"),
                        level = o.optString("level", "BASIC"),
                        traineeName = o.optString("traineeName"),
                        score = o.optInt("score"),
                        total = o.optInt("total"),
                        percent = o.optInt("percent"),
                        passed = o.optBoolean("passed"),
                        timestampMs = o.optLong("timestampMs"),
                        certificateId = o.optString("certificateId")
                    )
                )
                restoredCount++
            }
        }
        root.optJSONArray("checkedItems")?.let { arr ->
            val keys = List(arr.length()) { i -> CheckedChecklistEntity(arr.getString(i)) }
            if (keys.isNotEmpty()) dao.replaceCheckedChecklists(keys)
        }
        root.optJSONArray("auditChain")?.let { arr ->
            val entries = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AuditChainEntity(
                    id = o.getString("id"),
                    seq = o.getLong("seq"),
                    timestampMs = o.optLong("timestampMs"),
                    actorName = o.optString("actorName"),
                    actorRole = o.optString("actorRole"),
                    action = o.optString("action"),
                    target = o.optString("target"),
                    detail = o.optString("detail"),
                    prevHash = o.getString("prevHash"),
                    hash = o.getString("hash")
                )
            }
            if (entries.isNotEmpty()) {
                dao.clearAuditChain()
                dao.insertAuditEntries(entries)
                restoredCount += entries.size
            }
        }
        restoredCount
    }

    // ------------------------------------------------------------------
    // Phase (ب2): Saved 3D Viewpoints per Zone (Item 22)
    // ------------------------------------------------------------------

    suspend fun loadSavedViewpoints(): List<com.example.core.glb.GlbEngine.SavedViewpoint> = withContext(Dispatchers.IO) {
        ensureMigratedFromLegacyPrefs()
        val raw = dao.getPreference("saved_viewpoints_v1") ?: return@withContext emptyList()
        runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                com.example.core.glb.GlbEngine.SavedViewpoint(
                    id = o.getString("id"),
                    zoneId = o.getInt("zoneId"),
                    name = o.getString("name"),
                    th = o.getDouble("th").toFloat(),
                    ph = o.getDouble("ph").toFloat(),
                    ds = o.getDouble("ds").toFloat(),
                    tx = o.getDouble("tx").toFloat(),
                    tz = o.getDouble("tz").toFloat(),
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveSavedViewpoints(list: List<com.example.core.glb.GlbEngine.SavedViewpoint>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        list.forEach { v ->
            arr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("zoneId", v.zoneId)
                    .put("name", v.name)
                    .put("th", v.th.toDouble())
                    .put("ph", v.ph.toDouble())
                    .put("ds", v.ds.toDouble())
                    .put("tx", v.tx.toDouble())
                    .put("tz", v.tz.toDouble())
                    .put("createdAtMs", v.createdAtMs)
            )
        }
        dao.insertPreference(AppPreferenceEntity("saved_viewpoints_v1", arr.toString()))
    }
}
