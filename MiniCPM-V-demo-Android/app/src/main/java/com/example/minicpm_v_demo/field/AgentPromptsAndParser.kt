package com.example.minicpm_v_demo.field

import org.json.JSONArray
import org.json.JSONObject

/**
 * Prompt builders and fault-tolerant JSON/prose parsers for the two-stage on-device
 * field inspection pipeline. Designed for 1B-class multimodal models that may omit
 * strict JSON wrappers or emit <think> blocks.
 */
object AgentPromptsAndParser {

    fun buildStage1Prompt(
        manifest: KnowledgePackManifest?,
        locationLabel: String,
    ): String {
        val domainHint = manifest?.region?.takeIf { it.isNotBlank() } ?: "野外现场"
        val locPart = if (locationLabel.isNotBlank()) "点位：$locationLabel。" else ""
        return """
请作为严谨的现场视觉观测员客观描述这张照片（拍摄环境：$domainHint。$locPart）。
注意：只记录画面真实存在的物体与细节，不要硬套专业词汇，也不要编造不确定的学名。严格只输出一段 JSON：
{
  "category": "客观大类（如 挺水植物/浮水植物/岸线乔木/植物病害/野生动物或昆虫/铭牌/岩石地质/基础设施/日常杂物）",
  "visual_features": ["可见形态特征1", "颜色与纹理特征2", "局部结构特征3"],
  "habitat": "画面可见微环境",
  "detected_text": "画面中牌匾、标牌或卡片上的文字（没有则留空字符串）",
  "anomaly_signs": "仅填写明确可见的病斑、虫洞、霉层、破损或异常；画面正常请只写 无",
  "image_clarity": "CLEAR 或 BLURRY 或 DARK 或 OCCLUDED",
  "confidence": 0.75,
  "initial_guess": "客观判断主体是什么（如 水生花卉/落叶乔木/蝶类幼虫/标牌/岩石）"
}
只返回 JSON，不要输出多余解释。
        """.trimIndent()
    }

    fun buildStage2VerifyPrompt(
        observation: ObservationStep1,
        candidates: List<RetrievedCandidate>,
        userNote: String,
    ): String {
        val candidateBlock = buildString {
            candidates.forEachIndexed { idx, cand ->
                val e = cand.entry
                append("${idx + 1}. id=${e.id} | 名称=${e.name}")
                if (e.scientificName.isNotBlank()) append(" (${e.scientificName})")
                append(" | 类别=${e.category} | 风险等级=${e.sopLevel.name}\n")
                append("   典型特征：${e.visualCues}\n")
                append("   易混区分：${e.distinguishRules}\n")
                append("   缺项复查提示：${e.recheckPrompt}\n")
            }
        }.trim()

        val noteLine = if (userNote.isNotBlank()) "外业员补充说明：$userNote\n" else ""
        return """
请结合照片与下方本地知识库召回的候选档案进行闭卷核对。
规则：
1. 若照片特征清晰且明确符合某个候选条目（且排除了易混点），输出 CONFIRMED（若该条目为入侵物种/病虫害/隐患等高风险项，输出 ANOMALY_ALERT）。
2. 若照片模糊、逆光、缺少关键局部细节（例如看不清叶柄浮囊、叶背、岩石硬度/解理等），严禁猜名！必须输出 NEED_RECHECK 并明确指出要补拍什么。
3. 若照片目标完全不属于下方候选知识库（如无关动物/野生昆虫/日常杂物或未收录物种），或画面健康无病虫害却仅泛泛沾边“病斑/虫害”条目，严禁强行套入候选，必须输出 UNKNOWN_FOR_EXPERT。

初步视觉观测：类别=${observation.category}，特征=${observation.visualFeatures.joinToString("、")}，异常=${observation.anomalySigns}，清晰度=${observation.imageClarity}。
$noteLine
本地知识库候选条目：
$candidateBlock

请严格只输出 JSON：
{
  "decision": "CONFIRMED 或 NEED_RECHECK 或 ANOMALY_ALERT 或 UNKNOWN_FOR_EXPERT",
  "matched_entry_id": "最匹配的候选 id，未知则填空",
  "confidence": 0.80,
  "reasoning": "结合图片与知识库易混区分规则的判断依据（中文2句以内）",
  "recheck_instruction": "当 decision 为 NEED_RECHECK 时给出的具体补拍或核验指令，否则留空",
  "anomaly_summary": "当存在异常/入侵/隐患时简要说明风险，否则留空"
}
        """.trimIndent()
    }

    fun buildRecheckVerifyPrompt(
        initialObs: ObservationStep1?,
        candidates: List<RetrievedCandidate>,
        humanConfirmation: String,
        hasNewPhoto: Boolean,
    ): String {
        val candidateBlock = candidates.joinToString("\n") { cand ->
            val e = cand.entry
            "- id=${e.id} | 名称=${e.name} | 风险=${e.sopLevel.name} | 特征=${e.visualCues} | 区分=${e.distinguishRules}"
        }
        val prevText = initialObs?.let {
            "首轮观测：${it.visualFeatures.joinToString("、")}（初步猜测：${it.initialGuess}）"
        } ?: ""
        val photoNote = if (hasNewPhoto) "本轮附带了巡检员最新补拍的局部微距/复查照片。" else "本轮未补拍新图，请结合巡检员现场人工核验结论做最终裁决。"

        return """
你正在执行外业复查终判。$photoNote
$prevText
巡检员现场核验反馈：${humanConfirmation.ifBlank { "无额外文字确认" }}

候选档案：
$candidateBlock

请只输出 JSON：
{
  "decision": "CONFIRMED 或 NEED_RECHECK 或 ANOMALY_ALERT 或 UNKNOWN_FOR_EXPERT",
  "matched_entry_id": "匹配的候选 id，无法确定则填空",
  "confidence": 0.85,
  "reasoning": "复查后结论依据（中文2句以内）",
  "recheck_instruction": "若仍需补拍则说明，否则留空",
  "anomaly_summary": "若为异常/入侵/隐患请写风险摘要，否则留空"
}
        """.trimIndent()
    }

    internal fun isNoAnomalyPhrase(raw: String): Boolean {
        val t = raw.trim().lowercase()
        return t.isEmpty() || t == "无" || t == "none" || t == "n/a" ||
            t.startsWith("无异常") || t.startsWith("无明显") || t.startsWith("无可见") ||
            t.startsWith("没有") || t.startsWith("未见") || t.startsWith("正常")
    }

    fun stripThinkingAndFences(raw: String): String {
        var text = raw.trim()
        text = text.replace(Regex("(?s)<think>.*?</think>"), "").trim()
        text = text.replace(Regex("(?s)<think>.*$"), "").trim()
        val fenceRegex = Regex("(?s)```(?:json)?\\s*(.*?)\\s*```")
        fenceRegex.find(text)?.let {
            text = it.groupValues[1].trim()
        }
        return text
    }

    internal fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = stripThinkingAndFences(raw)
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val candidate = cleaned.substring(start, end + 1)
            .replace(Regex(",\\s*([}\\]])"), "$1")
        return try {
            JSONObject(candidate)
        } catch (_: Throwable) {
            null
        }
    }

    fun parseStage1Observation(raw: String): ObservationStep1 {
        val json = extractJsonObject(raw)
        if (json != null) {
            val features = mutableListOf<String>()
            val arr = json.opt("visual_features")
            when (arr) {
                is JSONArray -> {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) features.add(item)
                    }
                }
                is String -> {
                    arr.split("、", ",", "，", ";").map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { features.add(it) }
                }
            }
            val conf = json.optDouble("confidence", 0.55).let {
                if (it.isNaN()) 0.55 else it.coerceIn(0.0, 1.0)
            }
            val rawText = json.optString("detected_text", "").trim()
            val cleanedText = if (rawText in setOf("无", "没有", "暂无", "none", "None", "N/A", "无文字")) "" else rawText
            val rawGuess = json.optString("initial_guess", "").trim()
            val cleanedGuess = if (rawGuess in setOf("无", "未知", "无法确定", "none", "None")) "" else rawGuess
            val rawAnomaly = json.optString("anomaly_signs", "无").trim()
            val cleanedAnomaly = if (isNoAnomalyPhrase(rawAnomaly)) "无" else rawAnomaly
            return ObservationStep1(
                category = json.optString("category", "").ifBlank { "待识别目标" },
                visualFeatures = features,
                habitat = json.optString("habitat", ""),
                detectedText = cleanedText,
                anomalySigns = cleanedAnomaly,
                imageClarity = json.optString("image_clarity", "CLEAR").uppercase(),
                confidence = conf,
                initialGuess = cleanedGuess,
                rawResponse = raw,
            )
        }

        // Graceful fallback when a small model answers in prose instead of JSON.
        val cleaned = stripThinkingAndFences(raw)
        val clarity = when {
            cleaned.contains("模糊") || cleaned.contains("不清") -> "BLURRY"
            cleaned.contains("太暗") || cleaned.contains("逆光") -> "DARK"
            else -> "CLEAR"
        }
        val anomaly = if (cleaned.contains("异常") || cleaned.contains("病斑") || cleaned.contains("破损") || cleaned.contains("卵块")) {
            cleaned.take(80)
        } else {
            "无"
        }
        val guess = Regex("(?:初步判断|可能是|疑似|名称)[：:]\\s*([^\\n，。；]{1,24})")
            .find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return ObservationStep1(
            category = "端侧文本观测",
            visualFeatures = listOf(cleaned.take(120)).filter { it.isNotBlank() },
            habitat = "",
            detectedText = "",
            anomalySigns = anomaly,
            imageClarity = clarity,
            confidence = 0.5,
            initialGuess = guess,
            rawResponse = raw,
        )
    }

    data class ParsedStage2(
        val verdict: DecisionVerdict,
        val matchedEntryId: String,
        val confidence: Double,
        val reasoning: String,
        val recheckInstruction: String,
        val anomalySummary: String,
    )

    fun parseStage2Decision(
        raw: String,
        candidates: List<RetrievedCandidate>,
    ): ParsedStage2 {
        val json = extractJsonObject(raw)
        if (json != null) {
            val verdict = DecisionVerdict.fromWire(json.optString("decision", ""))
            var matchedId = json.optString("matched_entry_id", "").trim()
            if (matchedId.isNotEmpty() && candidates.none { it.entry.id == matchedId }) {
                // Allow fuzzy match by entry name if model emitted name instead of id.
                matchedId = candidates.firstOrNull {
                    it.entry.name == matchedId || matchedId.contains(it.entry.name)
                }?.entry?.id.orEmpty()
            }
            val conf = json.optDouble("confidence", 0.6).let {
                if (it.isNaN()) 0.6 else it.coerceIn(0.0, 1.0)
            }
            return ParsedStage2(
                verdict = verdict,
                matchedEntryId = matchedId,
                confidence = conf,
                reasoning = json.optString("reasoning", "").ifBlank { stripThinkingAndFences(raw).take(140) },
                recheckInstruction = json.optString("recheck_instruction", ""),
                anomalySummary = json.optString("anomaly_summary", ""),
            )
        }

        val cleaned = stripThinkingAndFences(raw)
        val matchedByName = candidates.firstOrNull { cleaned.contains(it.entry.name) }
        val verdict = when {
            cleaned.contains("NEED_RECHECK") || cleaned.contains("补拍") || cleaned.contains("复查") -> DecisionVerdict.NEED_RECHECK
            cleaned.contains("ANOMALY_ALERT") || cleaned.contains("预警") || cleaned.contains("入侵") -> DecisionVerdict.ANOMALY_ALERT
            cleaned.contains("UNKNOWN") || cleaned.contains("未收录") || cleaned.contains("无法确认") -> DecisionVerdict.UNKNOWN_FOR_EXPERT
            matchedByName != null -> if (matchedByName.entry.sopLevel == SopLevel.ANOMALY_ALERT) {
                DecisionVerdict.ANOMALY_ALERT
            } else {
                DecisionVerdict.CONFIRMED
            }
            else -> DecisionVerdict.UNKNOWN_FOR_EXPERT
        }
        return ParsedStage2(
            verdict = verdict,
            matchedEntryId = matchedByName?.entry?.id.orEmpty(),
            confidence = if (matchedByName != null) 0.6 else 0.3,
            reasoning = cleaned.take(160),
            recheckInstruction = if (verdict == DecisionVerdict.NEED_RECHECK) {
                matchedByName?.entry?.recheckPrompt ?: "请拉近对焦目标关键局部特征后补拍复查。"
            } else {
                ""
            },
            anomalySummary = if (verdict == DecisionVerdict.ANOMALY_ALERT) cleaned.take(100) else "",
        )
    }
}
