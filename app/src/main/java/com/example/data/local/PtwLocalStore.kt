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
                hazardVibrate = map[KEY_GEO_VIB]?.toBooleanStrictOrNull() ?: true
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
            hazardVibrate = dao.getPreference(KEY_GEO_VIB)?.toBooleanStrictOrNull() ?: true
        )
    }

    suspend fun saveGeoPrefs(g: GeoPrefs) = withContext(Dispatchers.IO) {
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_HI, g.highAccuracy.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_RESUME, g.autoResume.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_ALERT, g.hazardAlertNotification.toString()))
        dao.insertPreference(AppPreferenceEntity(KEY_GEO_VIB, g.hazardVibrate.toString()))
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
}
