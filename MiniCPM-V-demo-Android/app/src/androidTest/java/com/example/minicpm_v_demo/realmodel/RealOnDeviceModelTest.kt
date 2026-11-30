package com.example.minicpm_v_demo.realmodel

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.minicpm_v_demo.CpuFeatures
import com.example.minicpm_v_demo.LlamaEngine
import com.example.minicpm_v_demo.LlamaState
import com.example.minicpm_v_demo.field.DecisionVerdict
import com.example.minicpm_v_demo.field.FieldAgentOrchestrator
import com.example.minicpm_v_demo.field.FieldAgentServiceLocator
import com.example.minicpm_v_demo.field.FpackInstaller
import com.example.minicpm_v_demo.field.InspectionMode
import com.example.minicpm_v_demo.field.LlamaVisionBackend
import com.example.minicpm_v_demo.field.OcrEngineBackend
import com.example.minicpm_v_demo.field.PatrolLedgerRecord
import com.example.minicpm_v_demo.field.PatrolLedgerStore
import com.example.minicpm_v_demo.field.SopLevel
import com.example.minicpm_v_demo.field.SqliteKnowledgeRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Unmocked on-device instrumentation test running REAL MiniCPM-V-4.7-1B (Q4_K_M)
 * GGUF weights + llama.cpp-omni JNI + real SQLite .fpack against real photographs
 * on arm64-v8a Android runtime.
 *
 * Precondition: push MiniCPM-V-4_7-1B-Q4_K_M.gguf, mmproj-model-f16.gguf and the
 * real test JPEGs to externalFilesDir/real_e2e/ before running.
 */
@RunWith(AndroidJUnit4::class)
class RealOnDeviceModelTest {

    companion object {
        private const val TAG = "RealOnDeviceE2E"
    }

    private lateinit var realDir: File
    private lateinit var engine: LlamaEngine

    @Before
    fun setUp() = runBlocking {
        FieldAgentServiceLocator.resetOverrides()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val internalDir = File(ctx.filesDir, "real_e2e")
        val externalDir = File(ctx.getExternalFilesDir(null), "real_e2e")
        realDir = if (File(internalDir, "MiniCPM-V-4_7-1B-Q4_K_M.gguf").isFile) internalDir else externalDir
        val modelFile = File(realDir, "MiniCPM-V-4_7-1B-Q4_K_M.gguf")
        val mmprojFile = File(realDir, "mmproj-model-f16.gguf")
        require(modelFile.isFile && mmprojFile.isFile) {
            "Missing real GGUF weights under ${realDir.absolutePath}. Push MiniCPM-V-4_7-1B-Q4_K_M.gguf and mmproj-model-f16.gguf first."
        }

        LlamaEngine.setSelectedModel(ctx, "minicpm-v-4_7-1b")
        engine = LlamaEngine.getInstance(ctx)
        val settled = engine.state.first {
            it is LlamaState.Initialized || it is LlamaState.ModelReady || it is LlamaState.Error
        }
        if (settled is LlamaState.Error) throw settled.exception
        if (settled !is LlamaState.ModelReady) {
            val sliceCap = if (CpuFeatures.hasDotprod) 2 else 1
            Log.i(TAG, "Loading REAL MiniCPM-V-4.7-1B GGUF (${modelFile.length()} bytes) + mmproj (${mmprojFile.length()} bytes), sliceCap=$sliceCap, nUbatch=512...")
            engine.loadModel(
                pathToModel = modelFile.absolutePath,
                pathToMmproj = mmprojFile.absolutePath,
                imageMaxSliceNums = sliceCap,
                temperature = 0.15f,
                topK = 20,
                topP = 0.9f,
                nUbatch = 512,
            )
            Log.i(TAG, "REAL MiniCPM-V-4.7-1B loaded! vision=${engine.isVisionSupported}")
        }
        assertTrue("Vision projector must be loaded", engine.isVisionSupported)
    }

    @After
    fun tearDown() {
        FieldAgentServiceLocator.resetOverrides()
    }

    @Test
    fun realModel_inspectsWetlandPhotosSignplateAndOodRestraint() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        FpackInstaller.ensureBuiltInPacksInstalled(ctx)
        val packs = FpackInstaller.listInstalledPacks(ctx)
        val wetPack = packs.first { it.manifest.packId == "xinglong_lake_wetland_v1" }
        FpackInstaller.setActivePackId(ctx, wetPack.manifest.packId)

        val repo = SqliteKnowledgeRepository(wetPack)
        val visionBackend = LlamaVisionBackend(ctx, engine)
        val ocrBackend = OcrEngineBackend(ctx, engine)
        val orchestrator = FieldAgentOrchestrator(visionBackend, ocrBackend, repo)
        assertTrue("Real LlamaVisionBackend must be ready", visionBackend.isReady())
        val sliceCap = if (CpuFeatures.hasDotprod) 2 else 1

        // 1. Real Eichhornia crassipes (凤眼莲 / 水葫芦) field photograph
        val hyacinthBytes = File(realDir, "hyacinth_real.jpg").readBytes()
        val hyacinthRes = orchestrator.inspect(
            imageBytes = hyacinthBytes,
            mode = InspectionMode.AUTO_INSPECT,
            locationLabel = "兴隆湖东岸栈道03",
            hasGpsCoordinates = false,
            initialSliceCap = sliceCap,
            verifySliceCap = sliceCap,
        )
        Log.i(TAG, "[CASE 1 Hyacinth] obs=${hyacinthRes.observation?.rawResponse}")
        Log.i(TAG, "[CASE 1 Hyacinth] candidates=${hyacinthRes.candidates.map { "${it.entry.id}:${"%.2f".format(it.score)}" }}")
        Log.i(TAG, "[CASE 1 Hyacinth] verdict=${hyacinthRes.verdict} matched=${hyacinthRes.matchedEntry?.id} conf=${hyacinthRes.confidence} reason=${hyacinthRes.reasoning}")

        assertFalse("Stage 1 features must be non-empty", hyacinthRes.observation?.visualFeatures.isNullOrEmpty())
        assertTrue(
            "Real VLM + SQLite should recall xl_eichhornia_crassipes among top candidates: ${hyacinthRes.candidates.map { it.entry.id }}",
            hyacinthRes.candidates.any { it.entry.id == "xl_eichhornia_crassipes" },
        )
        assertTrue(
            "Water hyacinth photo should result in ANOMALY_ALERT or NEED_RECHECK (never ignore invasive risk completely), got ${hyacinthRes.verdict}",
            hyacinthRes.verdict == DecisionVerdict.ANOMALY_ALERT || hyacinthRes.verdict == DecisionVerdict.NEED_RECHECK,
        )

        // Exercise real human-in-the-loop completion + real ledger persistence
        val finalHyacinth = if (hyacinthRes.verdict == DecisionVerdict.NEED_RECHECK) {
            orchestrator.applyRecheck(
                previousResult = hyacinthRes,
                recheckImageBytes = null,
                humanConfirmation = "叶柄基部明显膨大呈葫芦状浮囊、全株漂浮",
                locationLabel = "兴隆湖东岸栈道03",
                hasGpsCoordinates = false,
            )
        } else {
            hyacinthRes
        }
        Log.i(TAG, "[CASE 1 Final] verdict=${finalHyacinth.verdict} matched=${finalHyacinth.matchedEntry?.id}")

        // 2. Real Metasequoia lakeside photograph (兴隆湖红叶水杉)
        val metasequoiaBytes = File(realDir, "metasequoia_real.jpg").readBytes()
        val metaRes = orchestrator.inspect(
            imageBytes = metasequoiaBytes,
            mode = InspectionMode.AUTO_INSPECT,
            locationLabel = "兴隆湖保育林带08",
            hasGpsCoordinates = false,
            initialSliceCap = sliceCap,
            verifySliceCap = sliceCap,
        )
        Log.i(TAG, "[CASE 2 Metasequoia] obs=${metaRes.observation?.rawResponse}")
        Log.i(TAG, "[CASE 2 Metasequoia] candidates=${metaRes.candidates.map { "${it.entry.id}:${"%.2f".format(it.score)}" }}")
        Log.i(TAG, "[CASE 2 Metasequoia] verdict=${metaRes.verdict} matched=${metaRes.matchedEntry?.id} reason=${metaRes.reasoning}")
        assertTrue(
            "Metasequoia lakeside photo must recall xl_metasequoia in candidates: ${metaRes.candidates.map { it.entry.id }}",
            metaRes.candidates.any { it.entry.id == "xl_metasequoia" },
        )
        assertTrue(
            "Metasequoia lakeside photo should match xl_metasequoia (CONFIRMED or NEED_RECHECK), got ${metaRes.verdict}/${metaRes.matchedEntry?.id}",
            metaRes.matchedEntry?.id == "xl_metasequoia" &&
                (metaRes.verdict == DecisionVerdict.CONFIRMED || metaRes.verdict == DecisionVerdict.NEED_RECHECK),
        )

        // 3. Botanical signplate SIGN_OCR mode via REAL MiniCPM-V-4.7-1B VLM fallback
        val signBytes = File(realDir, "signplate_metasequoia.jpg").readBytes()
        val signRes = orchestrator.inspect(
            imageBytes = signBytes,
            mode = InspectionMode.SIGN_OCR,
            locationLabel = "兴隆湖科普牌08",
            hasGpsCoordinates = false,
            initialSliceCap = sliceCap,
            verifySliceCap = sliceCap,
        )
        Log.i(TAG, "[CASE 3 SignOCR] ocrText=${signRes.ocrText}")
        Log.i(TAG, "[CASE 3 SignOCR] verdict=${signRes.verdict} matched=${signRes.matchedEntry?.id}")
        assertTrue("Sign OCR must extract 水杉 or Metasequoia or XL-08: ${signRes.ocrText}",
            signRes.ocrText.contains("水杉") || signRes.ocrText.contains("Metasequoia", ignoreCase = true) || signRes.ocrText.contains("XL-08"))
        assertEquals("xl_metasequoia", signRes.matchedEntry?.id)

        // 4. Out-of-domain Swallowtail caterpillar photograph -> must NOT trigger false species confirmation
        val oodBytes = File(realDir, "butterfly_ood_real.jpg").readBytes()
        val oodRes = orchestrator.inspect(
            imageBytes = oodBytes,
            mode = InspectionMode.AUTO_INSPECT,
            locationLabel = "兴隆湖草丛09",
            hasGpsCoordinates = false,
            initialSliceCap = sliceCap,
            verifySliceCap = sliceCap,
        )
        Log.i(TAG, "[CASE 4 OOD] obs=${oodRes.observation?.rawResponse}")
        Log.i(TAG, "[CASE 4 OOD] candidates=${oodRes.candidates.map { "${it.entry.id}:${"%.2f".format(it.score)}" }}")
        Log.i(TAG, "[CASE 4 OOD] verdict=${oodRes.verdict} matched=${oodRes.matchedEntry?.id} reason=${oodRes.reasoning}")
        assertEquals(
            "Out-of-domain caterpillar must cleanly refrain as UNKNOWN_FOR_EXPERT, got ${oodRes.verdict} (${oodRes.matchedEntry?.id})",
            DecisionVerdict.UNKNOWN_FOR_EXPERT,
            oodRes.verdict,
        )

        // Verify real ledger persistence from unmocked inference outputs
        val store = PatrolLedgerStore(ctx, dbName = "real_e2e_ledger.db")
        store.clearAll()
        store.insert(
            PatrolLedgerRecord(
                createdAtIso = "2026-11-29 20:20:00",
                packId = wetPack.manifest.packId,
                packTitle = wetPack.manifest.title,
                mode = InspectionMode.AUTO_INSPECT,
                verdict = finalHyacinth.verdict,
                entryId = finalHyacinth.matchedEntry?.id.orEmpty(),
                targetName = finalHyacinth.matchedEntry?.name ?: "凤眼莲",
                scientificName = finalHyacinth.matchedEntry?.scientificName.orEmpty(),
                category = finalHyacinth.matchedEntry?.category.orEmpty(),
                confidence = finalHyacinth.confidence,
                locationLabel = "兴隆湖东岸栈道03",
                latitude = 30.3976,
                longitude = 104.0734,
                altitude = 472.0,
                sopLevel = finalHyacinth.matchedEntry?.sopLevel ?: SopLevel.ANOMALY_ALERT,
                sopAction = finalHyacinth.sopAction,
                reasoning = finalHyacinth.reasoning,
                ocrText = finalHyacinth.ocrText,
                humanConfirmation = finalHyacinth.humanConfirmation,
                primaryPhotoPath = store.savePhotoBytes(hyacinthBytes, "real_hyacinth"),
                recheckPhotoPath = "",
                offlineMode = true,
            )
        )
        val csv = store.exportCsvFile(wetPack.manifest.title).readText(Charsets.UTF_8)
        assertTrue("Exported CSV must contain real observation record", csv.contains("兴隆湖东岸栈道03"))
    }
}
