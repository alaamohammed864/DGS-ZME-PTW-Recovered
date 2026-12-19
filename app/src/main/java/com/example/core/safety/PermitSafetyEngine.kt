package com.example.core.safety

/**
 * Pure JVM domain rules for Phase (د): Permits, SIMOPS matrix, Dynamic Checklists,
 * Gas test limit checks, Emergency defaults, JSA models, and Quiz scoring.
 * Mirrors web/js/core/safetyEngine.js with identical logic and thresholds.
 */
object PermitSafetyEngine {

    enum class PermitType(val code: String, val labelAr: String, val labelEn: String, val colorHex: String) {
        HOT_WORK("HOT_WORK", "عمل ساخن", "Hot Work", "#DC2626"),
        CONFINED_SPACE("CONFINED_SPACE", "فضاء محصور", "Confined Space", "#7C3AED"),
        EXCAVATION("EXCAVATION", "حفر", "Excavation", "#B45309"),
        ELECTRICAL("ELECTRICAL", "كهرباء / LOTO", "Electrical / LOTO", "#CA8A04"),
        GENERAL("GENERAL", "عمل عام", "General Work", "#2563EB");

        companion object {
            fun fromCode(code: String): PermitType =
                entries.firstOrNull { it.code == code } ?: GENERAL
        }
    }

    enum class PermitStatus(val code: String, val labelAr: String, val labelEn: String, val colorHex: String) {
        DRAFT("DRAFT", "مسودة", "Draft", "#64748B"),
        APPROVED("APPROVED", "معتمد", "Approved", "#0284C7"),
        ACTIVE("ACTIVE", "نشط", "Active", "#16A34A"),
        CLOSED("CLOSED", "مغلق", "Closed", "#334155");

        fun next(): PermitStatus? = when (this) {
            DRAFT -> APPROVED
            APPROVED -> ACTIVE
            ACTIVE -> CLOSED
            CLOSED -> null
        }

        fun canTransitionTo(target: PermitStatus): Boolean = when (this) {
            DRAFT -> target == APPROVED || target == CLOSED
            APPROVED -> target == ACTIVE || target == DRAFT || target == CLOSED
            ACTIVE -> target == CLOSED
            CLOSED -> false
        }

        companion object {
            fun fromCode(code: String): PermitStatus =
                entries.firstOrNull { it.code == code } ?: DRAFT
        }
    }

    data class PermitRecord(
        val id: String,
        val permitNo: String,
        val type: PermitType,
        val areaId: Int,
        val title: String,
        val contractor: String,
        val source: String,
        val durationHours: Int,
        val status: PermitStatus,
        val checkedKeys: Set<String> = emptySet(),
        val signedBy: String = "",
        val createdAtMs: Long = 0L,
        val updatedAtMs: Long = 0L,
        val notes: String = ""
    )

    data class ChecklistTemplateItem(
        val key: String,
        val textAr: String,
        val textEn: String,
        val required: Boolean = true
    )

    fun checklistForType(type: PermitType): List<ChecklistTemplateItem> = when (type) {
        PermitType.HOT_WORK -> listOf(
            ChecklistTemplateItem("hw_1", "إزالة أو تغطية المواد القابلة للاشتعال ضمن نطاق 15 م", "Remove or shield flammables within 15 m"),
            ChecklistTemplateItem("hw_2", "اختبار الغازات (LEL = 0%) قبل البدء وبشكل دوري", "Verify gas test (LEL = 0%) before and during work"),
            ChecklistTemplateItem("hw_3", "توفير طفاية حريق مناسبة ومراقب حريق (Fire Watch)", "Assign Fire Watch and suitable extinguisher"),
            ChecklistTemplateItem("hw_4", "عزل وتفريغ الخطوط والمعدات المجاورة", "Isolate and depressurize adjacent lines/vessels"),
            ChecklistTemplateItem("hw_5", "فحص كوابل اللحام/القواطع ومعدات الوقاية المقاومة للهب", "Inspect welding leads and FR PPE")
        )
        PermitType.CONFINED_SPACE -> listOf(
            ChecklistTemplateItem("cs_1", "عزل كامل وفصل إيجابي (Blinding / Spade) وLOTO", "Positive isolation (blinding/spading) and LOTO"),
            ChecklistTemplateItem("cs_2", "اختبار الغاز (O2 19.5–23.5%، LEL < 5%، H2S < 5 ppm)", "Gas test verified (O2, LEL, H2S, CO)"),
            ChecklistTemplateItem("cs_3", "تهوية ميكانيكية مستمرة وتعيين مراقب دخول (Standby)", "Continuous ventilation and Standby Attendant"),
            ChecklistTemplateItem("cs_4", "خطة إنقاذ وجهاز تنفس (SCBA/Escape) وحزام أمان", "Rescue plan, harness, and breathing apparatus ready"),
            ChecklistTemplateItem("cs_5", "سجل دخول وخروج العاملين والتحقق من الإضاءة الآمنة", "Entry log maintained with intrinsically safe lighting")
        )
        PermitType.EXCAVATION -> listOf(
            ChecklistTemplateItem("ex_1", "مسح وكشف الخدمات الأرضية (كابلات/أنابيب/اتصالات)", "Locate underground utilities (cables/pipelines)"),
            ChecklistTemplateItem("ex_2", "تدعيم الجوانب أو ميول آمنة وتحديد نقاط الدخول/الخروج", "Shoring/sloping and safe access/egress ladders"),
            ChecklistTemplateItem("ex_3", "حواجز ولوحات تحذيرية وإضاءة ليلية حول الحفر", "Barricades, warning signage, and night lighting"),
            ChecklistTemplateItem("ex_4", "اختبار غاز للحفر الأعمق من 1.2 م عند الاقتراب من هيدروكربون", "Gas test for trenches > 1.2 m near hydrocarbon areas"),
            ChecklistTemplateItem("ex_5", "إبعاد نواتج الحفر والمعدات الثقيلة مسافة آمنة", "Keep spoil piles and heavy vehicles clear of edge")
        )
        PermitType.ELECTRICAL -> listOf(
            ChecklistTemplateItem("el_1", "عزل القاطع وتنفيذ قفل ووسم (LOTO) معتمد", "Isolate breaker and apply Lockout/Tagout (LOTO)"),
            ChecklistTemplateItem("el_2", "فحص انعدام الجهد بجهاز معاير ومعتمد", "Verify zero energy with calibrated voltage tester"),
            ChecklistTemplateItem("el_3", "أدوات معزولة ومعدات وقاية من القوس الكهربائي", "Insulated tools and arc-flash PPE verified"),
            ChecklistTemplateItem("el_4", "تأريض الأجزاء المعزولة عند الجهد المتوسط/العالي", "Temporary earthing applied where required"),
            ChecklistTemplateItem("el_5", "مراعاة أنظمة الإطفاء الغازي (INERGEN) وغرف البطاريات", "Verify INERGEN/battery room hazard controls")
        )
        PermitType.GENERAL -> listOf(
            ChecklistTemplateItem("gn_1", "إحاطة فريق العمل (Toolbox Talk) بنطاق المخاطر", "Conduct Toolbox Talk on task scope & hazards"),
            ChecklistTemplateItem("gn_2", "فحص الأدوات والمعدات ومعدات الوقاية الأساسية", "Inspect hand tools and standard PPE"),
            ChecklistTemplateItem("gn_3", "معرفة أقرب نقطة تجمع ومسار هروب وطفاية", "Confirm nearest muster point, exit route & extinguisher"),
            ChecklistTemplateItem("gn_4", "تأمين وترتيب موقع العمل (Housekeeping)", "Barricade work zone and maintain housekeeping")
        )
    }

    fun isChecklistComplete(permit: PermitRecord): Boolean {
        val requiredKeys = checklistForType(permit.type).filter { it.required }.map { it.key }
        return requiredKeys.all { it in permit.checkedKeys }
    }

    enum class SimopsSeverity(val code: String, val labelAr: String, val labelEn: String) {
        CRITICAL("CRITICAL", "تعارض حرج", "Critical Conflict"),
        WARNING("WARNING", "تحذير تداخل", "Overlap Warning")
    }

    data class SimopsConflict(
        val permitAId: String,
        val permitANo: String,
        val permitBId: String,
        val permitBNo: String,
        val areaA: Int,
        val areaB: Int,
        val sameArea: Boolean,
        val severity: SimopsSeverity,
        val reasonAr: String,
        val reasonEn: String
    )

    fun evaluateSimops(permits: List<PermitRecord>, neighbors: Map<Int, List<Int>>): List<SimopsConflict> {
        val live = permits.filter { it.status == PermitStatus.APPROVED || it.status == PermitStatus.ACTIVE }
        val conflicts = mutableListOf<SimopsConflict>()
        for (i in live.indices) {
            for (j in i + 1 until live.size) {
                val a = live[i]
                val b = live[j]
                val same = a.areaId == b.areaId
                val adj = !same && (
                    neighbors[a.areaId]?.contains(b.areaId) == true ||
                        neighbors[b.areaId]?.contains(a.areaId) == true
                    )
                if (!same && !adj) continue

                val pair = setOf(a.type, b.type)
                val flareInvolved = a.areaId == 26 || b.areaId == 26
                val severity: SimopsSeverity
                val reasonAr: String
                val reasonEn: String

                when {
                    same && PermitType.HOT_WORK in pair && PermitType.CONFINED_SPACE in pair -> {
                        severity = SimopsSeverity.CRITICAL
                        reasonAr = "عمل ساخن متزامن مع فضاء محصور في المنطقة ${a.areaId}"
                        reasonEn = "Hot Work overlapping Confined Space in Zone ${a.areaId}"
                    }
                    same && flareInvolved && PermitType.HOT_WORK in pair -> {
                        severity = SimopsSeverity.CRITICAL
                        reasonAr = "عمل ساخن داخل منطقة المشاعل (26) بالتزامن مع تصريح آخر"
                        reasonEn = "Hot Work in Flare Zone 26 with concurrent permit"
                    }
                    same && PermitType.ELECTRICAL in pair && PermitType.EXCAVATION in pair -> {
                        severity = SimopsSeverity.CRITICAL
                        reasonAr = "أعمال حفر متزامنة مع أعمال كهربائية في المنطقة ${a.areaId}"
                        reasonEn = "Excavation overlapping Electrical work in Zone ${a.areaId}"
                    }
                    same && a.type == PermitType.HOT_WORK && b.type == PermitType.HOT_WORK -> {
                        severity = SimopsSeverity.CRITICAL
                        reasonAr = "تصريحا عمل ساخن متزامنان في المنطقة ${a.areaId}"
                        reasonEn = "Multiple Hot Work permits in Zone ${a.areaId}"
                    }
                    same -> {
                        severity = SimopsSeverity.WARNING
                        reasonAr = "تصريحان متزامنان في نفس المنطقة ${a.areaId} — يتطلب تنسيق مشرفين"
                        reasonEn = "Concurrent permits in Zone ${a.areaId} — supervisor coordination needed"
                    }
                    PermitType.HOT_WORK in pair && (PermitType.CONFINED_SPACE in pair || flareInvolved) -> {
                        severity = SimopsSeverity.CRITICAL
                        reasonAr = "عمل ساخن بمحاذاة فضاء محصور/مشاعل (منطقة ${a.areaId} و${b.areaId})"
                        reasonEn = "Hot Work adjacent to Confined Space/Flare (Zones ${a.areaId} & ${b.areaId})"
                    }
                    else -> {
                        severity = SimopsSeverity.WARNING
                        reasonAr = "أعمال متجاورة بين المنطقتين ${a.areaId} و${b.areaId}"
                        reasonEn = "Adjacent simultaneous work between Zones ${a.areaId} & ${b.areaId}"
                    }
                }
                conflicts.add(
                    SimopsConflict(a.id, a.permitNo, b.id, b.permitNo, a.areaId, b.areaId, same, severity, reasonAr, reasonEn)
                )
            }
        }
        return conflicts.sortedByDescending { it.severity == SimopsSeverity.CRITICAL }
    }

    enum class GasLevel(val code: String, val labelAr: String, val labelEn: String, val colorHex: String) {
        SAFE("SAFE", "آمن", "Safe", "#16A34A"),
        WARNING("WARNING", "تحذير", "Warning", "#D97706"),
        DANGER("DANGER", "خطر", "Danger", "#DC2626")
    }

    data class GasTestRecord(
        val id: String,
        val areaId: Int,
        val permitNo: String,
        val o2Percent: Double,
        val lelPercent: Double,
        val h2sPpm: Double,
        val coPpm: Double,
        val testerName: String,
        val deviceId: String,
        val timestampMs: Long,
        val level: GasLevel,
        val alerts: List<String>
    )

    data class GasEvaluation(
        val level: GasLevel,
        val alertsAr: List<String>,
        val alertsEn: List<String>
    )

    fun evaluateGasReading(o2Percent: Double, lelPercent: Double, h2sPpm: Double, coPpm: Double): GasEvaluation {
        var level = GasLevel.SAFE
        val alertsAr = mutableListOf<String>()
        val alertsEn = mutableListOf<String>()

        fun raise(to: GasLevel, ar: String, en: String) {
            if (to.ordinal > level.ordinal) level = to
            alertsAr.add(ar)
            alertsEn.add(en)
        }

        if (o2Percent < 19.5 || o2Percent > 23.5) {
            raise(GasLevel.DANGER, "نسبة O2 خارج النطاق الآمن ($o2Percent%)", "O2 outside safe range ($o2Percent%)")
        }
        when {
            lelPercent >= 10.0 -> raise(GasLevel.DANGER, "LEL تجاوز حد الخطر ($lelPercent% ≥ 10%)", "LEL DANGER ($lelPercent% >= 10%)")
            lelPercent >= 5.0 -> raise(GasLevel.WARNING, "LEL مرتفع ($lelPercent% ≥ 5%)", "LEL WARNING ($lelPercent% >= 5%)")
        }
        when {
            h2sPpm >= 10.0 -> raise(GasLevel.DANGER, "H2S تجاوز حد الخطر ($h2sPpm ppm ≥ 10)", "H2S DANGER ($h2sPpm ppm >= 10)")
            h2sPpm >= 5.0 -> raise(GasLevel.WARNING, "H2S مرتفع ($h2sPpm ppm ≥ 5)", "H2S WARNING ($h2sPpm ppm >= 5)")
        }
        when {
            coPpm >= 35.0 -> raise(GasLevel.DANGER, "CO تجاوز حد الخطر ($coPpm ppm ≥ 35)", "CO DANGER ($coPpm ppm >= 35)")
            coPpm >= 25.0 -> raise(GasLevel.WARNING, "CO مرتفع ($coPpm ppm ≥ 25)", "CO WARNING ($coPpm ppm >= 25)")
        }
        return GasEvaluation(level, alertsAr, alertsEn)
    }

    data class EmergencyContact(
        val id: String,
        val roleAr: String,
        val roleEn: String,
        val phone: String,
        val isPlaceholder: Boolean = true
    )

    val DEFAULT_EMERGENCY_CONTACTS = listOf(
        EmergencyContact("ccr", "غرفة التحكم الرئيسية (CCR)", "Central Control Room (CCR)", "0000", true),
        EmergencyContact("fire", "الإطفاء والاستجابة للطوارئ", "Fire Brigade & ERT", "115", true),
        EmergencyContact("hse", "مشرف السلامة المناوب (HSE)", "HSE Duty Officer", "0000", true),
        EmergencyContact("med", "العيادة / الإسعاف الميداني", "Medical / First Aid", "122", true)
    )

    data class IncidentReport(
        val id: String,
        val areaId: Int,
        val typeCode: String, // FIRE, GAS, H2S, MEDICAL, SPILL, OTHER
        val description: String,
        val reporter: String,
        val timestampMs: Long
    )

    data class JsaStep(
        val task: String,
        val hazard: String,
        val control: String,
        val riskLevel: String = "MED" // LOW, MED, HIGH
    )

    data class JsaRecord(
        val id: String,
        val title: String,
        val areaId: Int,
        val permitNo: String,
        val steps: List<JsaStep>,
        val preparerName: String,
        val supervisorName: String,
        val signatureSvgPath: String, // Normalized stroke polyline JSON/SVG path
        val supervisorSignaturePath: String = "",
        val createdAtMs: Long
    )

    data class QuizQuestionItem(
        val id: String,
        val level: String,
        val questionAr: String,
        val questionEn: String,
        val optionsAr: List<String>,
        val optionsEn: List<String>,
        val correctIndex: Int,
        val explanationAr: String,
        val explanationEn: String
    )

    data class QuizAttemptRecord(
        val id: String,
        val level: String,
        val traineeName: String,
        val score: Int,
        val total: Int,
        val percent: Int,
        val passed: Boolean,
        val timestampMs: Long,
        val certificateId: String
    )

    fun scoreQuizAttempt(correctCount: Int, totalCount: Int, passPercent: Int = 80): Pair<Int, Boolean> {
        if (totalCount <= 0) return 0 to false
        val pct = (correctCount * 100) / totalCount
        return pct to (pct >= passPercent)
    }

    fun nextCertificateId(timestampMs: Long, level: String): String {
        val code = level.take(3).uppercase()
        val tail = ((timestampMs / 1000L) % 100_000L).toString().padStart(5, '0')
        return "PTW-$code-$tail"
    }
}
