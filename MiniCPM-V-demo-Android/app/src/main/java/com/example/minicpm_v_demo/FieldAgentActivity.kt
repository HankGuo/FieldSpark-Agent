package com.example.minicpm_v_demo

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.minicpm_v_demo.field.DecisionVerdict
import com.example.minicpm_v_demo.field.FieldAgentOrchestrator
import com.example.minicpm_v_demo.field.FieldAgentServiceLocator
import com.example.minicpm_v_demo.field.FieldDecisionResult
import com.example.minicpm_v_demo.field.FieldLocationHelper
import com.example.minicpm_v_demo.field.FpackInstaller
import com.example.minicpm_v_demo.field.GeoSnapshot
import com.example.minicpm_v_demo.field.InspectionMode
import com.example.minicpm_v_demo.field.LedgerExporter
import com.example.minicpm_v_demo.field.NetworkStatusMonitor
import com.example.minicpm_v_demo.field.OcrEngineBackend
import com.example.minicpm_v_demo.field.PatrolLedgerRecord
import com.example.minicpm_v_demo.field.PatrolLedgerStore
import com.example.minicpm_v_demo.field.ReferenceCardRenderer
import com.example.minicpm_v_demo.field.SopLevel
import com.example.minicpm_v_demo.field.SqliteKnowledgeRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Primary FieldSpark Agent workbench for offline multimodal outdoor survey on Android
 * (tailored for baseline Nokia X6 & compatible arm64-v8a devices).
 */
class FieldAgentActivity : AppCompatActivity() {

    private lateinit var tvNetworkBadge: TextView
    private lateinit var tvActivePackSummary: TextView
    private lateinit var tvModelStatusSummary: TextView
    private lateinit var tvGpsStatus: TextView
    private lateinit var tvVerdictBadge: TextView
    private lateinit var tvDecisionDetails: TextView
    private lateinit var tvRecheckPrompt: TextView
    private lateinit var tvTraceHeader: TextView
    private lateinit var tvAgentTrace: TextView
    private lateinit var tvAgentBusyHint: TextView

    private lateinit var btnMoreModes: MaterialButton
    private lateinit var btnPackManager: MaterialButton
    private lateinit var btnLedgerView: MaterialButton
    private lateinit var btnModelManager: MaterialButton
    private lateinit var btnSliceToggle: MaterialButton
    private lateinit var btnQuickLoadModel: MaterialButton
    private lateinit var btnModeInspect: MaterialButton
    private lateinit var btnModeOcr: MaterialButton
    private lateinit var btnFetchGps: MaterialButton
    private lateinit var btnCapturePhoto: MaterialButton
    private lateinit var btnPickGallery: MaterialButton
    private lateinit var btnRunAgent: MaterialButton
    private lateinit var btnRecheckCamera: MaterialButton
    private lateinit var btnSaveLedger: MaterialButton

    private lateinit var etLocationLabel: TextInputEditText
    private lateinit var etUserNote: TextInputEditText
    private lateinit var ivFieldPhoto: ImageView
    private lateinit var ivRefPhoto: ImageView
    private lateinit var progressAgent: LinearProgressIndicator
    private lateinit var layoutRecheckPanel: LinearLayout
    private lateinit var layoutConfirmChoices: LinearLayout

    private lateinit var engine: LlamaEngine
    private lateinit var knowledgeRepo: SqliteKnowledgeRepository
    private lateinit var ledgerStore: PatrolLedgerStore
    private lateinit var orchestrator: FieldAgentOrchestrator
    private var prodOcrBackend: OcrEngineBackend? = null
    private lateinit var networkMonitor: NetworkStatusMonitor

    private var currentMode: InspectionMode = InspectionMode.AUTO_INSPECT
    private var currentSliceCap: Int = if (CpuFeatures.hasDotprod) {
        FieldAgentOrchestrator.DEFAULT_INITIAL_SLICE_CAP
    } else {
        1
    }
    private var primaryImageBytes: ByteArray? = null
    private var recheckImageBytes: ByteArray? = null
    private var currentGeo: GeoSnapshot = GeoSnapshot(null, null, null, "待获取")
    private var currentDecision: FieldDecisionResult? = null
    private var isOffline: Boolean = true
    private var activeJob: Job? = null
    private var activeLoadedModelId: String? = null

    private var pendingCameraUri: Uri? = null
    private var pendingCameraIsRecheck: Boolean = false

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) {
            onImageSelected(uri, isRecheck = pendingCameraIsRecheck)
        }
    }

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            onImageSelected(uri, isRecheck = false)
        }
    }

    private val importPackLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importKnowledgePack(uri)
        }
    }

    private val cameraPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCameraInternal(isRecheck = pendingCameraIsRecheck)
        } else {
            Toast.makeText(this, "需要相机权限才能现场拍照", Toast.LENGTH_SHORT).show()
        }
    }

    private val locationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.any { it }
        if (granted) {
            refreshGeoCoordinates()
        } else {
            tvGpsStatus.text = "GPS: 未授予定位权限（可直接手填点位名或扫桩号牌）"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_field_agent)
        setupEdgeToEdge()

        LlamaEngine.migrateLegacyLayoutIfNeeded(applicationContext)
        engine = LlamaEngine.getInstance(applicationContext)

        FpackInstaller.ensureBuiltInPacksInstalled(applicationContext)
        knowledgeRepo = SqliteKnowledgeRepository(FpackInstaller.getActivePack(applicationContext))
        ledgerStore = PatrolLedgerStore(applicationContext)

        val (orch, ocrBack) = FieldAgentServiceLocator.createOrchestrator(
            context = applicationContext,
            llamaEngine = engine,
            knowledgeSearch = knowledgeRepo,
        )
        orchestrator = orch
        prodOcrBackend = ocrBack

        bindViews()
        setupListeners()
        setupNetworkMonitor()
        observeLlamaState()

        refreshPackSummary()
        refreshLedgerBadge()
        refreshModeButtons()
        refreshSliceButton()
        refreshModelSummary()
        refreshGeoCoordinates(requestIfMissing = false)
    }

    override fun onResume() {
        super.onResume()
        // Reload orchestrator overrides in case instrumentation tests swapped backends.
        val (orch, ocrBack) = FieldAgentServiceLocator.createOrchestrator(
            context = applicationContext,
            llamaEngine = engine,
            knowledgeSearch = knowledgeRepo,
        )
        orchestrator = orch
        prodOcrBackend = ocrBack

        if (LlamaEngine.consumeModelSwitched(this)) {
            val selectedId = LlamaEngine.getSelectedModel(this).id
            if (activeLoadedModelId != null && activeLoadedModelId != selectedId &&
                engine.state.value is LlamaState.ModelReady
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { engine.unloadModel() }
                    activeLoadedModelId = null
                    withContext(Dispatchers.Main) { refreshModelSummary() }
                }
            }
        }

        refreshPackSummary()
        refreshLedgerBadge()
        refreshModelSummary()
        networkMonitor.start()
    }

    override fun onPause() {
        networkMonitor.stop()
        super.onPause()
    }

    override fun onDestroy() {
        activeJob?.cancel()
        prodOcrBackend?.release()
        super.onDestroy()
    }

    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.updatePadding(
                left = sysBars.left,
                top = sysBars.top,
                right = sysBars.right,
                bottom = maxOf(sysBars.bottom, ime.bottom),
            )
            insets
        }
    }

    private fun bindViews() {
        tvNetworkBadge = findViewById(R.id.tv_network_badge)
        tvActivePackSummary = findViewById(R.id.tv_active_pack_summary)
        tvModelStatusSummary = findViewById(R.id.tv_model_status_summary)
        tvGpsStatus = findViewById(R.id.tv_gps_status)
        tvVerdictBadge = findViewById(R.id.tv_verdict_badge)
        tvDecisionDetails = findViewById(R.id.tv_decision_details)
        tvRecheckPrompt = findViewById(R.id.tv_recheck_prompt)
        tvTraceHeader = findViewById(R.id.tv_trace_header)
        tvAgentTrace = findViewById(R.id.tv_agent_trace)
        tvAgentBusyHint = findViewById(R.id.tv_agent_busy_hint)

        btnMoreModes = findViewById(R.id.btn_more_modes)
        btnPackManager = findViewById(R.id.btn_pack_manager)
        btnLedgerView = findViewById(R.id.btn_ledger_view)
        btnModelManager = findViewById(R.id.btn_model_manager)
        btnSliceToggle = findViewById(R.id.btn_slice_toggle)
        btnQuickLoadModel = findViewById(R.id.btn_quick_load_model)
        btnModeInspect = findViewById(R.id.btn_mode_inspect)
        btnModeOcr = findViewById(R.id.btn_mode_ocr)
        btnFetchGps = findViewById(R.id.btn_fetch_gps)
        btnCapturePhoto = findViewById(R.id.btn_capture_photo)
        btnPickGallery = findViewById(R.id.btn_pick_gallery)
        btnRunAgent = findViewById(R.id.btn_run_agent)
        btnRecheckCamera = findViewById(R.id.btn_recheck_camera)
        btnSaveLedger = findViewById(R.id.btn_save_ledger)

        etLocationLabel = findViewById(R.id.et_location_label)
        etUserNote = findViewById(R.id.et_user_note)
        ivFieldPhoto = findViewById(R.id.iv_field_photo)
        ivRefPhoto = findViewById(R.id.iv_ref_photo)
        progressAgent = findViewById(R.id.progress_agent)
        layoutRecheckPanel = findViewById(R.id.layout_recheck_panel)
        layoutConfirmChoices = findViewById(R.id.layout_confirm_choices)
    }

    private fun setupListeners() {
        btnMoreModes.setOnClickListener { showMoreModesDialog() }
        btnModelManager.setOnClickListener {
            startActivity(Intent(this, ModelManagerActivity::class.java))
        }
        btnPackManager.setOnClickListener { showKnowledgePackDialog() }
        btnLedgerView.setOnClickListener { showLedgerDialog() }
        btnSliceToggle.setOnClickListener { cycleSliceCap() }
        btnQuickLoadModel.setOnClickListener { onQuickLoadClicked() }

        btnModeInspect.setOnClickListener {
            currentMode = InspectionMode.AUTO_INSPECT
            refreshModeButtons()
        }
        btnModeOcr.setOnClickListener {
            currentMode = InspectionMode.SIGN_OCR
            refreshModeButtons()
        }

        btnFetchGps.setOnClickListener { refreshGeoCoordinates(requestIfMissing = true) }
        btnCapturePhoto.setOnClickListener {
            pendingCameraIsRecheck = false
            requestCameraAndCapture()
        }
        btnPickGallery.setOnClickListener { galleryLauncher.launch("image/*") }
        btnRunAgent.setOnClickListener { runFieldInspection() }
        btnRecheckCamera.setOnClickListener {
            pendingCameraIsRecheck = true
            requestCameraAndCapture()
        }
        btnSaveLedger.setOnClickListener { saveCurrentDecisionToLedger() }
    }

    private fun setupNetworkMonitor() {
        networkMonitor = NetworkStatusMonitor(applicationContext) { offline ->
            isOffline = offline
            runOnUiThread {
                if (offline) {
                    tvNetworkBadge.text = getString(R.string.field_offline_badge)
                    tvNetworkBadge.setBackgroundColor(Color.parseColor("#166534"))
                    tvNetworkBadge.setTextColor(Color.parseColor("#DCFCE7"))
                } else {
                    tvNetworkBadge.text = getString(R.string.field_online_badge)
                    tvNetworkBadge.setBackgroundColor(Color.parseColor("#1E40AF"))
                    tvNetworkBadge.setTextColor(Color.parseColor("#DBEAFE"))
                }
            }
        }
    }

    private fun observeLlamaState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                engine.state.collect {
                    refreshModelSummary()
                }
            }
        }
    }

    private fun refreshModelSummary() {
        val overrideVision = FieldAgentServiceLocator.overrideVisionBackend
        if (overrideVision != null) {
            tvModelStatusSummary.text = "端侧引擎：${overrideVision.backendLabel}（已就绪）"
            btnQuickLoadModel.visibility = View.GONE
            return
        }

        val model = LlamaEngine.getSelectedModel(this)
        val exists = LlamaEngine.modelsExist(this)
        val state = engine.state.value
        val simdTag = CpuFeatures.bestGgmlCpuVariant() ?: "baseline"
        val statusText = when {
            state is LlamaState.ModelReady -> "${model.displayName} · 本地已加载就绪 [$simdTag]"
            state is LlamaState.LoadingModel -> "${model.displayName} · 正在加载 [$simdTag]…"
            state is LlamaState.Initializing -> "正在初始化本地推理引擎 [$simdTag]…"
            exists -> "${model.displayName} · 模型已下载 [$simdTag]"
            else -> "${model.displayName} · 未下载（请联网先下载约1.8GB模型）"
        }
        tvModelStatusSummary.text = statusText
        btnQuickLoadModel.visibility = if (state is LlamaState.ModelReady) View.GONE else View.VISIBLE
        btnQuickLoadModel.text = if (exists) {
            getString(R.string.field_model_load_now)
        } else {
            getString(R.string.field_model_go_download)
        }
        btnQuickLoadModel.isEnabled = state !is LlamaState.LoadingModel && state !is LlamaState.Initializing
    }

    private fun onQuickLoadClicked() {
        if (!LlamaEngine.modelsExist(this)) {
            startActivity(Intent(this, ModelManagerActivity::class.java))
            return
        }
        if (engine.state.value is LlamaState.ModelReady) return
        activeJob?.cancel()
        activeJob = lifecycleScope.launch {
            setBusy(true, "正在加载本地模型至内存…")
            try {
                loadSelectedModelIfNeeded()
                Toast.makeText(this@FieldAgentActivity, "本地模型加载完成", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@FieldAgentActivity, "加载失败：${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                setBusy(false)
                refreshModelSummary()
            }
        }
    }

    private suspend fun loadSelectedModelIfNeeded() {
        if (FieldAgentServiceLocator.overrideVisionBackend != null ||
            FieldAgentServiceLocator.overrideOcrBackend != null
        ) {
            return
        }
        val settled = engine.state.first {
            it is LlamaState.Initialized || it is LlamaState.ModelReady || it is LlamaState.Error
        }
        if (settled is LlamaState.Error) throw settled.exception
        val model = LlamaEngine.getSelectedModel(this)
        if (settled is LlamaState.ModelReady) {
            if (activeLoadedModelId == null || activeLoadedModelId == model.id) {
                activeLoadedModelId = model.id
                return
            }
            engine.unloadModel()
            activeLoadedModelId = null
        }

        if (!LlamaEngine.modelsExist(this)) {
            throw IllegalStateException("本地尚未下载 ${model.displayName}，请先点击右上角「模型管理」下载。")
        }
        if (model.isOcr) {
            engine.loadModel(
                pathToModel = LlamaEngine.modelPath(this),
                pathToMmproj = LlamaEngine.mmprojPath(this),
                imageMaxSliceNums = 9,
                nCtx = 12288,
                temperature = 0.01f,
                topK = 1,
                topP = 0.001f,
                nUbatch = 512,
            )
        } else {
            engine.loadModel(
                pathToModel = LlamaEngine.modelPath(this),
                pathToMmproj = LlamaEngine.mmprojPath(this),
                imageMaxSliceNums = currentSliceCap,
                temperature = 0.15f,
                topK = 20,
                topP = 0.9f,
                nUbatch = 512,
            )
        }
        activeLoadedModelId = model.id
    }

    private fun cycleSliceCap() {
        currentSliceCap = when (currentSliceCap) {
            1 -> 2
            2 -> 4
            4 -> 6
            else -> 1
        }
        refreshSliceButton()
        Toast.makeText(
            this,
            "端侧视觉切片：$currentSliceCap（旧手机推荐 1~2 兼顾速度，复查建议 4）",
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun refreshSliceButton() {
        btnSliceToggle.text = getString(R.string.field_slice_label, currentSliceCap)
    }

    private fun refreshModeButtons() {
        val inspectActive = currentMode == InspectionMode.AUTO_INSPECT
        btnModeInspect.alpha = if (inspectActive) 1.0f else 0.55f
        btnModeOcr.alpha = if (!inspectActive) 1.0f else 0.55f
    }

    private fun refreshPackSummary() {
        val pack = knowledgeRepo.currentPack()
        if (pack != null) {
            tvActivePackSummary.text = getString(
                R.string.field_pack_active,
                pack.manifest.title,
                pack.manifest.entryCount,
            )
        } else {
            tvActivePackSummary.text = "未挂载知识包，请点击「知识库」导入 .fpack"
        }
    }

    private fun refreshLedgerBadge() {
        btnLedgerView.text = getString(R.string.field_nav_ledger, ledgerStore.count())
    }

    private fun refreshGeoCoordinates(requestIfMissing: Boolean = false) {
        if (requestIfMissing && !FieldLocationHelper.hasLocationPermission(this)) {
            locationPermLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
            return
        }
        currentGeo = FieldLocationHelper.resolveBestGeo(this, primaryImageBytes)
        tvGpsStatus.text = if (currentGeo.hasCoordinates) {
            String.format(
                Locale.US,
                "GPS: %.5f, %.5f (%s)",
                currentGeo.latitude,
                currentGeo.longitude,
                currentGeo.sourceLabel,
            )
        } else {
            "GPS: ${currentGeo.sourceLabel}"
        }
    }

    private fun requestCameraAndCapture() {
        cameraPermLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun launchCameraInternal(isRecheck: Boolean) {
        val dir = File(cacheDir, "field_camera").apply { if (!exists()) mkdirs() }
        val file = File(dir, if (isRecheck) "recheck_tmp.jpg" else "primary_tmp.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    private fun onImageSelected(uri: Uri, isRecheck: Boolean) {
        lifecycleScope.launch {
            val processed = withContext(Dispatchers.IO) { decodeAndNormalizeJpeg(uri) }
            if (processed == null) {
                Toast.makeText(this@FieldAgentActivity, "无法读取所选照片", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val (bytes, previewBmp) = processed
            if (isRecheck) {
                recheckImageBytes = bytes
                ivFieldPhoto.setImageBitmap(previewBmp)
                val prev = currentDecision
                if (prev != null) {
                    executeRecheck(prev, bytes, "")
                }
            } else {
                primaryImageBytes = bytes
                recheckImageBytes = null
                currentDecision = null
                btnSaveLedger.isEnabled = false
                ivFieldPhoto.setImageBitmap(previewBmp)
                ivRefPhoto.setImageDrawable(null)
                layoutRecheckPanel.visibility = View.GONE
                tvVerdictBadge.text = "照片已就绪，点击「开始端侧识别」启动多步 Agent…"
                tvVerdictBadge.setBackgroundColor(Color.parseColor("#E2E8F0"))
                tvVerdictBadge.setTextColor(Color.parseColor("#1E293B"))
                tvDecisionDetails.text = ""
                tvAgentTrace.visibility = View.GONE
                tvTraceHeader.visibility = View.GONE
                refreshGeoCoordinates(requestIfMissing = false)
            }
        }
    }

    private fun decodeAndNormalizeJpeg(uri: Uri, maxEdge: Int = 1280): Pair<ByteArray, Bitmap>? =
        runCatching {
            val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            var sample = 1
            val longest = maxOf(opts.outWidth, opts.outHeight)
            while (longest / sample > maxEdge * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

            // Respect EXIF rotation so portrait plant/sign photos stay upright.
            val exif = runCatching {
                ByteArrayInputStream(rawBytes).use { ExifInterface(it) }
            }.getOrNull()
            val rotDeg = when (exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val curLong = maxOf(bmp.width, bmp.height)
            val scale = if (curLong > maxEdge) maxEdge.toFloat() / curLong else 1f
            if (rotDeg != 0f || scale < 1f) {
                val matrix = Matrix().apply {
                    if (scale < 1f) postScale(scale, scale)
                    if (rotDeg != 0f) postRotate(rotDeg)
                }
                val transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                if (transformed !== bmp) bmp.recycle()
                bmp = transformed
            }

            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray() to bmp
        }.getOrNull()

    private fun runFieldInspection() {
        val bytes = primaryImageBytes
        if (bytes == null) {
            Toast.makeText(this, "请先拍照或从相册选择一张现场照片", Toast.LENGTH_SHORT).show()
            return
        }
        val locationLabel = etLocationLabel.text?.toString()?.trim().orEmpty()
        val userNote = etUserNote.text?.toString()?.trim().orEmpty()

        activeJob?.cancel()
        activeJob = lifecycleScope.launch {
            setBusy(true, "正在执行端侧多模态感知与知识库比对…")
            try {
                loadSelectedModelIfNeeded()
                refreshModelSummary()

                val result = withContext(Dispatchers.IO) {
                    orchestrator.inspect(
                        imageBytes = bytes,
                        mode = currentMode,
                        locationLabel = locationLabel,
                        hasGpsCoordinates = currentGeo.hasCoordinates,
                        userNote = userNote,
                        initialSliceCap = currentSliceCap,
                        verifySliceCap = currentSliceCap,
                    )
                }
                renderDecision(result)
            } catch (e: Exception) {
                tvVerdictBadge.text = "端侧执行中断：${e.message}"
                tvVerdictBadge.setBackgroundColor(Color.parseColor("#FEE2E2"))
                tvVerdictBadge.setTextColor(Color.parseColor("#991B1B"))
                Toast.makeText(this@FieldAgentActivity, e.message ?: "执行失败", Toast.LENGTH_LONG).show()
            } finally {
                setBusy(false)
            }
        }
    }

    private fun executeRecheck(
        previous: FieldDecisionResult,
        newImageBytes: ByteArray?,
        humanConfirmation: String,
    ) {
        val locationLabel = etLocationLabel.text?.toString()?.trim().orEmpty()
        activeJob?.cancel()
        activeJob = lifecycleScope.launch {
            setBusy(true, "正在执行复查终判闭环…")
            try {
                if (newImageBytes != null) {
                    loadSelectedModelIfNeeded()
                }
                val updated = withContext(Dispatchers.IO) {
                    orchestrator.applyRecheck(
                        previousResult = previous,
                        recheckImageBytes = newImageBytes,
                        humanConfirmation = humanConfirmation,
                        locationLabel = locationLabel,
                        hasGpsCoordinates = currentGeo.hasCoordinates,
                        recheckSliceCap = maxOf(currentSliceCap, FieldAgentOrchestrator.DEFAULT_RECHECK_SLICE_CAP),
                    )
                }
                renderDecision(updated)
            } catch (e: Exception) {
                Toast.makeText(this@FieldAgentActivity, "复查失败：${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                setBusy(false)
            }
        }
    }

    private fun renderDecision(result: FieldDecisionResult) {
        currentDecision = result
        btnSaveLedger.isEnabled = true

        val (bgHex, fgHex, headline) = when (result.verdict) {
            DecisionVerdict.CONFIRMED -> Triple(
                "#DCFCE7",
                "#166534",
                "✓ 已确认：${result.matchedEntry?.name ?: "铭牌/记录归档"} (${String.format(Locale.US, "%.0f%%", result.confidence * 100)})",
            )
            DecisionVerdict.NEED_RECHECK -> Triple(
                "#FEF3C7",
                "#92400E",
                "⚑ 需现场复查确认：疑似 ${result.matchedEntry?.name ?: result.candidates.firstOrNull()?.entry?.name ?: "待鉴别目标"}",
            )
            DecisionVerdict.ANOMALY_ALERT -> Triple(
                "#FEE2E2",
                "#991B1B",
                "⚠ 异常/入侵预警：${result.matchedEntry?.name ?: "高风险异常"} (${String.format(Locale.US, "%.0f%%", result.confidence * 100)})",
            )
            DecisionVerdict.UNKNOWN_FOR_EXPERT -> Triple(
                "#E2E8F0",
                "#334155",
                "? 边界克制 · 待专家复核（本地库未命中）",
            )
        }
        tvVerdictBadge.setBackgroundColor(Color.parseColor(bgHex))
        tvVerdictBadge.setTextColor(Color.parseColor(fgHex))
        tvVerdictBadge.text = headline

        val displayEntry = result.matchedEntry ?: result.candidates.firstOrNull()?.entry
        if (displayEntry != null) {
            ivRefPhoto.setImageBitmap(ReferenceCardRenderer.loadOrRenderReferenceBitmap(displayEntry))
        } else {
            ivRefPhoto.setImageDrawable(null)
        }

        val details = buildString {
            displayEntry?.let { e ->
                append("【档案】${e.name}")
                if (e.scientificName.isNotBlank()) append(" (${e.scientificName})")
                append(" · ${e.category}\n")
                append("【鉴别要点】${e.distinguishRules}\n")
            }
            if (result.reasoning.isNotBlank()) append("【推理依据】${result.reasoning}\n")
            if (result.ocrText.isNotBlank()) append("【OCR提取】${result.ocrText}\n")
            append("【处置建议】${result.sopAction}")
            if (result.missingFields.isNotEmpty()) {
                append("\n【缺项提醒】台账尚缺：${result.missingFields.joinToString("、")}（建议填写点位名再保存）")
            }
        }
        tvDecisionDetails.text = details

        // Interactive recheck panel
        if (result.verdict == DecisionVerdict.NEED_RECHECK ||
            (displayEntry != null && displayEntry.confirmChoices.isNotEmpty() && result.verdict != DecisionVerdict.UNKNOWN_FOR_EXPERT && result.humanConfirmation.isBlank())
        ) {
            layoutRecheckPanel.visibility = View.VISIBLE
            tvRecheckPrompt.text = result.recheckInstruction.ifBlank {
                displayEntry?.recheckPrompt ?: "请选择现场人工核验情况或补拍微距照片："
            }
            layoutConfirmChoices.removeAllViews()
            val choices = displayEntry?.confirmChoices.orEmpty()
            for (choice in choices) {
                val btn = MaterialButton(
                    this,
                    null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle,
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = 8 }
                    text = choice
                    textSize = 12f
                    isAllCaps = false
                    setOnClickListener {
                        executeRecheck(result, recheckImageBytes, choice)
                    }
                }
                layoutConfirmChoices.addView(btn)
            }
        } else {
            layoutRecheckPanel.visibility = View.GONE
        }

        // Trace view
        tvTraceHeader.visibility = View.VISIBLE
        tvAgentTrace.visibility = View.VISIBLE
        tvAgentTrace.text = result.traceSteps.joinToString("\n") { step ->
            "${step.stepName} [${step.status}] (${step.durationMs}ms)\n  └ ${step.detail}"
        }
    }

    private fun saveCurrentDecisionToLedger() {
        val decision = currentDecision ?: return
        val bytes = primaryImageBytes ?: return
        val locationLabel = etLocationLabel.text?.toString()?.trim().orEmpty()
        if (locationLabel.isBlank() && !currentGeo.hasCoordinates) {
            Toast.makeText(this, "请先填写点位名称（如：兴隆湖东岸01）或获取GPS", Toast.LENGTH_SHORT).show()
            etLocationLabel.requestFocus()
            return
        }

        val pack = knowledgeRepo.currentPack()
        val photoPath = ledgerStore.savePhotoBytes(bytes, "primary")
        val recheckPath = recheckImageBytes?.let { ledgerStore.savePhotoBytes(it, "recheck") }.orEmpty()
        val nowIso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val entry = decision.matchedEntry

        val record = PatrolLedgerRecord(
            createdAtIso = nowIso,
            packId = pack?.manifest?.packId ?: "none",
            packTitle = pack?.manifest?.title ?: "未挂载知识包",
            mode = decision.mode,
            verdict = decision.verdict,
            entryId = entry?.id.orEmpty(),
            targetName = entry?.name ?: if (decision.mode == InspectionMode.SIGN_OCR) "铭牌/样品归档" else "待专家复核目标",
            scientificName = entry?.scientificName.orEmpty(),
            category = entry?.category ?: decision.observation?.category.orEmpty(),
            confidence = decision.confidence,
            locationLabel = locationLabel.ifBlank { "GPS点位" },
            latitude = currentGeo.latitude,
            longitude = currentGeo.longitude,
            altitude = currentGeo.altitude,
            sopLevel = entry?.sopLevel ?: if (decision.verdict == DecisionVerdict.ANOMALY_ALERT) SopLevel.ANOMALY_ALERT else SopLevel.ROUTINE,
            sopAction = decision.sopAction,
            reasoning = decision.reasoning,
            ocrText = decision.ocrText,
            humanConfirmation = decision.humanConfirmation,
            primaryPhotoPath = photoPath,
            recheckPhotoPath = recheckPath,
            offlineMode = isOffline,
        )
        val rowId = ledgerStore.insert(record)
        refreshLedgerBadge()
        btnSaveLedger.isEnabled = false
        Toast.makeText(this, "已写入离线台账 #$rowId", Toast.LENGTH_SHORT).show()
    }

    private fun showKnowledgePackDialog() {
        val packs = FpackInstaller.listInstalledPacks(this)
        val activeId = knowledgeRepo.currentPack()?.manifest?.packId
        val items = packs.map { p ->
            val mark = if (p.manifest.packId == activeId) "✓ " else "   "
            "$mark${p.manifest.title} (${p.manifest.entryCount}条 · v${p.manifest.version})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("本地离线知识包管理")
            .setItems(items) { _, which ->
                val picked = packs[which]
                FpackInstaller.setActivePackId(this, picked.manifest.packId)
                knowledgeRepo.switchPack(picked)
                refreshPackSummary()
                Toast.makeText(this, "已切换知识包：${picked.manifest.title}", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("导入 .fpack/.zip") { _, _ ->
                importPackLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }
            .setNeutralButton("浏览当前条目") { _, _ ->
                showPackEntriesDialog()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showPackEntriesDialog() {
        val entries = knowledgeRepo.listAllEntries()
        val lines = entries.mapIndexed { idx, e ->
            "${idx + 1}. [${e.category}] ${e.name} — ${e.sopLevel.name}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(knowledgeRepo.currentPack()?.manifest?.title ?: "知识条目")
            .setItems(lines) { _, which ->
                val e = entries[which]
                ivRefPhoto.setImageBitmap(ReferenceCardRenderer.loadOrRenderReferenceBitmap(e))
                tvVerdictBadge.setBackgroundColor(Color.parseColor("#E0E7FF"))
                tvVerdictBadge.setTextColor(Color.parseColor("#1E3A8A"))
                tvVerdictBadge.text = "图谱预览：${e.name} (${e.scientificName})"
                tvDecisionDetails.text = "特征：${e.visualCues}\n区分：${e.distinguishRules}\n处置：${e.sopAction}"
            }
            .setPositiveButton(R.string.confirm, null)
            .show()
    }

    private fun importKnowledgePack(uri: Uri) {
        lifecycleScope.launch {
            try {
                val installed = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { ins ->
                        FpackInstaller.installFromStream(applicationContext, ins, isBuiltIn = false)
                    } ?: throw IllegalStateException("无法打开所选知识包文件")
                }
                FpackInstaller.setActivePackId(this@FieldAgentActivity, installed.manifest.packId)
                knowledgeRepo.switchPack(installed)
                refreshPackSummary()
                Toast.makeText(
                    this@FieldAgentActivity,
                    "导入成功：${installed.manifest.title}（${installed.manifest.entryCount} 条）",
                    Toast.LENGTH_LONG,
                ).show()
            } catch (e: Exception) {
                Toast.makeText(this@FieldAgentActivity, "导入失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showLedgerDialog() {
        val records = ledgerStore.listAll()
        val packTitle = knowledgeRepo.currentPack()?.manifest?.title ?: "野外巡检"
        val preview = if (records.isEmpty()) {
            "暂无已保存的巡检台账记录。\n\n拍完照并完成 Agent 识别后，点击底部「写入巡检台账」即可归档。"
        } else {
            LedgerExporter.toMarkdown(records, packTitle)
        }
        AlertDialog.Builder(this)
            .setTitle("外业巡检台账（共 ${records.size} 条）")
            .setMessage(preview)
            .setPositiveButton("导出 CSV 并分享") { _, _ ->
                if (records.isEmpty()) return@setPositiveButton
                val file = ledgerStore.exportCsvFile(packTitle)
                shareExportedFile(file, "text/csv")
            }
            .setNeutralButton("导出 Markdown") { _, _ ->
                if (records.isEmpty()) return@setNeutralButton
                val file = ledgerStore.exportMarkdownFile(packTitle)
                shareExportedFile(file, "text/markdown")
            }
            .setNegativeButton(R.string.confirm, null)
            .show()
    }

    private fun shareExportedFile(file: File, mime: String) {
        Toast.makeText(this, "已保存至：${file.absolutePath}", Toast.LENGTH_LONG).show()
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(share, "导出外业台账：${file.name}"))
        }
    }

    private fun showMoreModesDialog() {
        val options = arrayOf(
            "打开原版多模态对话页",
            "打开独立 MiniCPM-OCR 1.0 页面",
            "打开模型下载与切换（推荐 4.7 1B / OCR 1.0）",
        )
        AlertDialog.Builder(this)
            .setTitle("OpenBMB 原版工具入口")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startActivity(Intent(this, MainActivity::class.java))
                    1 -> {
                        if (!LlamaEngine.getSelectedModel(this).isOcr) {
                            LlamaEngine.setSelectedModel(this, "minicpm-ocr-1.0")
                            LlamaEngine.markModelSwitched(this)
                        }
                        startActivity(Intent(this, OcrActivity::class.java))
                    }
                    2 -> startActivity(Intent(this, ModelManagerActivity::class.java))
                }
            }
            .show()
    }

    private fun setBusy(busy: Boolean, hint: String = "") {
        progressAgent.visibility = if (busy) View.VISIBLE else View.GONE
        tvAgentBusyHint.visibility = if (busy && hint.isNotBlank()) View.VISIBLE else View.GONE
        tvAgentBusyHint.text = hint
        btnRunAgent.isEnabled = !busy
        btnCapturePhoto.isEnabled = !busy
        btnPickGallery.isEnabled = !busy
        btnRecheckCamera.isEnabled = !busy
    }
}
