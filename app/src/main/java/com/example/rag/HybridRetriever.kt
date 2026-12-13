package com.example.rag

import com.example.data.KnowledgeChunk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.sqrt

data class ScoredChunk(
    val chunk: KnowledgeChunk,
    val score: Double,
)

/**
 * Zero-dependency portable multilingual Hybrid Retriever mirroring
 * `embedder_and_reranker.py` + `portable_pack_retriever.py`:
 * - Signed 384-dim word + bigram + char-4-gram hashing vectors (cosine similarity)
 * - Okapi BM25 lexical scoring over title + body
 * - Reciprocal Rank Fusion (RRF, k=60) weighted by `hybridAlpha`
 * - Authority tier boost (`TIER_1_OFFICIAL` 1.15 > `TIER_2_PARTNER_FINTECH` 1.04 > `TIER_3` 0.90)
 */
class HybridRetriever(private val chunks: List<KnowledgeChunk>, private val dim: Int = 384) {

    private val tokenRegex = Regex("""[a-z0-9äöüß€+]+""", RegexOption.IGNORE_CASE)
    private val trustBoost = mapOf(
        "TIER_1_OFFICIAL" to 1.15,
        "TIER_2_PARTNER_FINTECH" to 1.04,
        "TIER_3_COMMUNITY_EXPERIENTIAL" to 0.90,
        "TIER_4_QUARANTINED" to 0.0,
    )

    private val chunkVectors: List<FloatArray> by lazy { chunks.map { embed(it.title + " " + it.text) } }
    private val docTokens: List<List<String>> by lazy { chunks.map { tokenize(it.title + " " + it.text) } }
    private val avgDocLen: Double by lazy {
        if (docTokens.isEmpty()) 1.0 else docTokens.sumOf { it.size }.toDouble() / docTokens.size
    }
    private val idfMap: Map<String, Double> by lazy {
        val n = chunks.size.toDouble().coerceAtLeast(1.0)
        val df = mutableMapOf<String, Int>()
        for (toks in docTokens) {
            for (t in toks.toSet()) df[t] = (df[t] ?: 0) + 1
        }
        df.mapValues { (_, count) -> ln(1.0 + (n - count + 0.5) / (count + 0.5)) }
    }

    fun retrieve(
        query: String,
        countryCode: String = "PK",
        intakeCycle: String = "WiSe_2027_28",
        topK: Int = 24,
        rerankTopN: Int = 8,
        hybridAlpha: Double = 0.55,
        allowedTrustTiers: List<String> = listOf("TIER_1_OFFICIAL", "TIER_2_PARTNER_FINTECH", "TIER_3_COMMUNITY_EXPERIENTIAL"),
        rrfK: Int = 60,
    ): List<ScoredChunk> {
        val cc = countryCode.uppercase()
        val eligibleIndices = chunks.indices.filter { i ->
            val c = chunks[i]
            (c.countryCode == "ALL" || c.countryCode.equals(cc, ignoreCase = true)) &&
                (c.intakeCycle == "ALL" || c.intakeCycle == intakeCycle) &&
                c.trustTier != "TIER_4_QUARANTINED" &&
                (allowedTrustTiers.isEmpty() || c.trustTier in allowedTrustTiers)
        }
        if (eligibleIndices.isEmpty()) return emptyList()

        val qVec = embed(query)
        val qTokens = tokenize(query)

        val denseRanking = eligibleIndices
            .map { i -> i to cosine(qVec, chunkVectors[i]) }
            .sortedByDescending { it.second }
            .take(topK)

        val bm25Ranking = eligibleIndices
            .map { i -> i to bm25(qTokens, docTokens[i]) }
            .sortedByDescending { it.second }
            .take(topK)

        val fused = mutableMapOf<Int, Double>()
        denseRanking.forEachIndexed { rank, (idx, _) ->
            fused[idx] = (fused[idx] ?: 0.0) + hybridAlpha * (1.0 / (rrfK + rank + 1))
        }
        bm25Ranking.forEachIndexed { rank, (idx, score) ->
            if (score > 0.0) {
                fused[idx] = (fused[idx] ?: 0.0) + (1.0 - hybridAlpha) * (1.0 / (rrfK + rank + 1))
            }
        }

        // Normalize into intuitive [0..1] confidence score with trust boost & lexical overlap bonus
        val qSet = qTokens.toSet()
        val maxFused = fused.values.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        return fused.entries
            .map { (idx, rrfScore) ->
                val chunk = chunks[idx]
                val boost = trustBoost[chunk.trustTier] ?: 0.9
                val docSet = docTokens[idx].toSet()
                val overlap = if (qSet.isNotEmpty()) qSet.intersect(docSet).size.toDouble() / qSet.size else 0.0
                val normRrf = (rrfScore / maxFused) * 0.55 + overlap * 0.45
                ScoredChunk(chunk, (normRrf * boost).coerceIn(0.0, 1.0))
            }
            .sortedByDescending { it.score }
            .take(rerankTopN)
    }

    private fun tokenize(text: String): List<String> =
        tokenRegex.findAll(text.lowercase()).map { it.value }.toList()

    private fun bm25(qTokens: List<String>, dTokens: List<String>, k1: Double = 1.5, b: Double = 0.75): Double {
        if (qTokens.isEmpty() || dTokens.isEmpty()) return 0.0
        val tf = mutableMapOf<String, Int>()
        for (t in dTokens) tf[t] = (tf[t] ?: 0) + 1
        val dl = dTokens.size.toDouble()
        var score = 0.0
        for (qt in qTokens) {
            val f = (tf[qt] ?: 0).toDouble()
            if (f == 0.0) continue
            val idf = idfMap[qt] ?: 0.0
            score += idf * ((f * (k1 + 1.0)) / (f + k1 * (1.0 - b + b * (dl / avgDocLen))))
        }
        return score
    }

    private fun embed(raw: String): FloatArray {
        val vec = FloatArray(dim)
        val tokens = tokenize(raw)
        val features = mutableListOf<Pair<String, Float>>()
        for (t in tokens) features += "w:$t" to 1.5f
        for (i in 0 until tokens.size - 1) features += "b:${tokens[i]}_${tokens[i + 1]}" to 2.0f
        for (tok in tokens) {
            if (tok.length >= 4) {
                for (j in 0..tok.length - 4) features += "c:${tok.substring(j, j + 4)}" to 0.35f
            }
        }
        val md = MessageDigest.getInstance("SHA-256")
        for ((feat, weight) in features) {
            val digest = md.digest(feat.toByteArray(Charsets.UTF_8))
            val rawInt = ByteBuffer.wrap(digest, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val idx = ((rawInt.toLong() and 0xFFFFFFFFL) % dim).toInt()
            val sign = if ((digest[4].toInt() and 1) == 0) 1.0f else -1.0f
            vec[idx] += sign * weight
        }
        var sumSq = 0.0f
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq)
        if (norm > 1e-8f) {
            for (i in vec.indices) vec[i] /= norm
        }
        return vec
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        for (i in a.indices) dot += a[i] * b[i]
        return dot
    }
}
