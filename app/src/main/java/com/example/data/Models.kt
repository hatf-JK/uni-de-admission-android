package com.example.data

import kotlinx.serialization.Serializable

enum class ActiveView(
    val route: String,
    val label: String,
    val subtitle: String,
) {
    CHAT("chat", "Chat Advisor", "Streaming Q&A + Citations"),
    NOTES("notes", "Bookmarks & Notes", "Saved Dossier, PDF & MD Export"),
    PROVIDERS("providers", "API Keys & RAG Tuning", "Gemini, OpenAI, Groq, OpenRouter"),
    PROGRAMS("programs", "Program Explorer", "Public Unis, TU9 & Channels"),
    ANABIN("anabin", "Anabin & Bavarian CGPA", "H+/H+/- Lookup & Grade Calc"),
    COST_TIMELINE("cost_timeline", "Cost & Visa Timeline", "EUR/PKR & ISB/KHI Queues"),
    SECURITY("security", "Security & Health", "Guardrails & Self-Test"),
}

@Serializable
data class CitationItem(
    val id: Int,
    val title: String,
    val url: String,
    val trustTier: String,
    val score: Double,
)

@Serializable
data class ChannelBadge(
    val title: String,
    val channel: String,
    val label: String,
    val tuitionEur: String,
)

@Serializable
data class GuardrailNotice(
    val category: String,
    val severity: String, // "INFO" | "INDIGO" | "AMBER" | "HIGH"
    val title: String,
    val message: String,
    val suggestedPrompts: List<String> = emptyList(),
)

@Serializable
data class TokenStats(
    val prompt: Int = 0,
    val completion: Int = 0,
    val total: Int = 0,
)

data class ChatMsg(
    val id: String,
    val sessionId: String = "",
    val role: String, // "user" | "assistant" | "guardrail_notice"
    val content: String,
    val providerId: String? = null,
    val modelId: String? = null,
    val citations: List<CitationItem> = emptyList(),
    val channelBadges: List<ChannelBadge> = emptyList(),
    val notices: List<GuardrailNotice> = emptyList(),
    val tokens: TokenStats = TokenStats(),
    val runGroupId: String? = null,
    val runNumber: Int = 1,
    val isBookmarked: Boolean = false,
    val feedback: Int = 0,
    val pairedPrompt: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

data class SavedNoteItem(
    val noteId: String,
    val title: String,
    val contentMarkdown: String,
    val tags: List<String>,
    val sourceSessionId: String? = null,
    val sourceMessageId: String? = null,
    val sourceModelLabel: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class BookmarkItem(
    val messageId: String,
    val sessionId: String,
    val sessionTitle: String,
    val contentMarkdown: String,
    val providerId: String?,
    val modelId: String?,
    val runNumber: Int,
    val citations: List<CitationItem>,
    val channelBadges: List<ChannelBadge>,
    val createdAt: Long,
)

data class ChatSessionItem(
    val sessionId: String,
    val title: String,
    val countryCode: String = "PK",
    val intakeCycle: String = "WiSe_2027_28",
    val tokensUsed: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class DiscoveredModelInfo(
    val id: String,
    val displayName: String,
    val isRecommended: Boolean = false,
    val isDeprecated: Boolean = false,
    val note: String = "",
    val contextWindow: Int? = null,
    val outputLimit: Int? = null,
)

data class ProviderSpec(
    val providerId: String,
    val displayName: String,
    val shortName: String,
    val dialectFamily: String,
    val badgeNote: String,
    val keyUrl: String,
    val defaultBaseUrl: String?,
    val keyRequired: Boolean,
    val allowedKeyTypes: List<String>,
    val expectedPrefixes: List<String>,
    val recommendedModels: List<String>,
)

data class ProviderRow(
    val spec: ProviderSpec,
    val isConfigured: Boolean,
    val maskedKey: String,
    val keyType: String,
    val storageMode: String, // "encrypted_disk" | "ram_only"
    val baseUrl: String?,
    val defaultModel: String,
    val circuitState: String,
)

data class TuningConfig(
    val activeProvider: String = "gemini",
    val activeModel: String = "gemini-helium",
    val countryCode: String = "PK",
    val intakeCycle: String = "WiSe_2027_28",
    val eurToLocalRate: Double = 305.0,
    val temperature: Double = 0.2,
    val topP: Double = 0.9,
    val maxOutputTokens: Int = 4096,
    val contextTokenBudget: Int = 16000,
    val sessionTokenCap: Int = 120000,
    val dailyTokenCap: Int = 500000,
    val topK: Int = 24,
    val rerankTopN: Int = 8,
    val hybridAlpha: Double = 0.55,
    val abstentionFloor: Double = 0.20,
    val allowedTrustTiers: List<String> = listOf(
        "TIER_1_OFFICIAL",
        "TIER_2_PARTNER_FINTECH",
        "TIER_3_COMMUNITY_EXPERIENTIAL",
    ),
)

data class ProgramItem(
    val id: String,
    val universityId: String,
    val university: String,
    val universityShort: String,
    val city: String,
    val stateCode: String,
    val stateName: String,
    val isTu9: Boolean,
    val institutionType: String,
    val titleEn: String,
    val subjectCluster: String,
    val faculty: String,
    val facultyRequirementsSummary: String,
    val degreeLevel: String,
    val teachingLanguage: String,
    val isNcRestricted: Boolean,
    val minGermanGrade: Double?,
    val minGermanLevel: String?,
    val minIeltsOverall: Double?,
    val acceptsMoiLetter: Boolean,
    val requiresGre: Boolean,
    val greNote: String?,
    val applicationChannel: String,
    val channelLabel: String,
    val channelDetails: String,
    val tuitionFeeEur: Double,
    val tuitionNote: String,
    val semesterFeeEur: Double,
    val includesDeutschlandticket: Boolean,
    val appOpenDate: String?,
    val appFinalDeadline: String?,
    val confirmationStatus: String,
    val programUrl: String,
)

data class AnabinInstitutionRecord(
    val id: String,
    val nameOfficial: String,
    val aliases: List<String>,
    val city: String,
    val sector: String,
    val anabinStatus: String,
    val hecRecognized: Boolean,
    val notes: String,
    val countryCode: String,
)

data class KnowledgeChunk(
    val chunkId: String,
    val title: String,
    val text: String,
    val sourceUrl: String,
    val trustTier: String,
    val countryCode: String,
    val intakeCycle: String,
    val degreeLevel: String,
    val applicationChannel: String,
    val tuitionEur: Double,
)

data class EducationRoute(
    val qualificationId: String,
    val label: String,
    val years: Int,
    val germanRoute: String,
    val summary: String,
    val options: List<String>,
)

data class AttestationStep(
    val authority: String,
    val scope: String,
    val feeLocal: Double,
    val docsEstimate: Int,
    val typicalDays: String,
    val optionalForLocalBoard: Boolean,
)

data class VisaMission(
    val id: String,
    val mission: String,
    val city: String,
    val regions: List<String>,
    val waitMonthsMin: Int,
    val waitMonthsMax: Int,
    val postApptWeeksMin: Int,
    val postApptWeeksMax: Int,
)

data class SecurityAdvisory(
    val id: String,
    val severity: String,
    val title: String,
    val message: String,
)

data class BayHigEntry(
    val universityKey: String,
    val name: String,
    val effectiveNote: String,
    val bachelorLow: Double,
    val bachelorHigh: Double,
    val masterLow: Double,
    val masterHigh: Double,
)

data class SecurityCheckResult(
    val check: String,
    val passed: Boolean,
    val detail: String = "",
)

val CHANNEL_HUMAN_LABELS = mapOf(
    "DIRECT_UNI_PORTAL" to "Direct Portal (€0 App Fee)",
    "UNI_ASSIST_FULL" to "Uni-Assist Full (€75/€30)",
    "HYBRID_VPD_PLUS_DIRECT" to "Hybrid: Uni-Assist VPD + Direct",
    "HYBRID_DOSV_HOCHSCHULSTART" to "Hybrid: Hochschulstart DoSV",
    "DUAL_PARALLEL" to "Dual Parallel (Int'l Office + Dept)",
)
