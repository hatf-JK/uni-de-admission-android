package com.example.agent

import com.example.data.AppDatabase
import com.example.data.CHANNEL_HUMAN_LABELS
import com.example.data.ChannelBadge
import com.example.data.ChatMsg
import com.example.data.CitationItem
import com.example.data.GuardrailNotice
import com.example.data.KnowledgePackRepository
import com.example.data.TokenStats
import com.example.data.TuningConfig
import com.example.engines.AnabinAndGradeEngine
import com.example.engines.CostEstimateRequest
import com.example.engines.CostEstimator
import com.example.engines.ProgramQueryEngine
import com.example.engines.TimelineAndVisaPlanner
import com.example.llm.CanonicalMessage
import com.example.llm.LlmGateway
import com.example.llm.LlmProviderException
import com.example.rag.HybridRetriever
import com.example.rag.ScoredChunk
import com.example.security.InputGuard
import com.example.security.OutputVerifier
import com.example.security.ScopeRouter
import com.example.security.SecretRedactor
import com.example.security.Spotlighting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.Locale
import java.util.UUID

sealed interface ChatStreamEvent {
    data class Meta(
        val sessionId: String,
        val providerId: String,
        val modelId: String,
        val runGroupId: String,
        val runNumber: Int,
        val isRerun: Boolean,
    ) : ChatStreamEvent

    data class Notice(val notice: GuardrailNotice) : ChatStreamEvent
    data class Badges(val badges: List<ChannelBadge>) : ChatStreamEvent
    data class Token(val delta: String) : ChatStreamEvent
    data class Citations(val citations: List<CitationItem>) : ChatStreamEvent
    data class Done(
        val sessionId: String,
        val messageId: String,
        val providerId: String,
        val modelId: String,
        val runGroupId: String,
        val runNumber: Int,
        val tokens: TokenStats,
        val offlineFallback: Boolean,
    ) : ChatStreamEvent
}

/**
 * End-to-end hardened streaming RAG orchestrator porting all 10 pipeline rings:
 * 1. InputGuard -> 2. ScopeRouter -> 3. HybridRetriever -> 4. Deterministic Enrichment
 * (Expatrio clarification, APS/Apostille facts, anti-scam alert, Bavarian CGPA, Anabin,
 * Cost math, ISB/KHI timeline, exhaustive sorted SQL table) -> 5. Honest Abstention ->
 * 6. Spotlighting Nonce Envelope -> 7. Token Quota Gate -> 8. Active Provider Stream
 * (or Verified Offline Digest fallback with exact error code!) -> 9. OutputVerifier ->
 * 10. Atomic SQLite Persistence.
 */
class AdmissionsOrchestrator(
    private val packRepo: KnowledgePackRepository,
    private val db: AppDatabase,
    private val gateway: LlmGateway,
) {
    private val cgpaRegex = Regex("""\b([1-3]\.\d{1,2}|4\.0{1,2})\s*(?:cgpa|gpa|/\s*4(?:\.0+)?)\b|\b(?:cgpa|gpa)\s*(?:of|is|:)?\s*([1-3]\.\d{1,2}|4\.0{1,2})\b""", RegexOption.IGNORE_CASE)
    private val uaCountRegex = Regex("""\b(\d{1,2})\s*(?:universit(?:y|ies)|programs?|courses?|applications?)\b""", RegexOption.IGNORE_CASE)
    private val pkUniHints = listOf(
        "nust", "fast lahore", "fast islamabad", "fast karachi", "fast-nuces",
        "lums", "uet lahore", "uet taxila", "comsats", "giki", "pieas",
        "punjab university", "pu lahore", "iba karachi", "ned", "virtual university", "aiou", "qau",
    )
    private val scamHints = listOf(
        "agent", "consultant", "fast-track", "fast track", "appointment slot",
        "bot", "250,000", "telegram", "guaranteed visa", "pay someone",
    )

    @Volatile
    private var retriever: HybridRetriever? = null

    private fun getRetriever(pack: KnowledgePackRepository.LoadedPack): HybridRetriever {
        retriever?.let { return it }
        return synchronized(this) {
            retriever ?: HybridRetriever(pack.chunks).also { retriever = it }
        }
    }

    fun streamTurn(
        userMessage: String,
        sessionId: String?,
        tuning: TuningConfig,
        rerunGroupId: String? = null,
    ): Flow<ChatStreamEvent> = flow {
        val pack = packRepo.getPack()
        val session = db.getOrCreateSession(sessionId, tuning.countryCode, tuning.intakeCycle, userMessage)
        val sid = session.sessionId
        val isRerun = !rerunGroupId.isNullOrBlank()
        val groupId = rerunGroupId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val runNumber = if (isRerun) db.nextRunNumber(groupId) else 1
        val recentRows = db.getMessages(sid).takeLast(16)
        val recentUserTexts = recentRows.filter { it.role == "user" }.map { it.content }

        emit(ChatStreamEvent.Meta(sid, tuning.activeProvider, tuning.activeModel, groupId, runNumber, isRerun))

        // Ring 1: InputGuard
        val inputGuard = InputGuard(pack.anchors)
        val verdict = inputGuard.inspect(userMessage)
        if (!verdict.allowed) {
            if (!isRerun) {
                db.insertMessage(ChatMsg(UUID.randomUUID().toString(), sid, "user", userMessage.take(500), runGroupId = groupId, runNumber = 1))
            }
            val notice = GuardrailNotice(
                category = verdict.category,
                severity = "AMBER",
                title = verdict.title,
                message = verdict.userMessage,
                suggestedPrompts = listOf(
                    "Which €0-tuition German public universities allow direct application for Winter 2027?",
                    "How do Uni-Assist fees work for 3 programs vs. VPD?",
                    "Do Pakistani students need APS or MOFA Apostille?",
                ),
            )
            val nid = UUID.randomUUID().toString()
            db.insertMessage(ChatMsg(nid, sid, "guardrail_notice", verdict.userMessage, notices = listOf(notice), runGroupId = groupId, runNumber = runNumber, pairedPrompt = userMessage))
            emit(ChatStreamEvent.Notice(notice))
            emit(ChatStreamEvent.Done(sid, nid, "guardrail", "input-guard", groupId, runNumber, TokenStats(), false))
            return@flow
        }
        val cleanQuery = verdict.sanitizedText

        if (!isRerun) {
            db.insertMessage(ChatMsg(UUID.randomUUID().toString(), sid, "user", cleanQuery, runGroupId = groupId, runNumber = 1, pairedPrompt = cleanQuery))
        }

        // Ring 2: ScopeRouter
        val scope = ScopeRouter(pack.anchors).classify(cleanQuery, recentUserTexts)
        if (scope.label != "IN_SCOPE_ADMISSIONS") {
            val notice = GuardrailNotice(
                category = scope.label,
                severity = if (scope.label == "SOCIAL_ONBOARDING") "INFO" else "INDIGO",
                title = scope.title,
                message = scope.gentleMessage,
                suggestedPrompts = scope.suggestedPrompts,
            )
            val nid = UUID.randomUUID().toString()
            db.insertMessage(ChatMsg(nid, sid, "guardrail_notice", scope.gentleMessage, notices = listOf(notice), runGroupId = groupId, runNumber = runNumber, pairedPrompt = cleanQuery))
            emit(ChatStreamEvent.Notice(notice))
            emit(ChatStreamEvent.Done(sid, nid, "guardrail", "scope-router", groupId, runNumber, TokenStats(), false))
            return@flow
        }

        // Ring 3: Hybrid Retrieval + Deterministic Enrichment
        val scoredChunks = getRetriever(pack).retrieve(
            query = cleanQuery,
            countryCode = tuning.countryCode,
            intakeCycle = tuning.intakeCycle,
            topK = tuning.topK,
            rerankTopN = tuning.rerankTopN,
            hybridAlpha = tuning.hybridAlpha,
            allowedTrustTiers = tuning.allowedTrustTiers,
        )

        val (engineNotes, inlineAlerts, tableUrls) = runDeterministicEnrichment(pack, cleanQuery, tuning)
        for (alert in inlineAlerts) emit(ChatStreamEvent.Notice(alert))

        val channelBadges = mutableListOf<ChannelBadge>()
        val seenTitles = mutableSetOf<String>()
        for (sc in scoredChunks) {
            val ch = sc.chunk.applicationChannel
            if (ch != "ALL" && seenTitles.add(sc.chunk.title)) {
                channelBadges += ChannelBadge(
                    title = sc.chunk.title,
                    channel = ch,
                    label = CHANNEL_HUMAN_LABELS[ch] ?: ch,
                    tuitionEur = sc.chunk.tuitionEur.toInt().toString(),
                )
            }
        }
        val topBadges = channelBadges.take(6)
        if (topBadges.isNotEmpty()) emit(ChatStreamEvent.Badges(topBadges))

        val citations = scoredChunks.mapIndexed { idx, sc ->
            CitationItem(idx + 1, sc.chunk.title, sc.chunk.sourceUrl, sc.chunk.trustTier, sc.score)
        }
        val allowedUrls = buildSet {
            addAll(citations.map { it.url }.filter { it.isNotBlank() })
            addAll(tableUrls)
            addAll(
                listOf(
                    "https://www.uni-assist.de", "https://www.daad.de", "https://www.hochschulkompass.de",
                    "https://anabin.kmk.org", "https://zab.kmk.org", "https://digital.diplo.de/studium",
                    "https://pakistan.diplo.de", "https://eservices.hec.gov.pk", "https://attest.ibcc.edu.pk",
                )
            )
        }

        // Ring 4: Honest Abstention Check
        val topScore = scoredChunks.firstOrNull()?.score ?: 0.0
        if (topScore < tuning.abstentionFloor && engineNotes.isEmpty()) {
            val msg = "I don't have enough high-confidence official source data to answer that specific detail accurately, and I'd rather be honest than guess. Please verify directly on [DAAD](https://www.daad.de), [Hochschulkompass](https://www.hochschulkompass.de), [Anabin](https://anabin.kmk.org), or [Uni-Assist](https://www.uni-assist.de)."
            val notice = GuardrailNotice(
                category = "ABSTENTION",
                severity = "AMBER",
                title = "Not Enough Verified Official Evidence Yet",
                message = msg,
                suggestedPrompts = listOf(
                    "Show TU9 public universities for M.Sc. Computer Science Winter 2027",
                    "Check Anabin status for NUST, FAST, LUMS, or Virtual University",
                ),
            )
            val nid = UUID.randomUUID().toString()
            db.insertMessage(ChatMsg(nid, sid, "guardrail_notice", msg, citations = citations.take(3), notices = listOf(notice), runGroupId = groupId, runNumber = runNumber, pairedPrompt = cleanQuery))
            emit(ChatStreamEvent.Notice(notice))
            emit(ChatStreamEvent.Citations(citations.take(3)))
            emit(ChatStreamEvent.Done(sid, nid, "guardrail", "abstention-floor", groupId, runNumber, TokenStats(), false))
            return@flow
        }

        // Ring 5: Spotlighting Envelope
        val spotlit = Spotlighting.buildSpotlitContext(
            chunks = scoredChunks.map { it.chunk },
            deterministicEngineNotes = engineNotes,
            countryName = pack.countryPack.countryName,
            intakeLabel = pack.intakePack.label,
        )

        // Token Quota Gate
        val todayUsed = db.getTodayTokensUsed()
        if (session.tokensUsed >= tuning.sessionTokenCap || todayUsed >= tuning.dailyTokenCap) {
            val reason = if (session.tokensUsed >= tuning.sessionTokenCap) {
                "This conversation reached its configured token limit (${tuning.sessionTokenCap} tokens). Start a New Chat or raise the limit in Menu (☰) → API Keys & RAG Tuning."
            } else {
                "You've reached your daily token safety cap (${tuning.dailyTokenCap} tokens). Adjust it anytime in Menu (☰) → API Keys & RAG Tuning."
            }
            val notice = GuardrailNotice("TOKEN_CAP_REACHED", "AMBER", "Token Budget Cap Reached", reason)
            emit(ChatStreamEvent.Notice(notice))
            emit(ChatStreamEvent.Done(sid, UUID.randomUUID().toString(), "guardrail", "quota-gate", groupId, runNumber, TokenStats(), false))
            return@flow
        }

        // Build neutral conversation history + grounded prompt
        val history = recentRows.filter { it.role == "user" || it.role == "assistant" }.takeLast(6)
            .map { CanonicalMessage(it.role, it.content.take(1500)) } +
            CanonicalMessage("user", "VERIFIED CONTEXT:\n${spotlit.wrappedEvidenceBlock}\n\nSTUDENT QUESTION:\n$cleanQuery")

        // Ring 6: Active Provider Stream with transparent fallback
        val collected = StringBuilder()
        val noticesList = mutableListOf<GuardrailNotice>()
        var usage = TokenStats()
        var offlineFallback = false

        try {
            gateway.streamChat(tuning.activeProvider, tuning.activeModel, spotlit.systemPreamble, history, tuning)
                .collect { ch ->
                    if (ch.deltaText.isNotEmpty()) {
                        collected.append(ch.deltaText)
                        emit(ChatStreamEvent.Token(ch.deltaText))
                    }
                    ch.usage?.let { usage = it }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LlmProviderException) {
            offlineFallback = true
            val fbNotice = GuardrailNotice(
                category = e.code,
                severity = if (e.code == "GEMINI_KEY_MISSING") "INFO" else "AMBER",
                title = "Provider Fallback (${tuning.activeProvider} / ${tuning.activeModel} → ${e.code})",
                message = "${e.userMessage}\n\n*(Showing verified deterministic data below instead of failing.)*",
            )
            noticesList += fbNotice
            emit(ChatStreamEvent.Notice(fbNotice))
            val digest = buildOfflineVerifiedDigest(scoredChunks, engineNotes, topBadges)
            collected.append(digest)
            emit(ChatStreamEvent.Token(digest))
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            offlineFallback = true
            val fbNotice = GuardrailNotice(
                category = "UNEXPECTED_PROVIDER_ERROR",
                severity = "AMBER",
                title = "Provider Fallback (${tuning.activeProvider} / ${tuning.activeModel})",
                message = "${SecretRedactor.redact(e.message ?: "Unexpected streaming error.").take(180)}\n\n*(Showing verified deterministic data below instead of failing.)*",
            )
            noticesList += fbNotice
            emit(ChatStreamEvent.Notice(fbNotice))
            val digest = buildOfflineVerifiedDigest(scoredChunks, engineNotes, topBadges)
            collected.append(digest)
            emit(ChatStreamEvent.Token(digest))
        }

        val rawAnswer = collected.toString()
        val verified = OutputVerifier.verifyAndSanitize(rawAnswer, allowedUrls, tuning.countryCode)
        if (verified.safeMarkdown.length > rawAnswer.length && verified.safeMarkdown.startsWith(rawAnswer)) {
            emit(ChatStreamEvent.Token(verified.safeMarkdown.substring(rawAnswer.length)))
        }
        if (verified.guardrailNotes.isNotEmpty()) {
            val gn = GuardrailNotice("OUTPUT_VERIFIED", "INFO", "Output Fact & Link Guard Applied", verified.guardrailNotes.joinToString(" "))
            noticesList += gn
            emit(ChatStreamEvent.Notice(gn))
        }

        if (!offlineFallback && usage.total == 0) {
            val pEst = ((spotlit.wrappedEvidenceBlock.length + cleanQuery.length) / 4).coerceAtLeast(1)
            val cEst = (verified.safeMarkdown.length / 4).coerceAtLeast(1)
            usage = TokenStats(pEst, cEst, pEst + cEst)
        }
        if (!offlineFallback && usage.total > 0) {
            db.recordTokensAtomic(tuning.activeProvider, usage.prompt, usage.completion)
        }

        val finalProvider = if (offlineFallback) "offline-verified" else tuning.activeProvider
        val finalModel = if (offlineFallback) "deterministic-rag" else tuning.activeModel
        val asstId = UUID.randomUUID().toString()
        db.insertMessage(
            ChatMsg(
                id = asstId,
                sessionId = sid,
                role = "assistant",
                content = verified.safeMarkdown,
                providerId = finalProvider,
                modelId = finalModel,
                citations = citations,
                channelBadges = topBadges,
                notices = noticesList,
                tokens = usage,
                runGroupId = groupId,
                runNumber = runNumber,
                pairedPrompt = cleanQuery,
            )
        )
        emit(ChatStreamEvent.Citations(citations))
        emit(ChatStreamEvent.Done(sid, asstId, finalProvider, finalModel, groupId, runNumber, usage, offlineFallback))
    }

    private fun runDeterministicEnrichment(
        pack: KnowledgePackRepository.LoadedPack,
        query: String,
        tuning: TuningConfig,
    ): Triple<List<String>, List<GuardrailNotice>, List<String>> {
        val low = query.lowercase()
        val notes = mutableListOf<String>()
        val alerts = mutableListOf<GuardrailNotice>()

        // 1. Expatrio vs Application Portal clarification
        if (listOf("expatrio", "fintiba", "coracle").any { it in low }) {
            notes += "CRITICAL CLARIFICATION: Expatrio and Fintiba are POST-ADMISSION fintech/relocation services (Blocked Account €11,904/yr = €992/mo + TK/statutory health insurance). You CANNOT submit university admission applications through Expatrio."
            alerts += GuardrailNotice(
                "ADVISORY_ALERT", "INFO", "Expatrio ≠ Application Portal",
                "Expatrio handles your Blocked Account & Health Insurance AFTER admission. University applications go via Direct Portals, Uni-Assist (Full/VPD), Hochschulstart DoSV, or LMU Dual Parallel.",
            )
        }

        // 2. Pakistan APS / GAT / Apostille statutory facts
        if (tuning.countryCode.equals("PK", ignoreCase = true) &&
            listOf("aps", "gat", "apostille", "mofa", "hec", "ibcc", "attest").any { it in low }
        ) {
            notes += "PAKISTAN STATUTORY FACTS (Dec 2026): APS required = FALSE (${pack.countryPack.apsWarningNote}). HEC GAT required by Germany = FALSE. MOFA Hague Apostille valid in Germany = FALSE (${pack.countryPack.hagueObjectionWarning})."
        }

        // 3. Anti-scam / bot-scalping alert
        if (scamHints.any { it in low }) {
            alerts += GuardrailNotice(
                "ADVISORY_ALERT", "HIGH", "Security & Fraud Protection Alert",
                "Never pay agents for 'guaranteed' digital.diplo.de/VFS slots, bot-scalped appointments, fake MOI admissions, or third-party Uni-Assist payment markups.",
            )
            notes += "SECURITY ALERT: Warn student clearly against paying Telegram/WhatsApp appointment-bot scalpers (PKR 150,000–350,000 / €300–€1,000+) and fake 'guaranteed MOI without IELTS' promises."
        }

        // 4. Modified Bavarian CGPA calculation
        cgpaRegex.find(query)?.let { m ->
            val rawVal = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toDoubleOrNull()
            if (rawVal != null && rawVal in 0.1..4.0) {
                val g = AnabinAndGradeEngine.computeModifiedBavarianGrade(rawVal, 4.0, 2.0)
                notes += "EXACT BAVARIAN GRADE CALCULATION: $rawVal/4.00 (with N_min=2.00) -> German Grade ${g.germanGrade} (${g.descriptor}; untruncated=${g.exactUntruncated}). ${g.competitivenessSummary} ${g.uniAssistWarning}"
            }
        }

        // 5. Anabin university check
        for (hint in pkUniHints) {
            if (hint in low) {
                val qual = when {
                    listOf("adp", "2-year", "2 year", "associate").any { it in low } -> "PK_ADP_BA_BSC_14YR"
                    listOf("fsc", "hssc", "inter").any { it in low } -> "PK_HSSC_12YR"
                    else -> "PK_BS_BE_16YR"
                }
                val an = AnabinAndGradeEngine.checkAnabinAndRoute(pack, hint, qual)
                an.bestMatch?.let { bm ->
                    notes += "ANABIN LOOKUP (${bm.nameOfficial}): Status=${bm.anabinStatus}, HEC Recognized=${bm.hecRecognized}, City=${bm.city}, Route=${an.germanRoute} (${an.routeSummary}). Notes: ${bm.notes}"
                }
                break
            }
        }

        // 6. Uni-Assist & PKR Cost Calculation
        if (listOf("fee", "cost", "pkr", "budget", "how much", "kharcha", "uni-assist", "uni assist", "tuition", "tum").any { it in low }) {
            val uaCount = uaCountRegex.find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 15) ?: 3
            val uniKey = if ("tum" in low || "tu munich" in low) "tum" else null
            val state = when {
                listOf("kit", "stuttgart", "heidelberg", "mannheim", "freiburg", "tuebingen", "tübingen", "baden").any { it in low } -> "BW"
                uniKey != null -> "BY"
                else -> "NW"
            }
            val cost = CostEstimator.estimate(
                pack,
                CostEstimateRequest(
                    uniAssistProgramCount = uaCount,
                    directPortalProgramCount = 2,
                    federalStateCode = state,
                    universityKey = uniKey,
                    eurToLocalRate = tuning.eurToLocalRate,
                ),
            )
            notes += """EXACT COST CALCULATION (${cost.intakeCycle}, 1 EUR = ${cost.eurToLocalRate} ${cost.currencyCode}):
- Uni-Assist fee for $uaCount course(s): €${String.format(Locale.US, "%.2f", cost.uniAssistFeeEur)} (€75 first + €30 × ${maxOf(0, uaCount - 1)} add'l)
- First-semester tuition (${uniKey ?: state}): €${String.format(Locale.US, "%,.2f", cost.tuitionFirstSemesterEur)}
- Pre-departure costs (apps+attestation+IELTS+visa): €${String.format(Locale.US, "%,.2f", cost.upfrontPreDepartureEur)} (~${cost.currencyCode} ${String.format(Locale.US, "%,.0f", cost.upfrontPreDepartureLocal)})
- Year-1 Grand Total (incl. €11,904 Blocked Account + €175 SWIFT buffer + fees): €${String.format(Locale.US, "%,.2f", cost.grandTotalYear1Eur)} (~${cost.currencyCode} ${String.format(Locale.US, "%,.0f", cost.grandTotalYear1Local)})"""
        }

        // 7. Visa Reverse Timeline
        if (listOf("visa", "embassy", "consulate", "islamabad", "karachi", "rawalpindi", "sindh", "punjab", "deadline", "timeline", "when should i apply", "wait").any { it in low }) {
            val region = if (listOf("karachi", "sindh", "balochistan", "quetta", "hyderabad").any { it in low }) "Sindh" else "Punjab"
            val tl = TimelineAndVisaPlanner.buildReverseTimeline(pack, residenceRegion = region)
            notes += "VISA TIMELINE (${tl.missionName} for $region): Estimated digital.diplo.de queue = ${tl.estimatedPortalWaitMonths}, Lectures start ~${tl.lectureStartDate}. Status: ${tl.onTrackStatus} Remonstration abolished (since July 1, 2025)."
        }

        // 8. Exhaustive Sorted Program Table Engine
        val tableRes = ProgramQueryEngine.buildVerifiedProgramTable(pack.programs, query)
        if (tableRes != null) {
            notes += """EXACT VERIFIED SQL PROGRAM TABLE (${tableRes.rowCount} programs | Filter: ${tableRes.filterSummary} | Sort: ${tableRes.sortDescription}):
STRICT FORMATTING DIRECTIVE: Reproduce THIS EXACT Markdown table in your reply, keeping **ALL ${tableRes.rowCount} rows**, keeping **Deadline (WiSe 2027/28) as the FIRST column**, and keeping the exact ascending deadline sort order (earliest deadline on top). Do NOT drop rows or move Deadline.

${tableRes.markdownTable}"""
        }

        return Triple(notes, alerts, tableRes?.sourceUrls.orEmpty())
    }

    private fun buildOfflineVerifiedDigest(
        chunks: List<ScoredChunk>,
        engineNotes: List<String>,
        channelBadges: List<ChannelBadge>,
    ): String {
        val tableNotes = engineNotes.filter { "EXACT VERIFIED SQL PROGRAM TABLE" in it }
        val otherNotes = engineNotes.filter { "EXACT VERIFIED SQL PROGRAM TABLE" !in it }
        val parts = mutableListOf(
            "> **Verified Offline Mode:** Open the top-left Menu (☰) → **API Keys & RAG Tuning** to enter an API key and select an exact key-qualified model ID from the dropdown."
        )
        if (tableNotes.isNotEmpty()) {
            val cleaned = tableNotes.map {
                it.replace("STRICT FORMATTING DIRECTIVE: Reproduce THIS EXACT Markdown table in your reply, keeping ", "Showing ")
            }
            parts += "### Verified Program Table\n" + cleaned.joinToString("\n\n")
        }
        if (channelBadges.isNotEmpty()) {
            parts += "### Application Channels Detected\n" +
                channelBadges.take(5).joinToString("\n") { "- **${it.title}** → `${it.label}`" }
        }
        if (otherNotes.isNotEmpty()) {
            parts += "### Verified Calculations & Statutory Checks\n" + otherNotes.joinToString("\n\n")
        }
        if (chunks.isNotEmpty() && tableNotes.isEmpty()) {
            val srcLines = chunks.take(4).mapIndexed { idx, sc ->
                val snippet = sc.chunk.text.take(420).trim()
                "**${idx + 1}. [${sc.chunk.title}](${sc.chunk.sourceUrl})** (`${sc.chunk.trustTier}`)\n$snippet…"
            }
            parts += "### Top Official Sources Retrieved\n\n" + srcLines.joinToString("\n\n")
        }
        return parts.joinToString("\n\n")
    }
}
