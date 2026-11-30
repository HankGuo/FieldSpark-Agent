package com.example.minicpm_v_demo

import com.example.minicpm_v_demo.field.AgentPromptsAndParser
import com.example.minicpm_v_demo.field.ChineseTokenizer
import com.example.minicpm_v_demo.field.DecisionVerdict
import com.example.minicpm_v_demo.field.FieldAgentOrchestrator
import com.example.minicpm_v_demo.field.InspectionMode
import com.example.minicpm_v_demo.field.KnowledgeEntry
import com.example.minicpm_v_demo.field.KnowledgePackManifest
import com.example.minicpm_v_demo.field.KnowledgeSearchEngine
import com.example.minicpm_v_demo.field.LedgerExporter
import com.example.minicpm_v_demo.field.OcrInferenceBackend
import com.example.minicpm_v_demo.field.PatrolLedgerRecord
import com.example.minicpm_v_demo.field.RetrievedCandidate
import com.example.minicpm_v_demo.field.SopLevel
import com.example.minicpm_v_demo.field.VisionInferenceBackend
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldSparkUnitTests {

    private val sampleManifest = KnowledgePackManifest(
        packId = "xinglong_lake_wetland_v1",
        title = "成都兴隆湖湿地生态巡检包",
        domain = "生态巡护",
        region = "兴隆湖",
        version = "1.0.0",
        createdAt = "2026-11-29T00:00:00Z",
        schemaVersion = "1.0",
        entryCount = 2,
        dbSha256 = "",
    )

    private val pickerelweed = KnowledgeEntry(
        id = "xl_pontederia_cordata",
        name = "梭鱼草",
        scientificName = "Pontederia cordata",
        category = "挺水植物",
        keywords = "紫蓝色穗状花序 心形叶 无膨大",
        visualCues = "直立挺水，叶柄细长无膨大，蓝紫色穗状花序",
        habitat = "兴隆湖浅水岸线",
        distinguishRules = "与凤眼莲区分：梭鱼草叶柄细长无膨大浮囊",
        recheckPrompt = "请靠近拍摄水面交界处的叶柄基部，确认是否膨大成葫芦状浮囊。",
        confirmChoices = listOf("叶柄细长直立扎根水底、无葫芦状气囊", "叶柄基部膨大成海绵浮囊且漂浮水面"),
        sopLevel = SopLevel.ROUTINE,
        sopAction = "常规记录台账",
        requiredFields = listOf("location_label", "evidence_photo"),
        thumbRelPath = "thumbs/xl_pontederia_cordata.png",
    )

    private val waterHyacinth = KnowledgeEntry(
        id = "xl_eichhornia_crassipes",
        name = "凤眼莲（水葫芦）",
        scientificName = "Pontederia crassipes",
        category = "入侵物种",
        keywords = "水葫芦 漂浮 叶柄膨大浮囊 入侵",
        visualCues = "全株漂浮水面，叶柄基部明显膨大呈葫芦状海绵气囊",
        habitat = "静水湖湾",
        distinguishRules = "与梭鱼草区分：叶柄有明显葫芦状膨大浮囊",
        recheckPrompt = "请补拍叶柄基部膨大浮囊特写。",
        confirmChoices = listOf("叶柄基部明显膨大呈葫芦状浮囊、全株漂浮", "根扎水底且叶柄细长无气囊（应为梭鱼草）"),
        sopLevel = SopLevel.ANOMALY_ALERT,
        sopAction = "立即标红入侵预警并安排打捞",
        requiredFields = listOf("location_label", "evidence_photo"),
        thumbRelPath = "thumbs/xl_eichhornia_crassipes.png",
    )

    private val fakeKnowledge = object : KnowledgeSearchEngine {
        private val entries = listOf(pickerelweed, waterHyacinth)
        override fun currentManifest(): KnowledgePackManifest = sampleManifest
        override fun findById(entryId: String): KnowledgeEntry? = entries.find { it.id == entryId }
        override fun search(query: String, limit: Int): List<RetrievedCandidate> {
            val qTokens = ChineseTokenizer.tokenize(query).toSet()
            return entries.mapNotNull { entry ->
                val text = "${entry.name} ${entry.keywords} ${entry.visualCues} ${entry.habitat}"
                val eTokens = ChineseTokenizer.tokenize(text).toSet()
                val hits = qTokens.intersect(eTokens)
                if (hits.isEmpty()) null else RetrievedCandidate(entry, hits.size * 1.8, hits.toList())
            }.sortedByDescending { it.score }.take(limit)
        }
    }

    @Test
    fun modelInfo_registersV47_1B_andVersionMapping() {
        val v47 = ModelInfo.AVAILABLE_MODELS.find { it.id == "minicpm-v-4_7-1b" }
        assertNotNull(v47)
        assertEquals("MiniCPM-V-4_7-1B-Q4_K_M.gguf", v47!!.ggufFileName)
        assertEquals("mmproj-model-f16.gguf", v47.mmprojFileName)
        assertEquals(false, v47.supportsThinking)
        assertEquals(472, LlamaEngine.inferMinicpmvVersion(v47))

        val v47Lite = ModelInfo.AVAILABLE_MODELS.find { it.id == "minicpm-v-4_7-1b-4x" }
        assertNotNull(v47Lite)
        assertEquals("mmproj-model-f16-4x.gguf", v47Lite!!.mmprojFileName)
        assertEquals(472, LlamaEngine.inferMinicpmvVersion(v47Lite))

        val ocr = ModelInfo.AVAILABLE_MODELS.first { it.id == "minicpm-ocr-1.0" }
        assertEquals(471, LlamaEngine.inferMinicpmvVersion(ocr))

        val v46 = ModelInfo.AVAILABLE_MODELS.first { it.id == "minicpm-v-4_6-instruct" }
        assertEquals(46, LlamaEngine.inferMinicpmvVersion(v46))
    }

    @Test
    fun chineseTokenizer_generatesExpectedBigramsAndAscii() {
        val tokens = ChineseTokenizer.tokenize("兴隆湖 水葫芦 Pontederia 叶柄膨大")
        assertTrue(tokens.contains("兴隆"))
        assertTrue(tokens.contains("隆湖"))
        assertTrue(tokens.contains("兴隆湖"))
        assertTrue(tokens.contains("水葫"))
        assertTrue(tokens.contains("pontederia"))
        assertTrue(tokens.contains("膨大"))
    }

    @Test
    fun parser_handlesThinkingBlockMarkdownFencesAndTrailingCommas() {
        val raw = """
            <think>先观察花序与叶片...</think>
            ```json
            {
              "category": "挺水植物",
              "visual_features": ["蓝紫色穗状花序", "心形叶"],
              "habitat": "浅水岸线",
              "detected_text": "",
              "anomaly_signs": "无",
              "image_clarity": "clear",
              "confidence": 0.88,
              "initial_guess": "梭鱼草",
            }
            ```
        """.trimIndent()
        val obs = AgentPromptsAndParser.parseStage1Observation(raw)
        assertEquals("挺水植物", obs.category)
        assertEquals(listOf("蓝紫色穗状花序", "心形叶"), obs.visualFeatures)
        assertEquals("CLEAR", obs.imageClarity)
        assertEquals(0.88, obs.confidence, 0.001)
    }

    @Test
    fun parser_fallsBackGracefullyOnUnstructuredProse() {
        val obs = AgentPromptsAndParser.parseStage1Observation("画面有些模糊，疑似水边植物，初步判断：梭鱼草")
        assertEquals("BLURRY", obs.imageClarity)
        assertEquals("梭鱼草", obs.initialGuess)
    }

    @Test
    fun orchestrator_elevatesAnomalyAndDetectsMissingLocation() = runTest {
        val vision = object : VisionInferenceBackend {
            override val backendLabel = "Test-VLM"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = if (prompt.contains("闭卷核对")) {
                """
                {
                  "decision": "CONFIRMED",
                  "matched_entry_id": "xl_eichhornia_crassipes",
                  "confidence": 0.91,
                  "reasoning": "叶柄基部明显膨大成葫芦状浮囊且全株漂浮水面。",
                  "recheck_instruction": "",
                  "anomaly_summary": "水葫芦漂浮扩散风险"
                }
                """.trimIndent()
            } else {
                """
                {
                  "category": "入侵物种",
                  "visual_features": ["漂浮水面", "叶柄膨大浮囊"],
                  "habitat": "静水湖湾",
                  "detected_text": "",
                  "anomaly_signs": "成片漂浮入侵",
                  "image_clarity": "CLEAR",
                  "confidence": 0.85,
                  "initial_guess": "凤眼莲"
                }
                """.trimIndent()
            }
        }
        val ocr = object : OcrInferenceBackend {
            override fun isReady() = false
            override suspend fun recognizeText(imageBytes: ByteArray) = ""
        }
        val orch = FieldAgentOrchestrator(vision, ocr, fakeKnowledge)
        val res = orch.inspect(
            imageBytes = byteArrayOf(1, 2, 3),
            mode = InspectionMode.AUTO_INSPECT,
            locationLabel = "",
            hasGpsCoordinates = false,
        )
        assertEquals(DecisionVerdict.ANOMALY_ALERT, res.verdict)
        assertEquals("xl_eichhornia_crassipes", res.matchedEntry?.id)
        assertTrue(res.missingFields.contains("点位名称或GPS坐标"))
        assertEquals(4, res.traceSteps.size)
    }

    @Test
    fun orchestrator_downgradesBlurryAndResolvesViaHumanRecheck() = runTest {
        val vision = object : VisionInferenceBackend {
            override val backendLabel = "Test-VLM"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = if (prompt.contains("闭卷核对")) {
                """
                {
                  "decision": "CONFIRMED",
                  "matched_entry_id": "xl_pontederia_cordata",
                  "confidence": 0.65,
                  "reasoning": "远景可见紫蓝花序",
                  "recheck_instruction": "",
                  "anomaly_summary": ""
                }
                """.trimIndent()
            } else {
                """
                {
                  "category": "挺水植物",
                  "visual_features": ["蓝紫色穗状花序", "心形叶"],
                  "habitat": "兴隆湖浅水岸线",
                  "detected_text": "",
                  "anomaly_signs": "无",
                  "image_clarity": "BLURRY",
                  "confidence": 0.62,
                  "initial_guess": "梭鱼草"
                }
                """.trimIndent()
            }
        }
        val ocr = object : OcrInferenceBackend {
            override fun isReady() = false
            override suspend fun recognizeText(imageBytes: ByteArray) = ""
        }
        val orch = FieldAgentOrchestrator(vision, ocr, fakeKnowledge)
        val first = orch.inspect(
            imageBytes = byteArrayOf(9, 9),
            mode = InspectionMode.AUTO_INSPECT,
            locationLabel = "兴隆湖东岸02",
            hasGpsCoordinates = true,
        )
        assertEquals(DecisionVerdict.NEED_RECHECK, first.verdict)
        assertTrue(first.recheckInstruction.contains("BLURRY"))

        val second = orch.applyRecheck(
            previousResult = first,
            recheckImageBytes = null,
            humanConfirmation = "叶柄细长直立扎根水底、无葫芦状气囊",
            locationLabel = "兴隆湖东岸02",
            hasGpsCoordinates = true,
        )
        assertEquals(DecisionVerdict.CONFIRMED, second.verdict)
        assertEquals("xl_pontederia_cordata", second.matchedEntry?.id)
        assertTrue(second.missingFields.isEmpty())
    }

    @Test
    fun orchestrator_refrainsFromGuessingOnUnknownObject() = runTest {
        val vision = object : VisionInferenceBackend {
            override val backendLabel = "Test-VLM"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = """
                {
                  "category": "其他",
                  "visual_features": ["黑色金属长椅"],
                  "habitat": "步道边",
                  "detected_text": "",
                  "anomaly_signs": "无",
                  "image_clarity": "CLEAR",
                  "confidence": 0.35,
                  "initial_guess": "未知设施"
                }
            """.trimIndent()
        }
        val ocr = object : OcrInferenceBackend {
            override fun isReady() = false
            override suspend fun recognizeText(imageBytes: ByteArray) = ""
        }
        val orch = FieldAgentOrchestrator(vision, ocr, fakeKnowledge)
        val res = orch.inspect(byteArrayOf(1), InspectionMode.AUTO_INSPECT, "步道01", true)
        assertEquals(DecisionVerdict.UNKNOWN_FOR_EXPERT, res.verdict)
        assertNull(res.matchedEntry)
    }

    @Test
    fun orchestrator_blocksFalsePathologyAlertAndReusesPriorKv() = runTest {
        val pathologyEntry = KnowledgeEntry(
            id = "xl_plant_disease_leafspot",
            name = "植物叶片病斑/虫害/枯萎异常",
            scientificName = "Pathology / Pest Anomaly",
            category = "病虫害与长势异常",
            keywords = "病斑 虫洞 枯萎",
            visualCues = "叶片出现坏死斑点或虫洞",
            habitat = "草地",
            distinguishRules = "与正常健康生物区分",
            recheckPrompt = "拍病斑微距",
            confirmChoices = listOf("有病斑"),
            sopLevel = SopLevel.ANOMALY_ALERT,
            sopAction = "推送植保处置",
            requiredFields = listOf("location_label", "evidence_photo"),
            thumbRelPath = "thumbs/p.png",
        )
        val kb = object : KnowledgeSearchEngine {
            override fun currentManifest(): KnowledgePackManifest = sampleManifest
            override fun findById(entryId: String): KnowledgeEntry? =
                if (entryId == pathologyEntry.id) pathologyEntry else null
            override fun search(query: String, limit: Int): List<RetrievedCandidate> =
                listOf(RetrievedCandidate(pathologyEntry, 2.6, listOf("昆虫")))
        }
        var reusedFlagObserved = false
        val vision = object : VisionInferenceBackend {
            override val backendLabel = "Test-VLM"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = """
                {
                  "category": "昆虫/幼虫",
                  "visual_features": ["黄黑条纹幼虫", "草丛中"],
                  "habitat": "湿地草丛",
                  "detected_text": "",
                  "anomaly_signs": "无异常，为正常昆虫形态",
                  "image_clarity": "CLEAR",
                  "confidence": 0.75,
                  "initial_guess": "昆虫幼虫"
                }
            """.trimIndent()

            override suspend fun continueConversation(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                reusePriorKv: Boolean,
                maxTokens: Int,
            ): String {
                reusedFlagObserved = reusePriorKv
                return """
                    {
                      "decision": "CONFIRMED",
                      "matched_entry_id": "xl_plant_disease_leafspot",
                      "confidence": 0.70,
                      "reasoning": "匹配病虫害条目，无异常。"
                    }
                """.trimIndent()
            }
        }
        val ocr = object : OcrInferenceBackend {
            override fun isReady() = false
            override suspend fun recognizeText(imageBytes: ByteArray) = ""
        }
        val orch = FieldAgentOrchestrator(vision, ocr, kb)
        val res = orch.inspect(byteArrayOf(9), InspectionMode.AUTO_INSPECT, "东岸草丛", true, initialSliceCap = 2, verifySliceCap = 2)
        assertTrue("Stage 2 must request KV cache reuse when sliceCap matches Stage 1", reusedFlagObserved)
        assertEquals(DecisionVerdict.UNKNOWN_FOR_EXPERT, res.verdict)
        assertNull(res.matchedEntry)
    }

    @Test
    fun orchestrator_signOcrMatchesKnowledgeEntryAndFlagsBlankOcr() = runTest {
        val vision = object : VisionInferenceBackend {
            override val backendLabel = "Test-VLM"
            override fun isReady() = false
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ) = ""
        }
        var ocrOutput = "梭鱼草\nPontederia cordata\n编号: XL-07"
        val ocr = object : OcrInferenceBackend {
            override fun isReady() = true
            override suspend fun recognizeText(imageBytes: ByteArray) = ocrOutput
        }
        val orch = FieldAgentOrchestrator(vision, ocr, fakeKnowledge)

        val okRes = orch.inspect(byteArrayOf(7), InspectionMode.SIGN_OCR, "科普牌07", true)
        assertEquals(DecisionVerdict.CONFIRMED, okRes.verdict)
        assertEquals("xl_pontederia_cordata", okRes.matchedEntry?.id)

        ocrOutput = "   "
        val emptyRes = orch.inspect(byteArrayOf(7), InspectionMode.SIGN_OCR, "", false)
        assertEquals(DecisionVerdict.NEED_RECHECK, emptyRes.verdict)
        assertTrue(emptyRes.missingFields.contains("铭牌/样本文字"))
    }

    @Test
    fun ledgerExporter_outputsBomCsvAndMarkdownReport() {
        val records = listOf(
            PatrolLedgerRecord(
                id = 1L,
                createdAtIso = "2026-11-29 14:20:00",
                packId = "xinglong_lake_wetland_v1",
                packTitle = "兴隆湖湿地包",
                mode = InspectionMode.AUTO_INSPECT,
                verdict = DecisionVerdict.ANOMALY_ALERT,
                entryId = "xl_eichhornia_crassipes",
                targetName = "凤眼莲（水葫芦）",
                scientificName = "Pontederia crassipes",
                category = "入侵物种",
                confidence = 0.92,
                locationLabel = "兴隆湖东岸湾01",
                latitude = 30.402123,
                longitude = 104.072456,
                altitude = 464.0,
                sopLevel = SopLevel.ANOMALY_ALERT,
                sopAction = "人工打捞, 并标记\"高风险\"",
                reasoning = "叶柄膨大",
                ocrText = "",
                humanConfirmation = "确认漂浮",
                primaryPhotoPath = "/tmp/p1.jpg",
                recheckPhotoPath = "/tmp/r1.jpg",
                offlineMode = true,
            )
        )
        val csv = LedgerExporter.toCsv(records)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"人工打捞, 并标记\"\"高风险\"\"\""))
        assertTrue(csv.contains("30.402123"))

        val md = LedgerExporter.toMarkdown(records, "兴隆湖湿地包")
        assertTrue(md.contains("异常预警：**1** 条"))
        assertTrue(md.contains("凤眼莲（水葫芦）"))
    }
}
