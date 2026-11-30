package com.example.minicpm_v_demo

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.View
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.ViewAssertion
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.minicpm_v_demo.field.FieldAgentServiceLocator
import com.example.minicpm_v_demo.field.OcrInferenceBackend
import com.example.minicpm_v_demo.field.PatrolLedgerStore
import com.example.minicpm_v_demo.field.VisionInferenceBackend
import org.hamcrest.Matchers.containsString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Full end-to-end UI + SQLite + Agent workflow tests running on FieldAgentActivity
 * in simulated physical airplane/offline mode.
 */
@RunWith(AndroidJUnit4::class)
class FieldAgentE2ETest {

    private lateinit var testPhotoUri: Uri
    private lateinit var testPhotoFile: File

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PatrolLedgerStore(ctx).clearAll()

        val cacheDir = File(ctx.cacheDir, "field_camera").apply { mkdirs() }
        testPhotoFile = File(cacheDir, "e2e_sample.jpg")
        val bmp = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#2E7D32"))
        }
        FileOutputStream(testPhotoFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        bmp.recycle()
        testPhotoUri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", testPhotoFile)

        FieldAgentServiceLocator.overrideOfflineState = true
        Intents.init()
    }

    @After
    fun tearDown() {
        Intents.release()
        FieldAgentServiceLocator.resetOverrides()
        if (::testPhotoFile.isInitialized) testPhotoFile.delete()
    }

    @Test
    fun e2e_offlineRecheckToAnomalyAlertAndLedgerExport() {
        FieldAgentServiceLocator.overrideVisionBackend = object : VisionInferenceBackend {
            override val backendLabel = "MiniCPM-V-4.7-1B (E2E)"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = if (prompt.contains("闭卷核对")) {
                """
                {
                  "decision": "NEED_RECHECK",
                  "matched_entry_id": "xl_eichhornia_crassipes",
                  "confidence": 0.58,
                  "reasoning": "疑似水葫芦或梭鱼草，需近距离确认叶柄是否膨大成葫芦状浮囊。",
                  "recheck_instruction": "请靠近水面拍叶柄基部，或直接勾选下方人工特征确认。",
                  "anomaly_summary": ""
                }
                """.trimIndent()
            } else {
                """
                {
                  "category": "入侵物种",
                  "visual_features": ["漂浮水面", "圆形革质叶", "叶柄膨大浮囊"],
                  "habitat": "兴隆湖静水湖湾",
                  "detected_text": "",
                  "anomaly_signs": "疑似漂浮扩散",
                  "image_clarity": "CLEAR",
                  "confidence": 0.72,
                  "initial_guess": "凤眼莲"
                }
                """.trimIndent()
            }
        }
        FieldAgentServiceLocator.overrideOcrBackend = object : OcrInferenceBackend {
            override fun isReady() = false
            override suspend fun recognizeText(imageBytes: ByteArray) = ""
        }

        val resultIntent = Intent().apply {
            data = testPhotoUri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intents.intending(hasAction(Intent.ACTION_GET_CONTENT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, resultIntent))

        ActivityScenario.launch(FieldAgentActivity::class.java).use { scenario ->
            var expectedOffline = ""
            scenario.onActivity { activity ->
                expectedOffline = activity.getString(R.string.field_offline_badge)
            }
            onView(withId(R.id.tv_network_badge)).check(matches(withText(containsString(expectedOffline))))
            onView(withId(R.id.tv_active_pack_summary)).check(matches(withText(containsString("兴隆湖"))))

            onView(withId(R.id.et_location_label))
                .perform(replaceText("兴隆湖东岸栈道03"), closeSoftKeyboard())

            onView(withId(R.id.btn_pick_gallery)).perform(scrollTo(), click())
            waitForViewText(R.id.tv_verdict_badge, "照片已就绪")
            onView(withId(R.id.btn_run_agent)).perform(scrollTo(), click())

            // Stage 1-4 puts UI in NEED_RECHECK with interactive human confirm choice buttons.
            waitForViewText(R.id.tv_verdict_badge, "需现场复查")
            onView(withId(R.id.layout_recheck_panel)).perform(scrollTo()).check(matches(isDisplayed()))

            // User taps human confirmation choice -> resolves deterministically to ANOMALY_ALERT.
            onView(withText(containsString("叶柄基部明显膨大呈葫芦状浮囊"))).perform(scrollTo(), click())
            waitForViewText(R.id.tv_verdict_badge, "异常/入侵预警")

            // Save to local SQLite ledger & verify counter + exported report.
            onView(withId(R.id.btn_save_ledger)).check(matches(isEnabled()))
            onView(withId(R.id.btn_save_ledger)).perform(scrollTo(), click())
            waitForViewText(R.id.btn_ledger_view, "1")

            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val store = PatrolLedgerStore(ctx)
            val saved = store.listAll()
            assertEquals(1, saved.size)
            assertEquals("xl_eichhornia_crassipes", saved[0].entryId)
            assertEquals("兴隆湖东岸栈道03", saved[0].locationLabel)
            assertTrue(store.exportCsvFile("兴隆湖").readText(Charsets.UTF_8).contains("凤眼莲"))
        }
    }

    @Test
    fun e2e_signOcrModeExtractsNameplateAndRestrainsUnknown() {
        FieldAgentServiceLocator.overrideVisionBackend = object : VisionInferenceBackend {
            override val backendLabel = "MiniCPM-V-4.7-1B (E2E)"
            override fun isReady() = true
            override suspend fun inferWithImage(
                imageBytes: ByteArray,
                prompt: String,
                sliceCap: Int,
                maxTokens: Int,
            ): String = """
                {
                  "category": "其他",
                  "visual_features": ["不锈钢垃圾桶"],
                  "habitat": "公园步道",
                  "detected_text": "",
                  "anomaly_signs": "无",
                  "image_clarity": "CLEAR",
                  "confidence": 0.30,
                  "initial_guess": "杂物"
                }
            """.trimIndent()
        }
        FieldAgentServiceLocator.overrideOcrBackend = object : OcrInferenceBackend {
            override fun isReady() = true
            override suspend fun recognizeText(imageBytes: ByteArray): String =
                "水杉\nMetasequoia glyptostroboides\n兴隆湖保育区 08号"
        }

        val resultIntent = Intent().apply {
            data = testPhotoUri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intents.intending(hasAction(Intent.ACTION_GET_CONTENT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, resultIntent))

        ActivityScenario.launch(FieldAgentActivity::class.java).use {
            onView(withId(R.id.btn_pick_gallery)).perform(scrollTo(), click())
            waitForViewText(R.id.tv_verdict_badge, "照片已就绪")

            // 1. Test unknown restraint in AUTO_INSPECT mode
            onView(withId(R.id.btn_run_agent)).perform(scrollTo(), click())
            waitForViewText(R.id.tv_verdict_badge, "待专家复核")

            // 2. Switch to SIGN_OCR mode -> extract plaque text & match 水杉
            onView(withId(R.id.btn_mode_ocr)).perform(scrollTo(), click())
            onView(withId(R.id.btn_run_agent)).perform(scrollTo(), click())
            waitForViewText(R.id.tv_verdict_badge, "水杉")
            onView(withId(R.id.tv_decision_details)).check(matches(withText(containsString("Metasequoia"))))
        }
    }

    private fun waitForViewText(viewId: Int, expectedSubstring: String, timeoutMs: Long = 8_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var lastError: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(viewId)).check(matches(withText(containsString(expectedSubstring))))
                return
            } catch (t: Throwable) {
                lastError = t
                Thread.sleep(100L)
            }
        }
        throw AssertionError("Timed out waiting for view text '$expectedSubstring'", lastError)
    }
}
