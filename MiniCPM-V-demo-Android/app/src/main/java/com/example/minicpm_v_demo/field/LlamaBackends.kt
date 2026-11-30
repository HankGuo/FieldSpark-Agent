package com.example.minicpm_v_demo.field

import android.content.Context
import android.graphics.BitmapFactory
import com.example.minicpm_v_demo.LlamaEngine
import com.example.minicpm_v_demo.LlamaState
import com.example.minicpm_v_demo.OcrEngine
import kotlinx.coroutines.flow.toList

/**
 * Production VisionInferenceBackend backed directly by on-device LlamaEngine
 * (MiniCPM-V 4.7 1B / MiniCPM-V 4.6). Zero cloud calls.
 */
class LlamaVisionBackend(
    private val context: Context,
    private val engine: LlamaEngine,
) : VisionInferenceBackend {

    override val backendLabel: String
        get() = LlamaEngine.getSelectedModel(context).displayName

    override fun isReady(): Boolean {
        val model = LlamaEngine.getSelectedModel(context)
        return !model.isOcr &&
            !model.isTts &&
            !model.isTextOnly &&
            engine.state.value is LlamaState.ModelReady &&
            engine.isVisionSupported
    }

    private var hasActiveImageKv = false

    override suspend fun inferWithImage(
        imageBytes: ByteArray,
        prompt: String,
        sliceCap: Int,
        maxTokens: Int,
    ): String {
        check(isReady()) { "本地多模态视觉模型尚未就绪，请先在「模型管理」下载并加载 MiniCPM-V 4.7 1B 或 4.6。" }
        val prevSlice = LlamaEngine.getImageMaxSliceNums(context)
        engine.clearKv()
        hasActiveImageKv = false
        engine.setEnableThinking(false)
        engine.setImageMaxSliceNums(sliceCap.coerceIn(LlamaEngine.MIN_IMAGE_SLICE, LlamaEngine.MAX_IMAGE_SLICE))
        return try {
            engine.prefillImage(imageBytes)
            val sb = StringBuilder()
            engine.sendUserPrompt(prompt, maxTokens).toList().forEach { sb.append(it) }
            hasActiveImageKv = true
            sb.toString()
        } finally {
            engine.setImageMaxSliceNums(prevSlice)
        }
    }

    override suspend fun continueConversation(
        imageBytes: ByteArray,
        prompt: String,
        sliceCap: Int,
        reusePriorKv: Boolean,
        maxTokens: Int,
    ): String {
        if (!reusePriorKv || !hasActiveImageKv || !isReady()) {
            return inferWithImage(imageBytes, prompt, sliceCap, maxTokens)
        }
        val sb = StringBuilder()
        engine.sendUserPrompt(prompt, maxTokens).toList().forEach { sb.append(it) }
        return sb.toString()
    }
}

/**
 * Production OcrInferenceBackend backed by MiniCPM-OCR 1.0 (OcrEngine + PP-DocLayoutV3).
 */
class OcrEngineBackend(
    private val context: Context,
    private val engine: LlamaEngine,
) : OcrInferenceBackend {

    private var ocrEngine: OcrEngine? = null

    override fun isReady(): Boolean {
        val model = LlamaEngine.getSelectedModel(context)
        return model.isOcr &&
            engine.state.value is LlamaState.ModelReady &&
            engine.isVisionSupported
    }

    override suspend fun recognizeText(imageBytes: ByteArray): String {
        check(isReady()) { "MiniCPM-OCR 1.0 模型尚未加载，请先在「模型管理」切换并加载 MiniCPM-OCR 1.0。" }
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: throw IllegalArgumentException("无法解码待识别图片")
        val runner = ocrEngine ?: OcrEngine(engine, context).also { ocrEngine = it }
        runner.cancelRequested = false
        return try {
            runner.recognizePage(
                page = bitmap,
                onStatus = {},
                onPreview = {},
                onToken = {},
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun release() {
        ocrEngine?.close()
        ocrEngine = null
    }
}

/**
 * Lightweight service locator allowing Android UI and instrumentation E2E tests
 * to swap inference backends deterministically without mocking statics.
 */
object FieldAgentServiceLocator {
    @Volatile
    var overrideVisionBackend: VisionInferenceBackend? = null

    @Volatile
    var overrideOcrBackend: OcrInferenceBackend? = null

    @Volatile
    var overrideOfflineState: Boolean? = null

    fun createOrchestrator(
        context: Context,
        llamaEngine: LlamaEngine,
        knowledgeSearch: KnowledgeSearchEngine,
    ): Pair<FieldAgentOrchestrator, OcrEngineBackend?> {
        val vision = overrideVisionBackend ?: LlamaVisionBackend(context, llamaEngine)
        val prodOcr = if (overrideOcrBackend == null) OcrEngineBackend(context, llamaEngine) else null
        val ocr = overrideOcrBackend ?: prodOcr!!
        val orchestrator = FieldAgentOrchestrator(
            visionBackend = vision,
            ocrBackend = ocr,
            knowledgeSearch = knowledgeSearch,
        )
        return orchestrator to prodOcr
    }

    fun resetOverrides() {
        overrideVisionBackend = null
        overrideOcrBackend = null
        overrideOfflineState = null
    }
}
