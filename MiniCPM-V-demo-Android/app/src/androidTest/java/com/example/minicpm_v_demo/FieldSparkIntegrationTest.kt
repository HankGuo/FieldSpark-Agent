package com.example.minicpm_v_demo

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.minicpm_v_demo.field.DecisionVerdict
import com.example.minicpm_v_demo.field.FpackInstaller
import com.example.minicpm_v_demo.field.InspectionMode
import com.example.minicpm_v_demo.field.PatrolLedgerRecord
import com.example.minicpm_v_demo.field.PatrolLedgerStore
import com.example.minicpm_v_demo.field.ReferenceCardRenderer
import com.example.minicpm_v_demo.field.SopLevel
import com.example.minicpm_v_demo.field.SqliteKnowledgeRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Android instrumentation integration tests exercising real OS SQLite, APK asset unpacking,
 * Zip-Slip defense, Canvas specimen rendering, FileProvider exports, and native JNI initialization.
 */
@RunWith(AndroidJUnit4::class)
class FieldSparkIntegrationTest {

    private fun appContext() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun fpackInstaller_unpacksBuiltInPacksAndQueriesRealSqlite() {
        val ctx = appContext()
        val packs = FpackInstaller.ensureBuiltInPacksInstalled(ctx)
        assertTrue("Expected at least 2 built-in packs", packs.size >= 2)

        val xinglong = packs.firstOrNull { it.manifest.packId == "xinglong_lake_wetland_v1" }
        assertNotNull(xinglong)
        assertEquals(18, xinglong!!.manifest.entryCount)

        val repo = SqliteKnowledgeRepository(xinglong)
        val snailHits = repo.search("岸坡 粉红色 卵块 福寿螺", limit = 3)
        assertTrue(snailHits.isNotEmpty())
        assertEquals("xl_pomacea_canaliculata", snailHits.first().entry.id)

        val metasequoiaHits = repo.search("水杉 对生 针叶 砖红色", limit = 3)
        assertTrue(metasequoiaHits.isNotEmpty())
        assertEquals("xl_metasequoia", metasequoiaHits.first().entry.id)

        // Render high-DPI specimen card bitmap from real DB entry
        val bmp = ReferenceCardRenderer.loadOrRenderReferenceBitmap(metasequoiaHits.first().entry)
        assertTrue(bmp.width >= 400 && bmp.height >= 300)
        bmp.recycle()

        // Cross-domain switch to Geology pack
        val geo = packs.firstOrNull { it.manifest.packId == "field_geology_basics_v1" }
        assertNotNull(geo)
        repo.switchPack(geo)
        val basaltHits = repo.search("黑灰色 气孔 隐晶质", limit = 2)
        assertTrue(basaltHits.isNotEmpty())
        assertEquals("geo_basalt", basaltHits.first().entry.id)
    }

    @Test
    fun fpackInstaller_blocksZipSlipTraversal() {
        val ctx = appContext()
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        var blocked = false
        try {
            FpackInstaller.installFromStream(ctx, ByteArrayInputStream(baos.toByteArray()))
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Zip-Slip path traversal must throw SecurityException", blocked)
    }

    @Test
    fun ledgerStore_persistsRecordsAndExportsViaFileProvider() {
        val ctx = appContext()
        val store = PatrolLedgerStore(ctx, dbName = "test_field_ledger.db")
        store.clearAll()

        val photoPath = store.savePhotoBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()), "test")
        assertTrue(File(photoPath).isFile)

        val id = store.insert(
            PatrolLedgerRecord(
                createdAtIso = "2026-11-29 15:00:00",
                packId = "xinglong_lake_wetland_v1",
                packTitle = "兴隆湖包",
                mode = InspectionMode.AUTO_INSPECT,
                verdict = DecisionVerdict.CONFIRMED,
                entryId = "xl_typha_orientalis",
                targetName = "香蒲",
                scientificName = "Typha orientalis",
                category = "挺水植物",
                confidence = 0.89,
                locationLabel = "兴隆湖西岸浅滩",
                latitude = 30.401,
                longitude = 104.069,
                altitude = 463.5,
                sopLevel = SopLevel.ROUTINE,
                sopAction = "常规记录",
                reasoning = "棕色圆柱状果穗",
                ocrText = "",
                humanConfirmation = "",
                primaryPhotoPath = photoPath,
                offlineMode = true,
            )
        )
        assertTrue(id > 0)
        assertEquals(1, store.count())

        val csvFile = store.exportCsvFile("兴隆湖包")
        val mdFile = store.exportMarkdownFile("兴隆湖包")
        assertTrue(csvFile.readText(Charsets.UTF_8).contains("香蒲"))
        assertTrue(mdFile.readText(Charsets.UTF_8).contains("兴隆湖西岸浅滩"))

        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", csvFile)
        assertNotNull(uri)

        store.clearAll()
        csvFile.delete()
        mdFile.delete()
        File(photoPath).delete()
    }

    @Test
    fun nativeLlamaEngine_loadsSharedLibraryAndReportsSystemInfo() = runBlocking {
        val ctx = appContext()
        val engine = LlamaEngine.getInstance(ctx)
        val settled = withTimeout(25_000L) {
            engine.state.first { it is LlamaState.Initialized || it is LlamaState.ModelReady || it is LlamaState.Error }
        }
        assertTrue("Native LlamaEngine failed to initialize: $settled", settled !is LlamaState.Error)
    }
}
