package com.example.engines

import com.example.data.AnabinInstitutionRecord
import com.example.data.KnowledgePackRepository
import com.example.data.ProgramItem
import com.example.data.SecurityAdvisory
import com.example.data.VisaMission
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

// ───────────────────────────────────────────────────────────────────────────
// 1. Deterministic EUR + PKR Cost Estimator
// ───────────────────────────────────────────────────────────────────────────

data class CostItem(
    val category: String,
    val label: String,
    val eur: Double,
    val localAmount: Double,
    val note: String,
)

data class CostEstimateRequest(
    val uniAssistProgramCount: Int = 3,
    val directPortalProgramCount: Int = 2,
    val degreeLevel: String = "MASTER",
    val federalStateCode: String = "NW",
    val universityKey: String? = null,
    val semesterContributionEur: Double = 315.0,
    val includeBlockedAccount: Boolean = true,
    val includeSwiftBuffer: Boolean = true,
    val includeIelts: Boolean = true,
    val includeGre: Boolean = false,
    val includeTestAs: Boolean = false,
    val includeZab: Boolean = false,
    val includeLocalAttestation: Boolean = true,
    val eurToLocalRate: Double? = null,
)

data class CostEstimateResponse(
    val countryCode: String,
    val currencyCode: String,
    val eurToLocalRate: Double,
    val intakeCycle: String,
    val uniAssistFeeEur: Double,
    val tuitionFirstSemesterEur: Double,
    val upfrontPreDepartureEur: Double,
    val upfrontPreDepartureLocal: Double,
    val grandTotalYear1Eur: Double,
    val grandTotalYear1Local: Double,
    val items: List<CostItem>,
    val warnings: List<String>,
)

object CostEstimator {
    fun computeUniAssistFee(programCount: Int, firstFee: Double = 75.0, additionalFee: Double = 30.0): Double {
        if (programCount <= 0) return 0.0
        return round2(firstFee + additionalFee * (programCount - 1))
    }

    fun resolveTuitionForSelection(
        intake: KnowledgePackRepository.IntakePack,
        federalStateCode: String,
        degreeLevel: String,
        universityKey: String?,
    ): Pair<Double, String> {
        val state = federalStateCode.uppercase().trim()
        if (!universityKey.isNullOrBlank()) {
            val normKey = universityKey.lowercase().trim()
            val entry = intake.bayHigOptIn.firstOrNull { it.universityKey.lowercase() == normKey }
            if (entry != null) {
                if (degreeLevel == "STUDIENKOLLEG") {
                    return 0.0 to "Public Studienkollegs charge €0 tuition."
                }
                val low = if (degreeLevel == "BACHELOR") entry.bachelorLow else entry.masterLow
                val high = if (degreeLevel == "BACHELOR") entry.bachelorHigh else entry.masterHigh
                return high to "${entry.name} (${entry.effectiveNote}) — range €${fmt(low)}–€${fmt(high)}/sem (estimate uses upper band €${fmt(high)} safely)."
            }
        }
        if (state == intake.bwStateCode.uppercase() && degreeLevel != "STUDIENKOLLEG") {
            return intake.bwNonEuTuition to "Baden-Württemberg state-wide non-EU tuition (€${fmt(intake.bwNonEuTuition)}/semester)."
        }
        return 0.0 to "€0 general tuition for public universities in $state (verify program-specific exceptions)."
    }

    fun estimate(
        pack: KnowledgePackRepository.LoadedPack,
        req: CostEstimateRequest,
    ): CostEstimateResponse {
        val country = pack.countryPack
        val intake = pack.intakePack
        val rate = req.eurToLocalRate ?: country.eurToLocalFallbackRate
        require(rate.isFinite() && rate > 0.0) { "EUR exchange rate must be a finite positive number." }
        val items = mutableListOf<CostItem>()
        val warnings = mutableListOf<String>()

        fun addItem(category: String, label: String, eur: Double, note: String, localOverride: Double? = null) {
            items += CostItem(
                category = category,
                label = label,
                eur = round2(eur),
                localAmount = round2(localOverride ?: (eur * rate)),
                note = note,
            )
        }

        // 1. Applications
        val uaFee = computeUniAssistFee(req.uniAssistProgramCount, intake.uniAssistFirstFee, intake.uniAssistAdditionalFee)
        if (req.uniAssistProgramCount > 0) {
            addItem(
                "Applications",
                "Uni-Assist (${req.uniAssistProgramCount} program(s): €${fmt(intake.uniAssistFirstFee)} + €${fmt(intake.uniAssistAdditionalFee)}×${max(0, req.uniAssistProgramCount - 1)})",
                uaFee,
                "Applies identically to Full & VPD applications in the same semester. No waivers exist.",
            )
        }
        if (req.directPortalProgramCount > 0) {
            addItem(
                "Applications",
                "Direct University Portals (${req.directPortalProgramCount} program(s))",
                0.0,
                "Typically €0 fee (apply directly on RWTHonline, Campo, C@MPUS, TUCaN, STiNE, MOIN, unisono, etc.).",
            )
        }

        // 2. APS (explicitly €0 for Pakistan)
        if (country.apsRequired) {
            addItem("Verification", "APS Certificate Fee", 0.0, country.apsSummary)
        } else {
            addItem("Verification", "APS Certificate (Exempt)", 0.0, country.apsSummary)
        }

        // 3. Local attestation chain (IBCC, HEC DAS, MOFA)
        if (req.includeLocalAttestation) {
            for (step in country.attestationSteps) {
                if (step.optionalForLocalBoard) continue
                val localCost = step.feeLocal * step.docsEstimate
                addItem(
                    "Attestation",
                    "${step.authority} (~${step.docsEstimate} documents)",
                    localCost / rate,
                    "${step.scope} (${step.typicalDays})",
                    localOverride = localCost,
                )
            }
            if (!country.hagueApostilleValid && country.hagueObjectionWarning.isNotBlank()) {
                warnings += country.hagueObjectionWarning
            }
        }

        // 4. Exams & ZAB
        if (req.includeIelts) {
            addItem("Exams", "IELTS Academic", intake.ieltsFeeEur, "Typical exam fee (varies slightly by center/FX).")
        }
        if (req.includeGre) {
            addItem("Exams", "GRE General Test", intake.greFeeEur, "Required by select TU9 STEM Master's (e.g., RWTH, TUM Informatics).")
        }
        if (req.includeTestAs) {
            addItem("Exams", "TestAS (Digital)", intake.testAsFeeEur, "Mainly for 12-yr HSSC / Studienkolleg or select Bachelor's tracks.")
        }
        if (req.includeZab) {
            addItem("Verification", "ZAB Statement of Comparability (Zeugnisbewertung)", intake.zabFeeEur, "Required only for H+/- institutions or unlisted degrees.")
        }

        // 5. Tuition & Semesterbeitrag
        val (tuition, tuitionNote) = resolveTuitionForSelection(intake, req.federalStateCode, req.degreeLevel, req.universityKey)
        addItem("University Fees", "First Semester Non-EU Tuition", tuition, tuitionNote)
        if (tuition > 0) warnings += "Tuition applies: $tuitionNote"
        addItem(
            "University Fees",
            "First Semester Contribution (Semesterbeitrag)",
            req.semesterContributionEur,
            "Mandatory admin + student union fee (often bundles Deutschlandsemesterticket).",
        )

        // 6. Visa Fee
        addItem("Visa", "National Student Visa Fee (Section 16b)", country.visaFeeEur, "Payable at embassy/consulate appointment.")

        // 7. Blocked Account
        if (req.includeBlockedAccount) {
            addItem(
                "Blocked Account",
                "Blocked Account Deposit (12 × €${fmt(intake.blockedMonthlyEur)}/month)",
                intake.blockedAnnualEur,
                "Your own living money paid back monthly in Germany via Expatrio/Fintiba.",
            )
            addItem(
                "Blocked Account",
                "Provider Setup Fee (Expatrio/Fintiba)",
                intake.blockedSetupFeeEur,
                "Separate fintech service fee. Remember: Expatrio is NOT an application portal.",
            )
            if (req.includeSwiftBuffer) {
                addItem(
                    "Blocked Account",
                    "Recommended SWIFT Wire Fee Buffer",
                    intake.swiftBufferEur,
                    "Protects against intermediary bank deductions leaving balance below €${fmt(intake.blockedAnnualEur)} (excess refunded).",
                )
            }
        }

        val preDepCategories = setOf("Applications", "Verification", "Attestation", "Exams", "Visa")
        val grandEur = round2(items.sumOf { it.eur })
        val grandLocal = round2(items.sumOf { it.localAmount })
        val preDepEur = round2(items.filter { it.category in preDepCategories }.sumOf { it.eur })
        val preDepLocal = round2(items.filter { it.category in preDepCategories }.sumOf { it.localAmount })

        if (country.remonstrationAbolished && country.remonstrationNote.isNotBlank()) {
            warnings += country.remonstrationNote
        }

        return CostEstimateResponse(
            countryCode = country.countryCode,
            currencyCode = country.currencyCode,
            eurToLocalRate = rate,
            intakeCycle = intake.intakeCycle,
            uniAssistFeeEur = uaFee,
            tuitionFirstSemesterEur = tuition,
            upfrontPreDepartureEur = preDepEur,
            upfrontPreDepartureLocal = preDepLocal,
            grandTotalYear1Eur = grandEur,
            grandTotalYear1Local = grandLocal,
            items = items,
            warnings = warnings.filter { it.isNotBlank() },
        )
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun fmt(v: Double): String = String.format(Locale.US, "%,.0f", v)
}

// ───────────────────────────────────────────────────────────────────────────
// 2. Modified Bavarian Grade Converter & Anabin H+/H+/- /H- Fuzzy Matcher
// ───────────────────────────────────────────────────────────────────────────

data class BavarianGradeResult(
    val germanGrade: Double,
    val exactUntruncated: Double,
    val descriptor: String,
    val competitivenessSummary: String,
    val uniAssistWarning: String,
)

data class AnabinMatch(
    val id: String,
    val nameOfficial: String,
    val city: String,
    val sector: String,
    val anabinStatus: String,
    val hecRecognized: Boolean,
    val score: Double,
    val notes: String,
)

data class AnabinCheckResult(
    val query: String,
    val bestMatch: AnabinMatch?,
    val alternatives: List<AnabinMatch>,
    val qualificationLabel: String,
    val germanRoute: String,
    val routeSummary: String,
    val nextSteps: List<String>,
    val apsRequired: Boolean,
    val hagueApostilleValid: Boolean,
    val warnings: List<String>,
)

object AnabinAndGradeEngine {

    /**
     * KMK Modified Bavarian Formula with 1-decimal truncation (never rounding up!):
     * X = 1 + 3 * (N_max - N_d) / (N_max - N_min), clamped [1.0, 5.0], floored to 0.1.
     */
    fun computeModifiedBavarianGrade(
        obtainedGrade: Double,
        maxGrade: Double = 4.0,
        minPassingDegreeGrade: Double = 2.0,
    ): BavarianGradeResult {
        require(obtainedGrade.isFinite() && maxGrade.isFinite() && minPassingDegreeGrade.isFinite()) {
            "Grade inputs must be finite numbers."
        }
        require(maxGrade > minPassingDegreeGrade) { "N_max must be strictly greater than N_min." }

        val rawExact = when {
            obtainedGrade >= maxGrade -> 1.0
            obtainedGrade < minPassingDegreeGrade -> 5.0
            else -> 1.0 + 3.0 * ((maxGrade - obtainedGrade) / (maxGrade - minPassingDegreeGrade))
        }
        val exact = rawExact.coerceIn(1.0, 5.0)
        val truncated = floor(exact * 10.0 + 1e-9) / 10.0

        val (descriptor, summary) = when {
            truncated <= 1.5 -> "Sehr gut (Very Good)" to
                "Highly competitive for TU9 NC Master's programs (TUM, RWTH, KIT, LMU) and DAAD scholarships."
            truncated <= 2.5 -> "Gut (Good)" to
                "Meets the common 2.5 German Master's cutoff for most public universities and HAWs. Verify exact ECTS match."
            truncated <= 3.5 -> "Befriedigend (Satisfactory)" to
                "Target open-admission (non-NC) public universities & HAWs with flexible cutoffs (2.7–3.0 or passing degree)."
            truncated <= 4.0 -> "Ausreichend (Sufficient)" to
                "Limited Master's options; focus on non-NC programs without minimum grade cutoffs."
            else -> "Nicht ausreichend (Below passing minimum)" to
                "Below the minimum degree-awarding grade entered. Double-check your university's official N_min."
        }

        val warning = "Uni-Assist Pakistan Rule: Attach official proof of your university's MINIMUM OVERALL CGPA " +
            "required to award the degree (here N_min=$minPassingDegreeGrade), NOT the single-course pass mark."

        return BavarianGradeResult(
            germanGrade = truncated,
            exactUntruncated = round(exact * 10000.0) / 10000.0,
            descriptor = descriptor,
            competitivenessSummary = summary,
            uniAssistWarning = warning,
        )
    }

    fun checkAnabinAndRoute(
        pack: KnowledgePackRepository.LoadedPack,
        universityQuery: String,
        qualificationId: String = "PK_BS_BE_16YR",
    ): AnabinCheckResult {
        val country = pack.countryPack
        val qNorm = universityQuery.lowercase().trim()

        val scored = pack.anabinInstitutions
            .filter { it.countryCode.equals(country.countryCode, ignoreCase = true) }
            .map { inst ->
                val candidates = listOf(inst.nameOfficial.lowercase()) + inst.aliases.map { it.lowercase() }
                val bestScore = candidates.maxOfOrNull { cand ->
                    max(similarityScore(qNorm, cand), partialRatio(qNorm, cand) * 0.96)
                } ?: 0.0
                AnabinMatch(
                    id = inst.id,
                    nameOfficial = inst.nameOfficial,
                    city = inst.city,
                    sector = inst.sector,
                    anabinStatus = inst.anabinStatus,
                    hecRecognized = inst.hecRecognized,
                    score = round(bestScore * 10.0) / 10.0,
                    notes = inst.notes,
                )
            }
            .sortedByDescending { it.score }

        val best = scored.firstOrNull()?.takeIf { it.score >= 58.0 }
        val alternatives = if (best != null) scored.drop(1).take(3) else scored.take(3)

        val matchedRoute = country.educationRoutes.firstOrNull { it.qualificationId == qualificationId }
            ?: country.educationRoutes.lastOrNull()
        val nextSteps = (matchedRoute?.options ?: emptyList()).toMutableList()
        if (!country.apsRequired) {
            nextSteps += "APS Status: NOT required for ${country.countryName}."
        }

        val warnings = mutableListOf<String>()
        when {
            best == null -> warnings += "No exact high-confidence match in the local seed index. Verify directly on https://anabin.kmk.org (Institutionen → Pakistan) and request a ZAB Zeugnisbewertung (https://zab.kmk.org) if unlisted."
            best.anabinStatus == "H+/-" -> warnings += "${best.nameOfficial} is classified as H+/- (conditional/case-by-case, common for distance-learning or affiliated campuses). Apply for a digital ZAB Statement of Comparability (zab.kmk.org) or confirm directly with your target German university."
            best.anabinStatus == "H-" -> warnings += "${best.nameOfficial} is classified as H- (NOT recognized). Degrees from H- institutions cannot be used for German university admissions or student visas."
        }
        if (!country.hagueApostilleValid && country.hagueObjectionWarning.isNotBlank()) {
            warnings += country.hagueObjectionWarning
        }

        return AnabinCheckResult(
            query = universityQuery,
            bestMatch = best,
            alternatives = alternatives,
            qualificationLabel = matchedRoute?.label ?: qualificationId,
            germanRoute = matchedRoute?.germanRoute ?: "CHECK_ANABIN",
            routeSummary = matchedRoute?.summary ?: "",
            nextSteps = nextSteps,
            apsRequired = country.apsRequired,
            hagueApostilleValid = country.hagueApostilleValid,
            warnings = warnings,
        )
    }

    private fun similarityScore(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 100.0
        val dist = levenshtein(a, b)
        val base = (1.0 - dist.toDouble() / max(a.length, b.length)) * 100.0
        val tokensA = a.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
        val tokenBonus = if (tokensA.isNotEmpty() && tokensB.isNotEmpty()) {
            val inter = tokensA.intersect(tokensB).size.toDouble()
            (inter / tokensA.size.toDouble()) * 92.0
        } else 0.0
        return max(base, tokenBonus)
    }

    private fun partialRatio(shorter: String, longer: String): Double {
        val (s, l) = if (shorter.length <= longer.length) shorter to longer else longer to shorter
        if (s.isEmpty()) return 0.0
        if (l.contains(s)) return 100.0
        var best = 0.0
        val win = s.length
        for (i in 0..(l.length - win)) {
            val sub = l.substring(i, i + win)
            val ratio = (1.0 - levenshtein(s, sub).toDouble() / win) * 100.0
            if (ratio > best) best = ratio
        }
        return best
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}

// ───────────────────────────────────────────────────────────────────────────
// 3. Reverse Admission & Visa Timeline Planner (Islamabad vs. Karachi)
// ───────────────────────────────────────────────────────────────────────────

data class TimelineMilestone(
    val phase: String,
    val targetDate: String,
    val windowLabel: String,
    val title: String,
    val details: String,
    val severity: String = "INFO", // INFO | ACTION | CRITICAL
)

data class TimelineResponse(
    val countryCode: String,
    val intakeCycle: String,
    val missionName: String,
    val missionCity: String,
    val estimatedPortalWaitMonths: String,
    val lectureStartDate: String,
    val remonstrationWarning: String?,
    val onTrackStatus: String,
    val milestones: List<TimelineMilestone>,
    val securityAlerts: List<SecurityAdvisory>,
)

object TimelineAndVisaPlanner {

    fun buildReverseTimeline(
        pack: KnowledgePackRepository.LoadedPack,
        residenceRegion: String = "Punjab",
        usesUniAssist: Boolean = true,
        programDeadline: LocalDate? = null,
        todayOverride: LocalDate? = null,
    ): TimelineResponse {
        val country = pack.countryPack
        val intake = pack.intakePack
        val today = todayOverride ?: LocalDate.now()

        val lectureStart = runCatching { LocalDate.parse(intake.lectureStartApprox) }
            .getOrDefault(LocalDate.of(2027, 10, 18))
        val stdDeadline = programDeadline ?: runCatching { LocalDate.parse(intake.statutoryStandardDeadline) }
            .getOrDefault(LocalDate.of(2027, 7, 15))

        val mission = resolveMission(country.missions, residenceRegion)
        val waitMin = mission.waitMonthsMin
        val waitMax = mission.waitMonthsMax
        val postWkMax = mission.postApptWeeksMax

        val arrivalTarget = lectureStart.minusDays(14)
        val visaDecisionBuffer = arrivalTarget.minusDays(10)
        val biometricApptTarget = visaDecisionBuffer.minusWeeks(postWkMax.toLong())
        val portalSubmitLatest = biometricApptTarget.minusDays((waitMax * 30.4).toLong())
        val uniAssistSubmit = if (usesUniAssist) stdDeadline.minusWeeks(6) else stdDeadline.minusDays(10)
        val attestationStart = minOf(uniAssistSubmit.minusWeeks(5), LocalDate.of(2027, 2, 15))
        val examTarget = LocalDate.of(2027, 1, 31)

        val milestones = listOf(
            TimelineMilestone(
                phase = "1. Exams & Shortlisting",
                targetDate = examTarget.toString(),
                windowLabel = "Now → Jan 2027",
                title = "Finalize IELTS / GRE & Shortlist Direct vs. Uni-Assist Programs",
                details = "Book IELTS Academic early (and GRE if targeting RWTH/TUM). No APS or HEC GAT needed for Pakistan.",
                severity = "ACTION",
            ),
            TimelineMilestone(
                phase = "2. Attestation & Grading Proof",
                targetDate = attestationStart.toString(),
                windowLabel = "Jan – Mar 2027",
                title = "Complete IBCC + HEC Paperless QR e-Attestation (+ Degree Min CGPA Letter)",
                details = "Do NOT request MOFA Apostille (invalid in Germany due to Article 12 objection). Obtain official proof of minimum graduation CGPA for Uni-Assist.",
                severity = "ACTION",
            ),
            TimelineMilestone(
                phase = "3. Portal Submission",
                targetDate = uniAssistSubmit.toString(),
                windowLabel = "Before Deadline",
                title = if (usesUniAssist) "Submit Applications (Uni-Assist 4–6 wks early)" else "Submit Direct University Applications",
                details = if (usesUniAssist) {
                    "Target submitting to My assist at least 6 weeks before $stdDeadline so VPD/evaluation finishes in time."
                } else {
                    "Upload all documents cleanly on the university's direct portal before $stdDeadline."
                },
                severity = "ACTION",
            ),
            TimelineMilestone(
                phase = "4. Hard Deadline",
                targetDate = stdDeadline.toString(),
                windowLabel = "Final Cutoff",
                title = "Program Admission Deadline (WiSe 2027/28)",
                details = "Note: Several TU9 programs close earlier (Jan 15 Stuttgart, Mar 1 RWTH, Apr 30 RPTU/Bremen, May 31 TUM).",
                severity = "CRITICAL",
            ),
            TimelineMilestone(
                phase = "5. Visa Portal Queue",
                targetDate = maxOf(today, portalSubmitLatest).toString(),
                windowLabel = "$waitMin–$waitMax mo queue",
                title = "Upload Complete Visa File on digital.diplo.de/studium (${mission.mission})",
                details = "Based on ${mission.mission} estimated queue ($waitMin–$waitMax months + up to $postWkMax wks processing), " +
                    "open your Blocked Account (€11,904 + €175 SWIFT buffer) immediately upon receiving admission — " +
                    "and alert your university if late arrival/deferral is needed.",
                severity = "CRITICAL",
            ),
            TimelineMilestone(
                phase = "6. Arrival & Enrollment",
                targetDate = arrivalTarget.toString(),
                windowLabel = "Early Oct 2027",
                title = "Travel to Germany, Anmeldung & University Immatrikulation",
                details = "Target arriving ~2 weeks before lectures start (~$lectureStart) to activate Expatrio/Fintiba & health insurance.",
                severity = "INFO",
            ),
        )

        val onTrack = if (portalSubmitLatest.isBefore(today)) {
            "TIGHT QUEUE WARNING: ${mission.mission}'s $waitMin–$waitMax month backlog means waiting for late " +
                "July admission letters risks late arrival. Prioritize early-decision programs (Jan–May deadlines) so you enter " +
                "digital.diplo.de as early as possible."
        } else {
            "ON TRACK: You have sufficient buffer if you prepare documents early for ${mission.mission}."
        }

        return TimelineResponse(
            countryCode = country.countryCode,
            intakeCycle = intake.intakeCycle,
            missionName = mission.mission,
            missionCity = mission.city,
            estimatedPortalWaitMonths = "$waitMin–$waitMax months",
            lectureStartDate = lectureStart.toString(),
            remonstrationWarning = if (country.remonstrationAbolished) country.remonstrationNote else null,
            onTrackStatus = onTrack,
            milestones = milestones,
            securityAlerts = country.securityAdvisories,
        )
    }

    private fun resolveMission(missions: List<VisaMission>, region: String): VisaMission {
        val rLow = region.lowercase().trim()
        return missions.firstOrNull { m ->
            m.regions.any { rLow.contains(it.lowercase()) || it.lowercase().contains(rLow) } ||
                rLow == m.id.lowercase() || rLow == m.city.lowercase()
        } ?: missions.firstOrNull() ?: VisaMission(
            id = "islamabad",
            mission = "German Embassy Islamabad",
            city = "Islamabad",
            regions = listOf("Punjab", "ICT", "KPK"),
            waitMonthsMin = 6,
            waitMonthsMax = 8,
            postApptWeeksMin = 4,
            postApptWeeksMax = 10,
        )
    }
}

// ───────────────────────────────────────────────────────────────────────────
// 4. Deterministic Structured Program Listing & Sorted Table Engine
// ───────────────────────────────────────────────────────────────────────────

data class ProgramTableResult(
    val rowCount: Int,
    val filterSummary: String,
    val sortDescription: String,
    val markdownTable: String,
    val sourceUrls: List<String>,
)

object ProgramQueryEngine {
    private val listIntentRegex = Regex(
        """(?i)\b(all|list|show\s+all|provide\s+all|every|tabular|table|matrix|sort(?:ed)?|earliest\s+deadline|deadline.*first|compare\s+all)\b"""
    )
    private val csAiAbbrevRegex = Regex("""(?i)\b(cs|ai|ml|ds)\b""")

    private val csAiTerms = listOf(
        "computer science", "ai", "artificial intelligence", "machine learning",
        "data science", "data", "software", "informatics", "autonomous",
        "robotics", "cyber", "web engineering", "computing",
    )
    private val eeTerms = listOf("electrical", "microsystems", "computer engineering", "ise", "systems engineering")
    private val mechTerms = listOf("mechanical", "automotive")
    private val bizTerms = listOf("business", "economics", "finance", "management")

    private val shortChannel = mapOf(
        "DIRECT_UNI_PORTAL" to "Direct (€0 fee)",
        "UNI_ASSIST_FULL" to "Uni-Assist Full (€75/€30)",
        "HYBRID_VPD_PLUS_DIRECT" to "Hybrid: VPD + Direct",
        "HYBRID_DOSV_HOCHSCHULSTART" to "Hybrid: Hochschulstart DoSV",
        "DUAL_PARALLEL" to "Dual Parallel (Int'l + Dept)",
    )

    fun isStructuredListQuery(query: String): Boolean {
        val low = query.lowercase()
        val hasListCue = listIntentRegex.containsMatchIn(low)
        val hasProgNoun = listOf("program", "programme", "master", "msc", "bachelor", "bsc", "studienkolleg", "course", "degree", "universit")
            .any { it in low }
        return hasListCue && hasProgNoun
    }

    fun buildVerifiedProgramTable(
        programs: List<ProgramItem>,
        query: String,
    ): ProgramTableResult? {
        if (!isStructuredListQuery(query)) return null
        val low = query.lowercase()

        val levelFilter = when {
            listOf("master", "msc", "m.sc", "m.eng", "m.a.").any { it in low } -> "MASTER"
            listOf("bachelor", "bsc", "b.sc", "undergrad").any { it in low } -> "BACHELOR"
            "studienkolleg" in low -> "STUDIENKOLLEG"
            else -> null
        }

        val wantsCsAi = listOf("computer science", "artificial intelligence", "machine learning", "data science", "software", "informatics")
            .any { it in low } || csAiAbbrevRegex.containsMatchIn(low)
        val wantsEe = listOf("electrical", "microsystems", "electronics", "computer engineering").any { it in low }
        val wantsMech = listOf("mechanical", "automotive").any { it in low }
        val wantsBiz = listOf("business", "economics", "finance", "management").any { it in low }
        val tuitionFreeOnly = listOf("tuition-free", "tuition free", "€0", "zero tuition", "free only").any { it in low }
        val directOnly = listOf("direct application", "direct portal", "without uni-assist", "no uni-assist").any { it in low }
        val enOnly = "english" in low

        val matched = programs.filter { p ->
            if (levelFilter != null && p.degreeLevel != levelFilter) return@filter false
            if (tuitionFreeOnly && p.tuitionFeeEur != 0.0) return@filter false
            if (directOnly && p.applicationChannel != "DIRECT_UNI_PORTAL") return@filter false
            if (enOnly && p.teachingLanguage != "EN") return@filter false

            val anyDomain = wantsCsAi || wantsEe || wantsMech || wantsBiz
            if (anyDomain) {
                val hay = "${p.titleEn} ${p.subjectCluster} ${p.faculty} ${p.facultyRequirementsSummary}".lowercase()
                val ok = (wantsCsAi && csAiTerms.any { it in hay }) ||
                    (wantsEe && eeTerms.any { it in hay }) ||
                    (wantsMech && mechTerms.any { it in hay }) ||
                    (wantsBiz && bizTerms.any { it in hay })
                if (!ok) return@filter false
            }
            true
        }

        if (matched.isEmpty()) return null

        val wantsLatest = "latest" in low
        val sorted = if (wantsLatest) {
            matched.sortedWith(
                compareBy<ProgramItem>(
                    { it.appFinalDeadline == null },
                    { -(runCatching { LocalDate.parse(it.appFinalDeadline).toEpochDay() }.getOrDefault(0L)) },
                    { it.universityShort },
                )
            )
        } else {
            matched.sortedWith(
                compareBy<ProgramItem>(
                    { it.appFinalDeadline == null },
                    { it.appFinalDeadline ?: "9999-12-31" },
                    { it.tuitionFeeEur },
                    { it.universityShort },
                )
            )
        }

        val sb = StringBuilder()
        sb.appendLine("| Deadline (WiSe 2027/28) | University | Program | Lang | Application Channel | Tuition / Sem | IELTS / GRE | Status |")
        sb.appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |")
        val urls = mutableListOf<String>()
        for (p in sorted) {
            val deadlineStr = p.appFinalDeadline ?: "TBD"
            val uniLabel = "${p.universityShort}${if (p.isTu9) " (TU9)" else ""} (${p.stateCode})"
            val progLink = "[${p.titleEn}](${p.programUrl})"
            val chShort = shortChannel[p.applicationChannel] ?: p.applicationChannel
            val tuitionStr = if (p.tuitionFeeEur == 0.0) "€0" else "€${String.format(Locale.US, "%,.0f", p.tuitionFeeEur)}"
            val reqBits = mutableListOf<String>()
            if (p.minIeltsOverall != null) reqBits += "IELTS ${p.minIeltsOverall}+"
            if (p.requiresGre) reqBits += "GRE Req" else if (p.acceptsMoiLetter) reqBits += "MOI OK*"
            val reqStr = if (reqBits.isNotEmpty()) reqBits.joinToString(", ") else (p.minGermanLevel ?: "Check portal")
            val statusStr = p.confirmationStatus.replace("_", " ").lowercase()
                .split(" ").joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercase() } }
            sb.appendLine("| **$deadlineStr** | $uniLabel | $progLink | ${p.teachingLanguage} | $chShort | $tuitionStr | $reqStr | $statusStr |")
            urls += p.programUrl
        }

        val filters = buildList {
            if (levelFilter != null) add(levelFilter)
            if (wantsCsAi) add("CS / AI / Data / Software / Robotics")
            if (wantsEe) add("EE / Computer Eng")
            if (wantsMech) add("Mechanical / Automotive")
            if (wantsBiz) add("Business / Economics")
            if (tuitionFreeOnly) add("€0 Tuition Only")
            if (directOnly) add("Direct Portal Only")
            if (enOnly) add("English-Taught")
        }

        return ProgramTableResult(
            rowCount = sorted.size,
            filterSummary = filters.ifEmpty { listOf("All Indexed Programs") }.joinToString(", "),
            sortDescription = if (wantsLatest) "latest deadline first (descending)" else "earliest deadline first (ascending)",
            markdownTable = sb.toString().trimEnd(),
            sourceUrls = urls,
        )
    }

    fun suppressUnusedCheck(d: LocalDate) = ChronoUnit.DAYS.between(d, d) + abs(0)
}
