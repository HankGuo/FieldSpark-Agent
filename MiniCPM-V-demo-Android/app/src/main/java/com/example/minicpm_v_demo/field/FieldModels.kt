package com.example.minicpm_v_demo.field

/** Inspection pipeline mode selected by the field operator. */
enum class InspectionMode {
    AUTO_INSPECT,
    SIGN_OCR,
}

/** Standard operating procedure risk severity stored in a knowledge pack entry. */
enum class SopLevel {
    ROUTINE,
    MONITOR,
    ANOMALY_ALERT;

    companion object {
        fun fromWire(value: String?): SopLevel = when (value?.trim()?.uppercase()) {
            "ANOMALY_ALERT", "ALERT", "HIGH" -> ANOMALY_ALERT
            "MONITOR", "WATCH", "MEDIUM" -> MONITOR
            else -> ROUTINE
        }
    }
}

/** Final or intermediate Agent verdict on a field sample. */
enum class DecisionVerdict {
    CONFIRMED,
    NEED_RECHECK,
    ANOMALY_ALERT,
    UNKNOWN_FOR_EXPERT;

    companion object {
        fun fromWire(value: String?): DecisionVerdict = when (value?.trim()?.uppercase()) {
            "CONFIRMED", "MATCH", "OK" -> CONFIRMED
            "NEED_RECHECK", "RECHECK", "UNCERTAIN_RECHECK" -> NEED_RECHECK
            "ANOMALY_ALERT", "ANOMALY", "ALERT", "INVASIVE", "HAZARD" -> ANOMALY_ALERT
            else -> UNKNOWN_FOR_EXPERT
        }
    }
}

/** Metadata parsed from manifest.json inside a .fpack archive. */
data class KnowledgePackManifest(
    val packId: String,
    val title: String,
    val domain: String,
    val region: String,
    val version: String,
    val createdAt: String,
    val schemaVersion: String,
    val entryCount: Int,
    val dbSha256: String,
)

/** Local installed knowledge pack descriptor on device storage. */
data class InstalledKnowledgePack(
    val manifest: KnowledgePackManifest,
    val dirPath: String,
    val dbPath: String,
    val builtIn: Boolean,
)

/** Single structured reference entry stored inside a pack's kb.db. */
data class KnowledgeEntry(
    val id: String,
    val name: String,
    val scientificName: String,
    val category: String,
    val keywords: String,
    val visualCues: String,
    val habitat: String,
    val distinguishRules: String,
    val recheckPrompt: String,
    val confirmChoices: List<String>,
    val sopLevel: SopLevel,
    val sopAction: String,
    val requiredFields: List<String>,
    val thumbRelPath: String,
    val thumbAbsPath: String? = null,
)

/** Ranked candidate returned by local knowledge search. */
data class RetrievedCandidate(
    val entry: KnowledgeEntry,
    val score: Double,
    val matchedTokens: List<String>,
)

/** Structured visual observation produced by Stage 1 on-device VLM inference. */
data class ObservationStep1(
    val category: String,
    val visualFeatures: List<String>,
    val habitat: String,
    val detectedText: String,
    val anomalySigns: String,
    val imageClarity: String,
    val confidence: Double,
    val initialGuess: String,
    val rawResponse: String,
)

/** Single step in the visible Agent execution trace. */
data class AgentTraceStep(
    val stepName: String,
    val status: String,
    val durationMs: Long,
    val detail: String,
)

/** Complete Agent decision result rendered in UI and saved to ledger. */
data class FieldDecisionResult(
    val mode: InspectionMode,
    val verdict: DecisionVerdict,
    val matchedEntry: KnowledgeEntry?,
    val candidates: List<RetrievedCandidate>,
    val observation: ObservationStep1?,
    val ocrText: String,
    val confidence: Double,
    val reasoning: String,
    val recheckInstruction: String,
    val anomalySummary: String,
    val sopAction: String,
    val missingFields: List<String>,
    val traceSteps: List<AgentTraceStep>,
    val humanConfirmation: String = "",
)

/** Persisted field survey ledger record exported to CSV / Markdown. */
data class PatrolLedgerRecord(
    val id: Long = 0L,
    val createdAtIso: String,
    val packId: String,
    val packTitle: String,
    val mode: InspectionMode,
    val verdict: DecisionVerdict,
    val entryId: String,
    val targetName: String,
    val scientificName: String,
    val category: String,
    val confidence: Double,
    val locationLabel: String,
    val latitude: Double?,
    val longitude: Double?,
    val altitude: Double?,
    val sopLevel: SopLevel,
    val sopAction: String,
    val reasoning: String,
    val ocrText: String,
    val humanConfirmation: String,
    val primaryPhotoPath: String,
    val recheckPhotoPath: String = "",
    val offlineMode: Boolean = true,
)

/** Abstraction over on-device multimodal inference for prod + deterministic testing. */
interface VisionInferenceBackend {
    val backendLabel: String
    fun isReady(): Boolean
    suspend fun inferWithImage(
        imageBytes: ByteArray,
        prompt: String,
        sliceCap: Int,
        maxTokens: Int = 512,
    ): String

    suspend fun continueConversation(
        imageBytes: ByteArray,
        prompt: String,
        sliceCap: Int,
        reusePriorKv: Boolean,
        maxTokens: Int = 512,
    ): String = inferWithImage(imageBytes, prompt, sliceCap, maxTokens)
}

/** Abstraction over on-device OCR inference for plant plaques and sample cards. */
interface OcrInferenceBackend {
    fun isReady(): Boolean
    suspend fun recognizeText(imageBytes: ByteArray): String
}

/** Abstraction over local offline knowledge search. */
interface KnowledgeSearchEngine {
    fun currentManifest(): KnowledgePackManifest?
    fun search(query: String, limit: Int = 3): List<RetrievedCandidate>
    fun findById(entryId: String): KnowledgeEntry?
}
