package com.example.minicpm_v_demo.field

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local SQLite persistence for field patrol ledger records and exported CSV/MD reports.
 */
class PatrolLedgerStore(
    private val context: Context,
    dbName: String = "field_ledger.db",
) : SQLiteOpenHelper(context.applicationContext, dbName, null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ledger_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at_iso TEXT NOT NULL,
                pack_id TEXT NOT NULL,
                pack_title TEXT NOT NULL,
                mode TEXT NOT NULL,
                verdict TEXT NOT NULL,
                entry_id TEXT NOT NULL,
                target_name TEXT NOT NULL,
                scientific_name TEXT NOT NULL,
                category TEXT NOT NULL,
                confidence REAL NOT NULL,
                location_label TEXT NOT NULL,
                latitude REAL,
                longitude REAL,
                altitude REAL,
                sop_level TEXT NOT NULL,
                sop_action TEXT NOT NULL,
                reasoning TEXT NOT NULL,
                ocr_text TEXT NOT NULL,
                human_confirmation TEXT NOT NULL,
                primary_photo_path TEXT NOT NULL,
                recheck_photo_path TEXT NOT NULL,
                offline_mode INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun insert(record: PatrolLedgerRecord): Long {
        val cv = ContentValues().apply {
            put("created_at_iso", record.createdAtIso)
            put("pack_id", record.packId)
            put("pack_title", record.packTitle)
            put("mode", record.mode.name)
            put("verdict", record.verdict.name)
            put("entry_id", record.entryId)
            put("target_name", record.targetName)
            put("scientific_name", record.scientificName)
            put("category", record.category)
            put("confidence", record.confidence)
            put("location_label", record.locationLabel)
            if (record.latitude != null) put("latitude", record.latitude) else putNull("latitude")
            if (record.longitude != null) put("longitude", record.longitude) else putNull("longitude")
            if (record.altitude != null) put("altitude", record.altitude) else putNull("altitude")
            put("sop_level", record.sopLevel.name)
            put("sop_action", record.sopAction)
            put("reasoning", record.reasoning)
            put("ocr_text", record.ocrText)
            put("human_confirmation", record.humanConfirmation)
            put("primary_photo_path", record.primaryPhotoPath)
            put("recheck_photo_path", record.recheckPhotoPath)
            put("offline_mode", if (record.offlineMode) 1 else 0)
        }
        return writableDatabase.insertOrThrow("ledger_records", null, cv)
    }

    fun listAll(): List<PatrolLedgerRecord> {
        val list = mutableListOf<PatrolLedgerRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM ledger_records ORDER BY id DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += PatrolLedgerRecord(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    createdAtIso = c.getString(c.getColumnIndexOrThrow("created_at_iso")),
                    packId = c.getString(c.getColumnIndexOrThrow("pack_id")),
                    packTitle = c.getString(c.getColumnIndexOrThrow("pack_title")),
                    mode = runCatching {
                        InspectionMode.valueOf(c.getString(c.getColumnIndexOrThrow("mode")))
                    }.getOrDefault(InspectionMode.AUTO_INSPECT),
                    verdict = DecisionVerdict.fromWire(c.getString(c.getColumnIndexOrThrow("verdict"))),
                    entryId = c.getString(c.getColumnIndexOrThrow("entry_id")),
                    targetName = c.getString(c.getColumnIndexOrThrow("target_name")),
                    scientificName = c.getString(c.getColumnIndexOrThrow("scientific_name")),
                    category = c.getString(c.getColumnIndexOrThrow("category")),
                    confidence = c.getDouble(c.getColumnIndexOrThrow("confidence")),
                    locationLabel = c.getString(c.getColumnIndexOrThrow("location_label")),
                    latitude = c.getColumnIndexOrThrow("latitude").let { idx -> if (c.isNull(idx)) null else c.getDouble(idx) },
                    longitude = c.getColumnIndexOrThrow("longitude").let { idx -> if (c.isNull(idx)) null else c.getDouble(idx) },
                    altitude = c.getColumnIndexOrThrow("altitude").let { idx -> if (c.isNull(idx)) null else c.getDouble(idx) },
                    sopLevel = SopLevel.fromWire(c.getString(c.getColumnIndexOrThrow("sop_level"))),
                    sopAction = c.getString(c.getColumnIndexOrThrow("sop_action")),
                    reasoning = c.getString(c.getColumnIndexOrThrow("reasoning")),
                    ocrText = c.getString(c.getColumnIndexOrThrow("ocr_text")),
                    humanConfirmation = c.getString(c.getColumnIndexOrThrow("human_confirmation")),
                    primaryPhotoPath = c.getString(c.getColumnIndexOrThrow("primary_photo_path")),
                    recheckPhotoPath = c.getString(c.getColumnIndexOrThrow("recheck_photo_path")),
                    offlineMode = c.getInt(c.getColumnIndexOrThrow("offline_mode")) != 0,
                )
            }
        }
        return list
    }

    fun count(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM ledger_records", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun clearAll() {
        writableDatabase.delete("ledger_records", null, null)
    }

    fun savePhotoBytes(bytes: ByteArray, prefix: String): String {
        val dir = File(context.filesDir, "field_photos").apply { if (!exists()) mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val file = File(dir, "${prefix}_$stamp.jpg")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun exportCsvFile(packTitle: String): File {
        val dir = File(context.filesDir, "field_exports").apply { if (!exists()) mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "field_ledger_$stamp.csv")
        file.writeText(LedgerExporter.toCsv(listAll()), Charsets.UTF_8)
        return file
    }

    fun exportMarkdownFile(packTitle: String): File {
        val dir = File(context.filesDir, "field_exports").apply { if (!exists()) mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "field_report_$stamp.md")
        file.writeText(LedgerExporter.toMarkdown(listAll(), packTitle), Charsets.UTF_8)
        return file
    }
}
