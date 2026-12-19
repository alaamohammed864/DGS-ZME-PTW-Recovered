package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject

class PlantRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("dgs_zme_ptw_prefs", Context.MODE_PRIVATE)

    var validationReport: DatasetValidationReport? = null
        private set

    val dataset: PlantDataset by lazy { loadDataset() }
    private val enByAr: Map<String, String> by lazy { dataset.translations }

    fun loadMapBitmap(): Bitmap? {
        return try {
            context.assets.open("plant_map.png").use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun englishOf(arText: String): String? {
        val norm = arText.replace(Regex("\\s+"), " ").trim()
        enByAr[norm]?.let { return it }
        Regex("^منطقة\\s+(\\d+)$").matchEntire(norm)?.let {
            return "Area ${it.groupValues[1]}"
        }
        Regex("^المنطقة\\s+(\\d+)$").matchEntire(norm)?.let {
            return "Area ${it.groupValues[1]}"
        }
        Regex("^(?:ال)?منطقة\\s+(\\d+)\\s*[—–-]\\s*(.+)$").matchEntire(norm)?.let { m ->
            val sub = m.groupValues[2].trim()
            return "Area ${m.groupValues[1]} — ${enByAr[sub] ?: sub}"
        }
        return null
    }

    private fun loadDataset(): PlantDataset {
        val plantJson = context.assets.open("plant_data.json").bufferedReader().use { it.readText() }
        val photosJson = context.assets.open("photos.json").bufferedReader().use { it.readText() }
        val report = DatasetValidator.validate(plantJson, photosJson)
        validationReport = report
        com.example.core.diagnostics.CrashAndDiagLogger.setValidationSummary(
            "schema=${report.schemaVersion}, valid=${report.isValid}, errors=${report.errors.size}, warnings=${report.warnings.size}"
        )
        val root = JSONObject(plantJson)
        val pRoot = JSONObject(photosJson)

        val types = mutableMapOf<String, ZoneTypeInfo>()
        val tyObj = root.getJSONObject("types")
        for (k in tyObj.keys()) {
            val arr = tyObj.getJSONArray(k)
            types[k] = ZoneTypeInfo(k, arr.getString(0), arr.getString(1))
        }

        val checklists = mutableMapOf<String, List<String>>()
        val ckObj = root.getJSONObject("checklists")
        for (k in ckObj.keys()) {
            val arr = ckObj.getJSONArray(k)
            checklists[k] = List(arr.length()) { arr.getString(it) }
        }

        val zonesArr = root.getJSONArray("zones")
        val zones = List(zonesArr.length()) { i ->
            val o = zonesArr.getJSONObject(i)
            ZoneInfo(
                id = o.getInt("id"),
                cx = o.getDouble("cx").toFloat(),
                cy = o.getDouble("cy").toFloat(),
                w = o.getDouble("w").toFloat(),
                h = o.getDouble("h").toFloat(),
                height = o.getDouble("height").toFloat(),
                type = o.getString("type"),
                nameAr = o.getString("nameAr"),
                summaryAr = o.getString("summaryAr")
            )
        }

        val eqArr = root.getJSONArray("equipment")
        val equipment = List(eqArr.length()) { i ->
            val o = eqArr.getJSONObject(i)
            EquipmentRecord(
                index = o.getInt("index"),
                pos = o.getString("pos"),
                tag = o.getString("tag"),
                desc = o.getString("desc"),
                areaId = o.getInt("areaId")
            )
        }

        val areaRef = mutableMapOf<Int, List<String>>()
        val arObj = root.getJSONObject("areaRef")
        for (k in arObj.keys()) {
            val arr = arObj.getJSONArray(k)
            areaRef[k.toInt()] = List(arr.length()) { arr.getString(it) }
        }

        val riskStepsArr = root.getJSONArray("riskSteps")
        val riskSteps = List(riskStepsArr.length()) { i ->
            val o = riskStepsArr.getJSONObject(i)
            RiskStep(o.getString("title"), o.getString("text"))
        }

        val riskRefArr = root.getJSONArray("riskReferences")
        val riskReferences = List(riskRefArr.length()) { i ->
            val o = riskRefArr.getJSONObject(i)
            RiskReference(o.getString("title"), o.getString("url"))
        }

        val zoneSurvey = mutableMapOf<Int, List<String>>()
        val zsObj = root.getJSONObject("zoneSurvey")
        for (k in zsObj.keys()) {
            val arr = zsObj.getJSONArray(k)
            zoneSurvey[k.toInt()] = List(arr.length()) { arr.getString(it) }
        }

        val zoneDesc = mutableMapOf<Int, String>()
        val zdObj = root.getJSONObject("zoneDesc")
        for (k in zdObj.keys()) {
            zoneDesc[k.toInt()] = zdObj.getString(k)
        }

        val zonePolygons = mutableMapOf<Int, ZonePolygonData>()
        val zpObj = root.getJSONObject("zonePolygons")
        for (k in zpObj.keys()) {
            val id = k.toInt()
            val o = zpObj.getJSONObject(k)
            val pArr = o.getJSONArray("p")
            val pts = List(pArr.length()) { idx ->
                val pair = pArr.getJSONArray(idx)
                Pair(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat())
            }
            val lArr = o.getJSONArray("l")
            zonePolygons[id] = ZonePolygonData(
                id = id,
                colorHex = o.getString("c"),
                points = pts,
                labelPos = Pair(lArr.getDouble(0).toFloat(), lArr.getDouble(1).toFloat())
            )
        }

        val mArr = root.getJSONArray("models3d")
        val models3d = List(mArr.length()) { i ->
            val o = mArr.getJSONObject(i)
            Model3DItem(
                type = o.getInt("type"),
                x = o.getDouble("x").toFloat(),
                z = o.getDouble("z").toFloat(),
                a = o.getDouble("a").toFloat(),
                b = o.getDouble("b").toFloat(),
                rot = o.getDouble("rot").toFloat(),
                areaId = o.getInt("areaId"),
                eqIndex = o.getInt("eqIndex"),
                colorIdx = o.getInt("colorIdx")
            )
        }

        val nn = mutableMapOf<Int, List<Int>>()
        val nnObj = root.getJSONObject("nn")
        for (k in nnObj.keys()) {
            val arr = nnObj.getJSONArray(k)
            nn[k.toInt()] = List(arr.length()) { arr.getInt(it) }
        }

        val bArr = root.getJSONArray("buildings1")
        val buildings1 = List(bArr.length()) { i ->
            val o = bArr.getJSONObject(i)
            Building1Item(
                label = o.getString("label"),
                x = o.getDouble("x").toFloat(),
                z = o.getDouble("z").toFloat(),
                w = o.getDouble("w").toFloat(),
                d = o.getDouble("d").toFloat(),
                kind = o.getString("kind")
            )
        }

        val rArr = root.getJSONArray("photoRacks")
        val photoRacks = List(rArr.length()) { i ->
            val o = rArr.getJSONObject(i)
            PhotoRackItem(
                areaId = o.getInt("areaId"),
                cx = o.getDouble("cx").toFloat(),
                cz = o.getDouble("cz").toFloat(),
                len = o.getDouble("len").toFloat(),
                depth = o.getDouble("depth").toFloat(),
                h = o.getDouble("h").toFloat(),
                levels = o.getInt("levels"),
                turn = o.getDouble("turn").toFloat()
            )
        }

        val pipeArr = root.getJSONArray("pipes")
        val pipes = List(pipeArr.length()) { i ->
            val o = pipeArr.getJSONObject(i)
            val pPaths = o.getJSONArray("paths")
            val paths = List(pPaths.length()) { pi ->
                val pl = pPaths.getJSONArray(pi)
                List(pl.length()) { j ->
                    val pt = pl.getJSONArray(j)
                    Pair(pt.getDouble(0).toFloat(), pt.getDouble(1).toFloat())
                }
            }
            PipeNetwork(o.getString("nameAr"), o.getInt("color"), paths)
        }

        val sfArr = root.getJSONArray("safetySigns")
        val safetySigns = List(sfArr.length()) { i ->
            val o = sfArr.getJSONObject(i)
            SafetySign(o.getString("code"), o.getString("descAr"), o.getString("count"))
        }

        val pgArr = root.getJSONArray("pagaTags")
        val pagaTags = List(pgArr.length()) { i ->
            val o = pgArr.getJSONObject(i)
            PaGaTag(o.getString("tag"), o.getString("typeAr"), o.getString("typeEn"))
        }

        val hazards = mutableMapOf<Int, String>()
        val hzObj = root.getJSONObject("hazards")
        for (k in hzObj.keys()) {
            hazards[k.toInt()] = hzObj.getString(k)
        }

        val translations = mutableMapOf<String, String>()
        val trObj = root.getJSONObject("translations")
        for (k in trObj.keys()) {
            translations[k] = trObj.getString(k)
        }

        val zonePhotos = mutableMapOf<Int, List<PhotoItem>>()
        val zpPhotosObj = pRoot.getJSONObject("zonePhotos")
        for (k in zpPhotosObj.keys()) {
            val arr = zpPhotosObj.getJSONArray(k)
            zonePhotos[k.toInt()] = List(arr.length()) { idx ->
                val po = arr.getJSONObject(idx)
                PhotoItem(
                    file = po.getString("f"),
                    captionAr = po.optString("c", ""),
                    captionEn = po.optString("en", "")
                )
            }
        }

        val interGalleries = mutableMapOf<String, InterZoneGallery>()
        val igObj = pRoot.getJSONObject("interZoneGalleries")
        for (k in igObj.keys()) {
            val go = igObj.getJSONObject(k)
            val pArr = go.getJSONArray("photos")
            val list = List(pArr.length()) { idx ->
                val po = pArr.getJSONObject(idx)
                PhotoItem(
                    file = po.getString("f"),
                    captionAr = po.optString("c", ""),
                    captionEn = po.optString("en", "")
                )
            }
            interGalleries[k] = InterZoneGallery(
                key = k,
                titleAr = go.getString("title"),
                relationAr = go.getString("relation"),
                photos = list
            )
        }

        val schemaVersion = root.optString("schemaVersion", "1.0.0")
        return PlantDataset(
            schemaVersion = schemaVersion,
            types = types,
            checklists = checklists,
            zones = zones,
            originalEquipment = equipment,
            areaRef = areaRef,
            riskSteps = riskSteps,
            riskReferences = riskReferences,
            zoneSurvey = zoneSurvey,
            zoneDesc = zoneDesc,
            zonePolygons = zonePolygons,
            models3d = models3d,
            nn = nn,
            buildings1 = buildings1,
            photoRacks = photoRacks,
            pipes = pipes,
            safetySigns = safetySigns,
            pagaTags = pagaTags,
            hazards = hazards,
            translations = translations,
            zonePhotos = zonePhotos,
            interZoneGalleries = interGalleries
        )
    }

    // --- Persistence for Register Overlay ---
    data class RegisterOverlay(
        val edited: MutableMap<Int, EquipmentRecord> = mutableMapOf(),
        val added: MutableList<EquipmentRecord> = mutableListOf(),
        val deleted: MutableSet<Int> = mutableSetOf(),
        val modelOverrides: MutableMap<Int, ModelOverride> = mutableMapOf(),
        val logs: MutableList<RegisterChangeLog> = mutableListOf()
    )

    fun loadRegisterOverlay(): RegisterOverlay {
        val raw = prefs.getString("ptw_reg", null) ?: return RegisterOverlay()
        return try {
            val o = JSONObject(raw)
            val edited = mutableMapOf<Int, EquipmentRecord>()
            o.optJSONObject("e")?.let { eObj ->
                for (k in eObj.keys()) {
                    val eo = eObj.getJSONObject(k)
                    val idx = k.toInt()
                    edited[idx] = EquipmentRecord(
                        index = idx,
                        pos = eo.getString("pos"),
                        tag = eo.getString("tag"),
                        desc = eo.getString("desc"),
                        areaId = eo.getInt("area")
                    )
                }
            }
            val added = mutableListOf<EquipmentRecord>()
            o.optJSONArray("add")?.let { aArr ->
                for (i in 0 until aArr.length()) {
                    val ao = aArr.getJSONObject(i)
                    added.add(
                        EquipmentRecord(
                            index = -1,
                            pos = ao.getString("pos"),
                            tag = ao.getString("tag"),
                            desc = ao.getString("desc"),
                            areaId = ao.getInt("area"),
                            isAdded = true,
                            addedIdx = i
                        )
                    )
                }
            }
            val deleted = mutableSetOf<Int>()
            o.optJSONArray("del")?.let { dArr ->
                for (i in 0 until dArr.length()) deleted.add(dArr.getInt(i))
            }
            val modelOv = mutableMapOf<Int, ModelOverride>()
            o.optJSONObject("m")?.let { mObj ->
                for (k in mObj.keys()) {
                    val mo = mObj.getJSONObject(k)
                    modelOv[k.toInt()] = ModelOverride(
                        a = mo.getDouble("a").toFloat(),
                        b = mo.getDouble("b").toFloat(),
                        rot = mo.getDouble("r").toFloat()
                    )
                }
            }
            val logs = mutableListOf<RegisterChangeLog>()
            o.optJSONArray("log")?.let { lArr ->
                for (i in 0 until lArr.length()) {
                    val lo = lArr.getJSONObject(i)
                    logs.add(
                        RegisterChangeLog(
                            timestamp = lo.getString("t"),
                            action = lo.getString("act"),
                            pos = lo.getString("pos"),
                            detail = lo.getString("det"),
                            reason = lo.getString("why")
                        )
                    )
                }
            }
            RegisterOverlay(edited, added, deleted, modelOv, logs)
        } catch (_: Exception) {
            RegisterOverlay()
        }
    }

    fun saveRegisterOverlay(ov: RegisterOverlay) {
        val o = JSONObject()
        val eObj = JSONObject()
        for ((k, v) in ov.edited) {
            eObj.put(k.toString(), JSONObject().apply {
                put("pos", v.pos)
                put("tag", v.tag)
                put("desc", v.desc)
                put("area", v.areaId)
            })
        }
        o.put("e", eObj)

        val aArr = JSONArray()
        for (a in ov.added) {
            aArr.put(JSONObject().apply {
                put("pos", a.pos)
                put("tag", a.tag)
                put("desc", a.desc)
                put("area", a.areaId)
            })
        }
        o.put("add", aArr)

        val dArr = JSONArray()
        for (d in ov.deleted) dArr.put(d)
        o.put("del", dArr)

        val mObj = JSONObject()
        for ((k, m) in ov.modelOverrides) {
            mObj.put(k.toString(), JSONObject().apply {
                put("a", m.a.toDouble())
                put("b", m.b.toDouble())
                put("r", m.rot.toDouble())
            })
        }
        o.put("m", mObj)

        val lArr = JSONArray()
        for (l in ov.logs.takeLast(200)) {
            lArr.put(JSONObject().apply {
                put("t", l.timestamp)
                put("act", l.action)
                put("pos", l.pos)
                put("det", l.detail)
                put("why", l.reason)
            })
        }
        o.put("log", lArr)
        prefs.edit().putString("ptw_reg", o.toString()).apply()
    }

    fun loadCalibration(): List<CalibrationPoint> {
        val raw = prefs.getString("ptw_cal", null)
        val parsed = if (raw != null) {
            try {
                val arr = JSONArray(raw)
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    CalibrationPoint(o.getDouble("wx"), o.getDouble("wy"), o.getDouble("lat"), o.getDouble("lon"))
                }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val seeded = prefs.getBoolean("ptw_ref_resthouse_v1", false)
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
            prefs.edit().putBoolean("ptw_ref_resthouse_v1", true).apply()
            return defaultCal
        }
        if (!seeded) {
            prefs.edit().putBoolean("ptw_ref_resthouse_v1", true).apply()
        }
        return parsed
    }

    fun saveCalibration(cal: List<CalibrationPoint>) {
        val arr = JSONArray()
        for (c in cal) {
            arr.put(JSONObject().apply {
                put("wx", c.wx)
                put("wy", c.wy)
                put("lat", c.lat)
                put("lon", c.lon)
            })
        }
        prefs.edit().putString("ptw_cal", arr.toString()).apply()
    }

    fun loadTrack(): List<TrackPoint> {
        val raw = prefs.getString("ptw_trk", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val a = arr.getJSONArray(i)
                TrackPoint(a.getLong(0), a.getDouble(1), a.getDouble(2), a.getInt(3))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTrack(trk: List<TrackPoint>) {
        val arr = JSONArray()
        for (t in trk) {
            arr.put(JSONArray().apply {
                put(t.timeMs)
                put(t.lat)
                put(t.lon)
                put(t.accMeters)
            })
        }
        prefs.edit().putString("ptw_trk", arr.toString()).apply()
    }

    fun loadGeoPrefs(): GeoPrefs {
        return GeoPrefs(
            highAccuracy = prefs.getBoolean("geo_hi", true),
            autoResume = prefs.getBoolean("geo_resume", false),
            hazardAlertNotification = prefs.getBoolean("geo_alert", true),
            hazardVibrate = prefs.getBoolean("geo_vib", true)
        )
    }

    fun saveGeoPrefs(g: GeoPrefs) {
        prefs.edit()
            .putBoolean("geo_hi", g.highAccuracy)
            .putBoolean("geo_resume", g.autoResume)
            .putBoolean("geo_alert", g.hazardAlertNotification)
            .putBoolean("geo_vib", g.hazardVibrate)
            .apply()
    }

    fun loadCheckedItems(): Set<String> {
        return prefs.getStringSet("ptw_ck_checked", emptySet()) ?: emptySet()
    }

    fun saveCheckedItems(items: Set<String>) {
        prefs.edit().putStringSet("ptw_ck_checked", items).apply()
    }
}
