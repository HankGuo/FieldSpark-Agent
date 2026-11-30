package com.example.minicpm_v_demo.field

/**
 * Multi-step on-device field inspection Agent orchestrator.
 *
 * Implements the 5-stage offline multimodal FieldSpark inspection loop:
 *   1. Local visual/OCR perception (MiniCPM-V 4.7 1B / MiniCPM-OCR 1.0)
 *   2. Offline knowledge retrieval from the mounted .fpack SQLite index
 *   3. Closed-book candidate comparison + restraint gating
 *   4. Missing-detail recheck prompting / human confirmation merge
 *   5. Missing-field completeness check prior to ledger export
 */
class FieldAgentOrchestrator(
    private val visionBackend: VisionInferenceBackend,
    private val ocrBackend: OcrInferenceBackend,
    private val knowledgeSearch: KnowledgeSearchEngine,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {

    companion object {
        const val MIN_RECALL_SCORE = 2.2
        const val MIN_CONFIDENCE_TO_CONFIRM = 0.55
        const val DEFAULT_INITIAL_SLICE_CAP = 2
        const val DEFAULT_RECHECK_SLICE_CAP = 4
    }

    suspend fun inspect(
        imageBytes: ByteArray,
        mode: InspectionMode,
        locationLabel: String,
        hasGpsCoordinates: Boolean,
        userNote: String = "",
        initialSliceCap: Int = DEFAULT_INITIAL_SLICE_CAP,
        verifySliceCap: Int = DEFAULT_RECHECK_SLICE_CAP,
    ): FieldDecisionResult {
        val trace = mutableListOf<AgentTraceStep>()
        val manifest = knowledgeSearch.currentManifest()

        if (mode == InspectionMode.SIGN_OCR) {
            return runSignOcrPipeline(
                imageBytes = imageBytes,
                locationLabel = locationLabel,
                hasGpsCoordinates = hasGpsCoordinates,
                sliceCap = initialSliceCap,
                trace = trace,
            )
        }

        // Step 1: Extract structured visual features locally without forcing a wild guess.
        val t1Start = clockMs()
        val stage1Prompt = AgentPromptsAndParser.buildStage1Prompt(manifest, locationLabel)
        val stage1Raw = visionBackend.inferWithImage(
            imageBytes = imageBytes,
            prompt = stage1Prompt,
            sliceCap = initialSliceCap.coerceIn(1, 9),
            maxTokens = 512,
        )
        val observation = AgentPromptsAndParser.parseStage1Observation(stage1Raw)
        val t1Dur = (clockMs() - t1Start).coerceAtLeast(0L)
        trace += AgentTraceStep(
            stepName = "① 端侧视觉特征提取",
            status = "完成",
            durationMs = t1Dur,
            detail = "${observation.category} | 清晰度=${observation.imageClarity} | 特征=${observation.visualFeatures.take(3).joinToString("、")}",
        )

        // Optional auxiliary OCR pass if sign text was noticed and OCR backend is ready.
        var auxiliaryOcr = observation.detectedText
        if (auxiliaryOcr.isBlank() &&
            observation.category.contains("铭牌") &&
            ocrBackend.isReady()
        ) {
            val tOcrStart = clockMs()
            auxiliaryOcr = runCatching { ocrBackend.recognizeText(imageBytes) }.getOrDefault("")
            trace += AgentTraceStep(
                stepName = "①b 铭牌 OCR 辅助提取",
                status = if (auxiliaryOcr.isNotBlank()) "已提取" else "无文字",
                durationMs = (clockMs() - tOcrStart).coerceAtLeast(0L),
                detail = auxiliaryOcr.take(60).ifBlank { "未提取到有效铭牌字符" },
            )
        }

        // Step 2: Offline local knowledge pack search.
        val t2Start = clockMs()
        val searchQuery = buildSearchQuery(observation, auxiliaryOcr, userNote)
        val candidates = knowledgeSearch.search(searchQuery, limit = 5)
        val t2Dur = (clockMs() - t2Start).coerceAtLeast(0L)
        trace += AgentTraceStep(
            stepName = "② 本地知识库召回",
            status = if (candidates.isNotEmpty()) "命中 ${candidates.size} 条" else "未命中",
            durationMs = t2Dur,
            detail = if (candidates.isNotEmpty()) {
                candidates.joinToString(" / ") { "${it.entry.name}(${"%.1f".format(it.score)})" }
            } else {
                "检索词：$searchQuery"
            },
        )

        // Restraint gate: if local KB has no meaningful token match (even if the 1B VLM emits default
        // confidence=0.75), or weak match combined with low VLM confidence, stop instead of hallucinating.
        val topScore = candidates.firstOrNull()?.score ?: 0.0
        if (candidates.isEmpty() || topScore < MIN_RECALL_SCORE ||
            (topScore < MIN_RECALL_SCORE * 1.5 && observation.confidence < 0.45)
        ) {
            trace += AgentTraceStep(
                stepName = "③ 边界克制判定",
                status = "拒答",
                durationMs = 0L,
                detail = "本地知识包未覆盖当前目标，保留原图待专家复核。",
            )
            val missing = checkMissingFields(null, locationLabel, hasGpsCoordinates)
            return FieldDecisionResult(
                mode = mode,
                verdict = DecisionVerdict.UNKNOWN_FOR_EXPERT,
                matchedEntry = null,
                candidates = candidates,
                observation = observation,
                ocrText = auxiliaryOcr,
                confidence = observation.confidence.coerceAtMost(0.4),
                reasoning = "本地知识包（${manifest?.title ?: "当前库"}）未检索到高匹配条目，为避免端侧小模型误判，已保留现场照片待专家复核。",
                recheckInstruction = "",
                anomalySummary = if (observation.anomalySigns != "无" && observation.anomalySigns.isNotBlank()) observation.anomalySigns else "",
                sopAction = "保留原图与点位特征，待联网后提交人工专家核验。",
                missingFields = missing,
                traceSteps = trace,
            )
        }

        // Step 3: Closed-book candidate comparison (reuses image KV cache when sliceCap matches Stage 1).
        val t3Start = clockMs()
        val stage2Prompt = AgentPromptsAndParser.buildStage2VerifyPrompt(observation, candidates, userNote)
        val stage2Raw = visionBackend.continueConversation(
            imageBytes = imageBytes,
            prompt = stage2Prompt,
            sliceCap = verifySliceCap.coerceIn(1, 9),
            reusePriorKv = verifySliceCap <= initialSliceCap,
            maxTokens = 512,
        )
        val parsed2 = AgentPromptsAndParser.parseStage2Decision(stage2Raw, candidates)
        val t3Dur = (clockMs() - t3Start).coerceAtLeast(0L)

        var matchedEntry = candidates.firstOrNull { it.entry.id == parsed2.matchedEntryId }?.entry
            ?: if (parsed2.verdict != DecisionVerdict.UNKNOWN_FOR_EXPERT) candidates.firstOrNull()?.entry else null

        var finalVerdict = parsed2.verdict
        var recheckInstruction = parsed2.recheckInstruction
        var reasoning = parsed2.reasoning

        // Deterministic engineering guardrails:
        // 0) Reject generic pest/pathology catch-all when observation showed no plant anomaly or subject is an unrelated wild animal/insect.
        if (matchedEntry?.id == "xl_plant_disease_leafspot") {
            val obsHealthy = AgentPromptsAndParser.isNoAnomalyPhrase(observation.anomalySigns)
            val isHealthyFaunaSubject = (observation.category.contains("昆虫") ||
                observation.category.contains("动物") ||
                observation.initialGuess.contains("昆虫") ||
                observation.initialGuess.contains("幼虫") ||
                observation.initialGuess.contains("蝶")) && obsHealthy
            val reasonSaysHealthy = reasoning.contains("无异常") || reasoning.contains("正常昆虫")
            if (((obsHealthy && isHealthyFaunaSubject) || reasonSaysHealthy || (obsHealthy && !reasoning.contains("枯萎") && !reasoning.contains("霉层") && !reasoning.contains("虫洞"))) &&
                userNote.isBlank()
            ) {
                finalVerdict = DecisionVerdict.UNKNOWN_FOR_EXPERT
                matchedEntry = null
                reasoning = "端侧未观测到植物叶片病斑或枯死异常，且本地知识包未收录该具体目标（${observation.initialGuess.ifBlank { observation.category }}），已克制拒答并交由专家复核。"
            }
        }
        // 1) Blurry/dark image cannot produce a hard CONFIRMED/ANOMALY_ALERT unless very strong.
        if ((observation.imageClarity == "BLURRY" || observation.imageClarity == "DARK" || observation.imageClarity == "OCCLUDED") &&
            (finalVerdict == DecisionVerdict.CONFIRMED || finalVerdict == DecisionVerdict.ANOMALY_ALERT) &&
            parsed2.confidence < 0.85
        ) {
            finalVerdict = DecisionVerdict.NEED_RECHECK
            recheckInstruction = buildString {
                append("画面清晰度判定为 ${observation.imageClarity}，建议调整光线/对焦后补拍。")
                matchedEntry?.recheckPrompt?.takeIf { it.isNotBlank() }?.let { append(" ").append(it) }
            }
            reasoning = "画质受限且置信度不足，已自动转为复查流程：$reasoning"
        }

        // 2) Low confidence confirmation triggers interactive recheck.
        if ((finalVerdict == DecisionVerdict.CONFIRMED || finalVerdict == DecisionVerdict.ANOMALY_ALERT) &&
            parsed2.confidence < MIN_CONFIDENCE_TO_CONFIRM &&
            matchedEntry != null
        ) {
            finalVerdict = DecisionVerdict.NEED_RECHECK
            if (recheckInstruction.isBlank()) {
                recheckInstruction = matchedEntry.recheckPrompt
            }
            reasoning = "置信度较低（${"%.2f".format(parsed2.confidence)}），需现场复查确认：$reasoning"
        }

        // 3) Matched entry with ANOMALY_ALERT SOP always elevates CONFIRMED to ANOMALY_ALERT.
        if (finalVerdict == DecisionVerdict.CONFIRMED && matchedEntry?.sopLevel == SopLevel.ANOMALY_ALERT) {
            finalVerdict = DecisionVerdict.ANOMALY_ALERT
        }

        if (finalVerdict == DecisionVerdict.NEED_RECHECK && recheckInstruction.isBlank()) {
            recheckInstruction = matchedEntry?.recheckPrompt ?: "请贴近拍摄关键局部鉴别特征后再次确认。"
        }

        if (finalVerdict == DecisionVerdict.UNKNOWN_FOR_EXPERT) {
            matchedEntry = null
        }

        trace += AgentTraceStep(
            stepName = "③ 闭卷对比与决策校验",
            status = LedgerExporter.verdictLabel(finalVerdict),
            durationMs = t3Dur,
            detail = matchedEntry?.let { "匹配：${it.name} (${"%.2f".format(parsed2.confidence)})" }
                ?: "未锁定本地库条目",
        )

        val missing = checkMissingFields(matchedEntry, locationLabel, hasGpsCoordinates)
        trace += AgentTraceStep(
            stepName = "④ 台账字段完整性检查",
            status = if (missing.isEmpty()) "齐全" else "缺 ${missing.size} 项",
            durationMs = 0L,
            detail = if (missing.isEmpty()) "点位、证据与处置建议均已完备" else "待补充：${missing.joinToString("、")}",
        )

        val sopAction = when (finalVerdict) {
            DecisionVerdict.UNKNOWN_FOR_EXPERT -> "保留原图与特征记录，标为待专家复核。"
            DecisionVerdict.NEED_RECHECK -> "请完成上方补拍或人工特征勾选后再写入台账。"
            else -> matchedEntry?.sopAction ?: "记录现场数据并入库台账。"
        }

        return FieldDecisionResult(
            mode = mode,
            verdict = finalVerdict,
            matchedEntry = matchedEntry,
            candidates = candidates,
            observation = observation,
            ocrText = auxiliaryOcr,
            confidence = parsed2.confidence,
            reasoning = reasoning,
            recheckInstruction = recheckInstruction,
            anomalySummary = parsed2.anomalySummary.ifBlank {
                if (finalVerdict == DecisionVerdict.ANOMALY_ALERT) matchedEntry?.sopAction.orEmpty() else ""
            },
            sopAction = sopAction,
            missingFields = missing,
            traceSteps = trace,
        )
    }

    suspend fun applyRecheck(
        previousResult: FieldDecisionResult,
        recheckImageBytes: ByteArray?,
        humanConfirmation: String,
        locationLabel: String,
        hasGpsCoordinates: Boolean,
        recheckSliceCap: Int = DEFAULT_RECHECK_SLICE_CAP,
    ): FieldDecisionResult {
        val trace = previousResult.traceSteps.toMutableList()
        val candidates = previousResult.candidates
        val tStart = clockMs()

        // If user supplied a new close-up photo and VLM backend is available, run Stage 2/3 with the new image.
        val parsed = if (recheckImageBytes != null && visionBackend.isReady() && candidates.isNotEmpty()) {
            val prompt = AgentPromptsAndParser.buildRecheckVerifyPrompt(
                initialObs = previousResult.observation,
                candidates = candidates,
                humanConfirmation = humanConfirmation,
                hasNewPhoto = true,
            )
            val raw = visionBackend.inferWithImage(
                imageBytes = recheckImageBytes,
                prompt = prompt,
                sliceCap = recheckSliceCap.coerceIn(1, 9),
                maxTokens = 420,
            )
            AgentPromptsAndParser.parseStage2Decision(raw, candidates)
        } else {
            // Deterministic human-in-the-loop resolution from explicit confirm choice.
            resolveFromHumanConfirmation(previousResult, humanConfirmation)
        }

        var matchedEntry = candidates.firstOrNull { it.entry.id == parsed.matchedEntryId }?.entry
            ?: previousResult.matchedEntry
            ?: if (parsed.verdict != DecisionVerdict.UNKNOWN_FOR_EXPERT) candidates.firstOrNull()?.entry else null

        var finalVerdict = parsed.verdict
        if (finalVerdict == DecisionVerdict.CONFIRMED && matchedEntry?.sopLevel == SopLevel.ANOMALY_ALERT) {
            finalVerdict = DecisionVerdict.ANOMALY_ALERT
        }
        if (finalVerdict == DecisionVerdict.UNKNOWN_FOR_EXPERT) {
            matchedEntry = null
        }

        trace += AgentTraceStep(
            stepName = "⑤ 复查闭环终判",
            status = LedgerExporter.verdictLabel(finalVerdict),
            durationMs = (clockMs() - tStart).coerceAtLeast(0L),
            detail = buildString {
                if (recheckImageBytes != null) append("已结合补拍特写")
                if (humanConfirmation.isNotBlank()) {
                    if (isNotEmpty()) append(" + ")
                    append("人工确认「${humanConfirmation.take(28)}」")
                }
            }.ifBlank { "复核完成" },
        )

        val missing = checkMissingFields(matchedEntry, locationLabel, hasGpsCoordinates)
        val sopAction = when (finalVerdict) {
            DecisionVerdict.UNKNOWN_FOR_EXPERT -> "人工与端侧均无法确认，保留原图与复拍图待专家复核。"
            DecisionVerdict.NEED_RECHECK -> "信息仍不足，请补充清晰照片或手动备注。"
            else -> matchedEntry?.sopAction ?: "已核验入库。"
        }

        return previousResult.copy(
            verdict = finalVerdict,
            matchedEntry = matchedEntry,
            confidence = parsed.confidence,
            reasoning = parsed.reasoning,
            recheckInstruction = parsed.recheckInstruction,
            anomalySummary = parsed.anomalySummary.ifBlank {
                if (finalVerdict == DecisionVerdict.ANOMALY_ALERT) matchedEntry?.sopAction.orEmpty() else ""
            },
            sopAction = sopAction,
            missingFields = missing,
            traceSteps = trace,
            humanConfirmation = humanConfirmation,
        )
    }

    private suspend fun runSignOcrPipeline(
        imageBytes: ByteArray,
        locationLabel: String,
        hasGpsCoordinates: Boolean,
        sliceCap: Int,
        trace: MutableList<AgentTraceStep>,
    ): FieldDecisionResult {
        val t1 = clockMs()
        val ocrText = when {
            ocrBackend.isReady() -> ocrBackend.recognizeText(imageBytes)
            visionBackend.isReady() -> visionBackend.inferWithImage(
                imageBytes = imageBytes,
                prompt = "请完整逐字提取画面中铭牌、号牌或手写记录卡上的所有文字、拉丁学名与编号。",
                sliceCap = sliceCap.coerceIn(1, 9),
                maxTokens = 384,
            )
            else -> ""
        }.trim()

        trace += AgentTraceStep(
            stepName = "① 铭牌/记录卡 OCR 识别",
            status = if (ocrText.isNotBlank()) "提取 ${ocrText.length} 字" else "未识别到文字",
            durationMs = (clockMs() - t1).coerceAtLeast(0L),
            detail = ocrText.replace('\n', ' ').take(80).ifBlank { "画面模糊或文字过小" },
        )

        if (ocrText.isBlank()) {
            return FieldDecisionResult(
                mode = InspectionMode.SIGN_OCR,
                verdict = DecisionVerdict.NEED_RECHECK,
                matchedEntry = null,
                candidates = emptyList(),
                observation = null,
                ocrText = "",
                confidence = 0.0,
                reasoning = "未从画面中提取到清晰的铭牌或采样编号文字。",
                recheckInstruction = "请靠近正面平拍铭牌/记录卡，避开反光与树叶遮挡后补拍。",
                anomalySummary = "",
                sopAction = "请补拍清晰铭牌照或手工输入编号。",
                missingFields = checkMissingFields(null, locationLabel, hasGpsCoordinates) + "铭牌/样本文字",
                traceSteps = trace,
            )
        }

        val t2 = clockMs()
        val candidates = knowledgeSearch.search(ocrText, limit = 3)
        val top = candidates.firstOrNull()
        val matched = if (top != null && top.score >= 1.5) top.entry else null

        trace += AgentTraceStep(
            stepName = "② 本地名录匹配核验",
            status = if (matched != null) "匹配 ${matched.name}" else "通用铭牌归档",
            durationMs = (clockMs() - t2).coerceAtLeast(0L),
            detail = matched?.let { "${it.name} (${it.scientificName})" } ?: "按原始 OCR 记录归档",
        )

        val missing = checkMissingFields(matched, locationLabel, hasGpsCoordinates)
        val verdict = if (matched?.sopLevel == SopLevel.ANOMALY_ALERT) {
            DecisionVerdict.ANOMALY_ALERT
        } else {
            DecisionVerdict.CONFIRMED
        }

        return FieldDecisionResult(
            mode = InspectionMode.SIGN_OCR,
            verdict = verdict,
            matchedEntry = matched,
            candidates = candidates,
            observation = null,
            ocrText = ocrText,
            confidence = if (matched != null) 0.9 else 0.78,
            reasoning = matched?.let { "OCR 文本命中本地知识包条目【${it.name}】。" }
                ?: "已通过本地 OCR 提取牌面/卡片文本，可直接归档台账。",
            recheckInstruction = "",
            anomalySummary = "",
            sopAction = matched?.sopAction ?: "已提取铭牌/编号信息并可导出外业台账。",
            missingFields = missing,
            traceSteps = trace,
        )
    }

    private fun resolveFromHumanConfirmation(
        previous: FieldDecisionResult,
        humanConfirmation: String,
    ): AgentPromptsAndParser.ParsedStage2 {
        val text = humanConfirmation.trim()
        if (text.contains("无法") || text.contains("不确定") || text.contains("都不是")) {
            return AgentPromptsAndParser.ParsedStage2(
                verdict = DecisionVerdict.UNKNOWN_FOR_EXPERT,
                matchedEntryId = "",
                confidence = 0.35,
                reasoning = "巡检员人工现场反馈仍无法确认（$text），标记为待专家复核。",
                recheckInstruction = "",
                anomalySummary = "",
            )
        }

        val candidates = previous.candidates
        // Match against candidate confirmChoices or distinguishing keywords.
        var bestCand = candidates.firstOrNull { cand ->
            cand.entry.confirmChoices.firstOrNull() == text ||
                (text.isNotBlank() && cand.entry.name.isNotBlank() && text.contains(cand.entry.name))
        }
        if (bestCand == null && text.isNotBlank()) {
            // Check explicit distinguish hints in choices across candidates.
            val hitByChoice = candidates.firstOrNull { cand ->
                cand.entry.confirmChoices.firstOrNull()?.let { primaryChoice ->
                    primaryChoice == text || text.contains(primaryChoice.take(6))
                } == true
            }
            bestCand = hitByChoice
                ?: candidates.firstOrNull { cand ->
                    cand.entry.confirmChoices.any { it == text } && !text.contains("应为")
                }
        }
        // Handle negative disambiguation choice like "应为凤眼莲" or "应为梭鱼草".
        val crossMatch = candidates.firstOrNull { cand ->
            text.contains("应为") && text.contains(cand.entry.name.substringBefore("（"))
        } ?: knowledgeSearch.search(text, limit = 1).firstOrNull()?.takeIf { it.score >= 2.0 }

        val resolved = crossMatch ?: bestCand ?: candidates.firstOrNull()
        if (resolved == null) {
            return AgentPromptsAndParser.ParsedStage2(
                verdict = DecisionVerdict.UNKNOWN_FOR_EXPERT,
                matchedEntryId = "",
                confidence = 0.4,
                reasoning = "人工补充「$text」，但本地库无匹配条目。",
                recheckInstruction = "",
                anomalySummary = "",
            )
        }

        val verdict = if (resolved.entry.sopLevel == SopLevel.ANOMALY_ALERT) {
            DecisionVerdict.ANOMALY_ALERT
        } else {
            DecisionVerdict.CONFIRMED
        }
        return AgentPromptsAndParser.ParsedStage2(
            verdict = verdict,
            matchedEntryId = resolved.entry.id,
            confidence = 0.92,
            reasoning = "结合现场人工核验「$text」与知识库鉴别要点，确认为【${resolved.entry.name}】。",
            recheckInstruction = "",
            anomalySummary = if (verdict == DecisionVerdict.ANOMALY_ALERT) resolved.entry.sopAction else "",
        )
    }

    internal fun buildSearchQuery(
        obs: ObservationStep1,
        ocrText: String,
        userNote: String,
    ): String {
        val anomalyPart = obs.anomalySigns.takeUnless {
            AgentPromptsAndParser.isNoAnomalyPhrase(it)
        }.orEmpty()
        return listOf(
            obs.initialGuess,
            obs.category,
            obs.visualFeatures.joinToString(" "),
            obs.habitat,
            anomalyPart,
            ocrText,
            userNote,
        ).filter { it.isNotBlank() }.joinToString(" ")
    }

    internal fun checkMissingFields(
        entry: KnowledgeEntry?,
        locationLabel: String,
        hasGpsCoordinates: Boolean,
    ): List<String> {
        val missing = mutableListOf<String>()
        val req = entry?.requiredFields ?: listOf("location_label", "evidence_photo")
        if ("location_label" in req && locationLabel.isBlank() && !hasGpsCoordinates) {
            missing += "点位名称或GPS坐标"
        }
        return missing
    }
}
