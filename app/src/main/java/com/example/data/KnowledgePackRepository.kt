package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.regex.PatternSyntaxException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses and caches the bundled zero-dependency portable knowledge pack
 * (`assets/portable_knowledge_pack_wise2027_pk.json`) containing all 38 German public universities,
 * 39 WiSe 2027/28 program offerings, 31 Pakistani Anabin institutions, 6 degree routes,
 * 79 contextualized RAG chunks, PK country pack, WiSe 2027/28 intake pack, and 6-ring anchors.
 */
class KnowledgePackRepository(private val context: Context) {

    @Volatile
    private var loaded: LoadedPack? = null

    private val lock = Any()

    data class GuardrailAnchors(
        val inScopeKeywords: List<String>,
        val onboardingPhrases: List<String>,
        val clearOutOfScopePatterns: List<Regex>,
        val adjacentStudyCountries: List<Regex>,
        val injectionRegexPatterns: List<Regex>,
        val indirectInjectionMarkers: List<Regex>,
        val starterPrompts: List<String>,
        val gentleMessages: Map<String, Pair<String, String>>,
    )

    data class CountryPack(
        val countryCode: String,
        val countryName: String,
        val currencyCode: String,
        val eurToLocalFallbackRate: Double,
        val apsRequired: Boolean,
        val apsSummary: String,
        val apsWarningNote: String,
        val hagueApostilleValid: Boolean,
        val hagueObjectionWarning: String,
        val attestationSteps: List<AttestationStep>,
        val educationRoutes: List<EducationRoute>,
        val visaFeeEur: Double,
        val remonstrationAbolished: Boolean,
        val remonstrationNote: String,
        val missions: List<VisaMission>,
        val securityAdvisories: List<SecurityAdvisory>,
    )

    data class IntakePack(
        val intakeCycle: String,
        val label: String,
        val lectureStartApprox: String,
        val statutoryStandardDeadline: String,
        val uniAssistFirstFee: Double,
        val uniAssistAdditionalFee: Double,
        val bwNonEuTuition: Double,
        val bwStateCode: String,
        val bayHigOptIn: List<BayHigEntry>,
        val blockedAnnualEur: Double,
        val blockedMonthlyEur: Double,
        val blockedSetupFeeEur: Double,
        val swiftBufferEur: Double,
        val ieltsFeeEur: Double,
        val greFeeEur: Double,
        val testAsFeeEur: Double,
        val zabFeeEur: Double,
    )

    data class LoadedPack(
        val universityCount: Int,
        val programs: List<ProgramItem>,
        val anabinInstitutions: List<AnabinInstitutionRecord>,
        val chunks: List<KnowledgeChunk>,
        val countryPack: CountryPack,
        val intakePack: IntakePack,
        val anchors: GuardrailAnchors,
        val defaultCountry: String,
        val defaultIntake: String,
    )

    suspend fun getPack(): LoadedPack = withContext(Dispatchers.IO) {
        getPackBlocking()
    }

    fun getPackBlocking(): LoadedPack {
        loaded?.let { return it }
        synchronized(lock) {
            loaded?.let { return it }
            try {
                val raw = context.assets
                    .open("portable_knowledge_pack_wise2027_pk.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val root = Json.parseToJsonElement(raw).jsonObject
                val parsed = parseRoot(root)
                loaded = parsed
                return parsed
            } catch (e: IOException) {
                throw IllegalStateException("Bundled knowledge pack asset could not be read.", e)
            } catch (e: SerializationException) {
                throw IllegalStateException("Bundled knowledge pack JSON is malformed.", e)
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("Bundled knowledge pack schema is invalid.", e)
            }
        }
    }

    private fun parseRoot(root: JsonObject): LoadedPack {
        val universitiesById = mutableMapOf<String, JsonObject>()
        root["universities"]?.jsonArray?.forEach { el ->
            val obj = el.jsonObject
            val id = obj.str("id")
            if (id.isNotEmpty()) universitiesById[id] = obj
        }

        val offeringsByProgId = mutableMapOf<String, JsonObject>()
        root["program_intake_offerings"]?.jsonArray?.forEach { el ->
            val obj = el.jsonObject
            val pid = obj.str("program_id")
            if (pid.isNotEmpty()) offeringsByProgId[pid] = obj
        }

        val programs = root["programs"]?.jsonArray?.mapNotNull { el ->
            val p = el.jsonObject
            val pid = p.str("id")
            val uniId = p.str("university_id")
            val uni = universitiesById[uniId] ?: return@mapNotNull null
            val off = offeringsByProgId[pid]
            val channel = off?.str("application_channel")?.ifEmpty { "DIRECT_UNI_PORTAL" } ?: "DIRECT_UNI_PORTAL"
            ProgramItem(
                id = pid,
                universityId = uniId,
                university = uni.str("name_official", uni.str("name", uniId)),
                universityShort = uni.str("short_name", uniId.uppercase()),
                city = uni.str("city"),
                stateCode = uni.str("federal_state_code", uni.str("state_code", "DE")),
                stateName = uni.str("federal_state_name"),
                isTu9 = uni.bool("is_tu9"),
                institutionType = uni.str("institution_type", "UNI"),
                titleEn = p.str("title_en"),
                subjectCluster = p.str("subject_cluster"),
                faculty = p.str("faculty"),
                facultyRequirementsSummary = p.str("faculty_requirements_summary"),
                degreeLevel = p.str("degree_level", "MASTER"),
                teachingLanguage = p.str("teaching_language", "EN"),
                isNcRestricted = p.bool("is_nc_restricted"),
                minGermanGrade = p.dblOrNull("min_german_grade"),
                minGermanLevel = p.strOrNull("min_german_level"),
                minIeltsOverall = p.dblOrNull("min_ielts_overall"),
                acceptsMoiLetter = p.bool("accepts_moi_letter"),
                requiresGre = p.bool("requires_gre"),
                greNote = p.strOrNull("gre_note"),
                applicationChannel = channel,
                channelLabel = CHANNEL_HUMAN_LABELS[channel] ?: channel,
                channelDetails = off?.str("channel_details").orEmpty(),
                tuitionFeeEur = off?.dbl("tuition_fee_per_semester_eur") ?: 0.0,
                tuitionNote = off?.str("tuition_note").orEmpty(),
                semesterFeeEur = off?.dbl("semester_contribution_eur")
                    ?: uni.dbl("semester_contribution_approx_eur").takeIf { it > 0 } ?: 315.0,
                includesDeutschlandticket = uni.bool("includes_deutschlandticket"),
                appOpenDate = off?.strOrNull("app_open_date"),
                appFinalDeadline = off?.strOrNull("app_final_deadline"),
                confirmationStatus = off?.str("confirmation_status", "STATUTORY_RECURRING")
                    ?: "STATUTORY_RECURRING",
                programUrl = p.str("program_url", off?.str("source_url") ?: "https://www.daad.de"),
            )
        }.orEmpty()

        val anabinInsts = root["anabin_institutions"]?.jsonArray?.map { el ->
            val o = el.jsonObject
            AnabinInstitutionRecord(
                id = o.str("id"),
                nameOfficial = o.str("name_official"),
                aliases = o.strList("aliases"),
                city = o.str("city"),
                sector = o.str("sector"),
                anabinStatus = o.str("anabin_status", "H+/-"),
                hecRecognized = o.bool("hec_recognized"),
                notes = o.str("notes"),
                countryCode = o.str("country_code", "PK"),
            )
        }.orEmpty()

        val chunks = root["contextual_chunks"]?.jsonArray?.map { el ->
            val o = el.jsonObject
            KnowledgeChunk(
                chunkId = o.str("chunk_id"),
                title = o.str("title"),
                text = o.str("text"),
                sourceUrl = o.str("source_url"),
                trustTier = o.str("trust_tier", "TIER_1_OFFICIAL"),
                countryCode = o.str("country_code", "ALL"),
                intakeCycle = o.str("intake_cycle", "WiSe_2027_28"),
                degreeLevel = o.str("degree_level", "ALL"),
                applicationChannel = o.str("application_channel", "ALL"),
                tuitionEur = o.dbl("tuition_eur"),
            )
        }.orEmpty()

        val countryObj = root["country_pack_pk"]?.jsonObject ?: JsonObject(emptyMap())
        val apsObj = countryObj["aps_certificate"]?.jsonObject
        val legObj = countryObj["legalization_and_attestation"]?.jsonObject
        val visaObj = countryObj["visa_missions"]?.jsonObject

        val countryPack = CountryPack(
            countryCode = countryObj.str("country_code", "PK"),
            countryName = countryObj.str("country_name", "Pakistan"),
            currencyCode = countryObj.str("currency_code", "PKR"),
            eurToLocalFallbackRate = countryObj.dbl("eur_to_local_fallback_rate", 305.0),
            apsRequired = apsObj?.bool("required") ?: false,
            apsSummary = apsObj?.str("summary", "Pakistan does NOT require an APS certificate.") ?: "",
            apsWarningNote = apsObj?.str("warning_note", "") ?: "",
            hagueApostilleValid = legObj?.bool("hague_apostille_valid_in_germany") ?: false,
            hagueObjectionWarning = legObj?.str(
                "hague_objection_warning",
                "Germany formally lodged an Article 12 objection to Pakistan's Hague Apostille accession — MOFA Apostilles are NOT valid in Germany.",
            ) ?: "",
            attestationSteps = legObj?.get("steps")?.jsonArray?.map { stepEl ->
                val s = stepEl.jsonObject
                AttestationStep(
                    authority = s.str("authority"),
                    scope = s.str("scope"),
                    feeLocal = s.dbl("fee_local"),
                    docsEstimate = s.int("docs_estimate", 2),
                    typicalDays = s.str("typical_days"),
                    optionalForLocalBoard = s.bool("optional_for_local_board"),
                )
            }.orEmpty(),
            educationRoutes = countryObj["education_routes"]?.jsonArray?.map { rEl ->
                val r = rEl.jsonObject
                EducationRoute(
                    qualificationId = r.str("qualification_id"),
                    label = r.str("label"),
                    years = r.int("years", 16),
                    germanRoute = r.str("german_route"),
                    summary = r.str("summary"),
                    options = r.strList("options"),
                )
            }.orEmpty(),
            visaFeeEur = visaObj?.dbl("visa_fee_eur", 75.0) ?: 75.0,
            remonstrationAbolished = visaObj?.bool("remonstration_abolished") ?: true,
            remonstrationNote = visaObj?.str(
                "remonstration_note",
                "Note: Remonstration (informal visa appeal) was abolished globally from July 1, 2025.",
            ) ?: "",
            missions = visaObj?.get("jurisdictions")?.jsonArray?.map { mEl ->
                val m = mEl.jsonObject
                VisaMission(
                    id = m.str("id"),
                    mission = m.str("mission"),
                    city = m.str("city"),
                    regions = m.strList("regions"),
                    waitMonthsMin = m.int("estimated_portal_wait_months_min", 6),
                    waitMonthsMax = m.int("estimated_portal_wait_months_max", 8),
                    postApptWeeksMin = m.int("post_appointment_weeks_min", 4),
                    postApptWeeksMax = m.int("post_appointment_weeks_max", 10),
                )
            }.orEmpty(),
            securityAdvisories = countryObj["security_advisories"]?.jsonArray?.map { aEl ->
                val a = aEl.jsonObject
                SecurityAdvisory(
                    id = a.str("id"),
                    severity = a.str("severity", "HIGH"),
                    title = a.str("title"),
                    message = a.str("message"),
                )
            }.orEmpty(),
        )

        val intakeObj = root["intake_pack_wise_2027_28"]?.jsonObject ?: JsonObject(emptyMap())
        val uaObj = intakeObj["uni_assist"]?.jsonObject
        val polObj = intakeObj["tuition_policies"]?.jsonObject
        val blockedObj = intakeObj["blocked_account"]?.jsonObject
        val examsObj = intakeObj["exams_reference_fees_eur"]?.jsonObject
        val deadlinesObj = intakeObj["deadlines"]?.jsonObject

        val intakePack = IntakePack(
            intakeCycle = intakeObj.str("intake_cycle", "WiSe_2027_28"),
            label = intakeObj.str("label", "Winter Semester 2027/28"),
            lectureStartApprox = intakeObj.str("lecture_start_approx", "2027-10-18"),
            statutoryStandardDeadline = deadlinesObj?.str("statutory_standard_intl_deadline", "2027-07-15")
                ?: "2027-07-15",
            uniAssistFirstFee = uaObj?.dbl("first_course_fee_eur", 75.0) ?: 75.0,
            uniAssistAdditionalFee = uaObj?.dbl("additional_course_fee_eur", 30.0) ?: 30.0,
            bwNonEuTuition = polObj?.dbl("baden_wuerttemberg_non_eu_eur_per_sem", 1500.0) ?: 1500.0,
            bwStateCode = polObj?.str("baden_wuerttemberg_state_code", "BW") ?: "BW",
            bayHigOptIn = polObj?.get("bavaria_bayhig_opt_in")?.jsonArray?.map { bEl ->
                val b = bEl.jsonObject
                BayHigEntry(
                    universityKey = b.str("university_key"),
                    name = b.str("name"),
                    effectiveNote = b.str("effective_note"),
                    bachelorLow = b.dbl("bachelor_eur_per_sem_band_low", 2000.0),
                    bachelorHigh = b.dbl("bachelor_eur_per_sem_band_high", 3000.0),
                    masterLow = b.dbl("master_eur_per_sem_band_low", 4000.0),
                    masterHigh = b.dbl("master_eur_per_sem_band_high", 6000.0),
                )
            }.orEmpty(),
            blockedAnnualEur = blockedObj?.dbl("annual_total_eur", 11904.0) ?: 11904.0,
            blockedMonthlyEur = blockedObj?.dbl("monthly_amount_eur", 992.0) ?: 992.0,
            blockedSetupFeeEur = blockedObj?.dbl("typical_setup_fee_eur", 89.0) ?: 89.0,
            swiftBufferEur = blockedObj?.dbl("recommended_swift_buffer_eur", 175.0) ?: 175.0,
            ieltsFeeEur = examsObj?.dbl("ielts_academic", 220.0) ?: 220.0,
            greFeeEur = examsObj?.dbl("gre_general", 205.0) ?: 205.0,
            testAsFeeEur = examsObj?.dbl("testas_digital", 130.0) ?: 130.0,
            zabFeeEur = examsObj?.dbl("zab_zeugnisbewertung", 208.0) ?: 208.0,
        )

        val ancObj = root["guardrail_anchors"]?.jsonObject ?: JsonObject(emptyMap())
        val gentleMap = mutableMapOf<String, Pair<String, String>>()
        ancObj["gentle_messages"]?.jsonObject?.forEach { (k, v) ->
            val mo = v.jsonObject
            gentleMap[k] = mo.str("title") to mo.str("body")
        }

        val anchors = GuardrailAnchors(
            inScopeKeywords = ancObj.strList("in_scope_keywords").map { it.lowercase() },
            onboardingPhrases = ancObj.strList("onboarding_phrases").map { it.lowercase() },
            clearOutOfScopePatterns = ancObj.strList("clear_out_of_scope_patterns").compileRegexes(),
            adjacentStudyCountries = ancObj.strList("adjacent_study_countries").compileRegexes(),
            injectionRegexPatterns = ancObj.strList("injection_regex_patterns").compileRegexes(),
            indirectInjectionMarkers = ancObj.strList("indirect_injection_markers").compileRegexes(),
            starterPrompts = ancObj.strList("starter_prompts"),
            gentleMessages = gentleMap,
        )

        return LoadedPack(
            universityCount = universitiesById.size,
            programs = programs,
            anabinInstitutions = anabinInsts,
            chunks = chunks,
            countryPack = countryPack,
            intakePack = intakePack,
            anchors = anchors,
            defaultCountry = root.str("default_country", "PK"),
            defaultIntake = root.str("default_intake", "WiSe_2027_28"),
        )
    }

    private fun List<String>.compileRegexes(): List<Regex> = mapNotNull { pattern ->
        try {
            Regex(pattern)
        } catch (_: PatternSyntaxException) {
            null
        }
    }
}

private fun JsonObject.str(key: String, default: String = ""): String =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString || it.content != "null" }?.content ?: default

private fun JsonObject.strOrNull(key: String): String? {
    val el = this[key] ?: return null
    if (el !is JsonPrimitive) return null
    val c = el.content
    return if (c.isBlank() || (!el.isString && c == "null")) null else c
}

private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
    (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

private fun JsonObject.int(key: String, default: Int = 0): Int =
    (this[key] as? JsonPrimitive)?.intOrNull ?: default

private fun JsonObject.dbl(key: String, default: Double = 0.0): Double =
    (this[key] as? JsonPrimitive)?.doubleOrNull ?: default

private fun JsonObject.dblOrNull(key: String): Double? =
    (this[key] as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.strList(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
