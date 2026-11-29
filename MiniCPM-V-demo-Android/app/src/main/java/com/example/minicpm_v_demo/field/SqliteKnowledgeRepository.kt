package com.example.minicpm_v_demo.field

import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import java.io.File

/**
 * Queries an installed .fpack kb.db using pre-indexed CJK/ASCII weighted tokens
 * stored in standard B-Tree SQLite tables (zero dependency on optional FTS5).
 */
class SqliteKnowledgeRepository(
    private var activePack: InstalledKnowledgePack?,
) : KnowledgeSearchEngine {

    fun switchPack(pack: InstalledKnowledgePack?) {
        activePack = pack
    }

    fun currentPack(): InstalledKnowledgePack? = activePack

    override fun currentManifest(): KnowledgePackManifest? = activePack?.manifest

    override fun search(query: String, limit: Int): List<RetrievedCandidate> {
        val pack = activePack ?: return emptyList()
        val dbFile = File(pack.dbPath)
        if (!dbFile.isFile) return emptyList()

        val tokens = ChineseTokenizer.tokenize(query).take(48)
        if (tokens.isEmpty()) return emptyList()

        val scores = HashMap<String, Double>()
        val hitTokens = HashMap<String, MutableList<String>>()

        val db = SQLiteDatabase.openDatabase(pack.dbPath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            val placeholders = tokens.joinToString(",") { "?" }
            db.rawQuery(
                "SELECT entry_id, token, weight FROM entry_tokens WHERE token IN ($placeholders)",
                tokens.toTypedArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val entryId = cursor.getString(0)
                    val token = cursor.getString(1)
                    val weight = cursor.getDouble(2)
                    // Reward longer/more-specific token matches slightly higher than single characters.
                    val lenBoost = if (token.length >= 3) 1.35 else 1.0
                    scores[entryId] = (scores[entryId] ?: 0.0) + weight * lenBoost
                    val list = hitTokens.getOrPut(entryId) { mutableListOf() }
                    if (list.size < 8 && token !in list) list += token
                }
            }

            if (scores.isEmpty()) {
                return emptyList()
            }

            val topIds = scores.entries
                .sortedByDescending { it.value }
                .take(limit.coerceAtLeast(1))

            val results = mutableListOf<RetrievedCandidate>()
            for ((entryId, score) in topIds) {
                val entry = readEntryById(db, pack.dirPath, entryId) ?: continue
                results += RetrievedCandidate(
                    entry = entry,
                    score = score,
                    matchedTokens = hitTokens[entryId]?.toList().orEmpty(),
                )
            }
            results
        } finally {
            db.close()
        }
    }

    override fun findById(entryId: String): KnowledgeEntry? {
        val pack = activePack ?: return null
        val dbFile = File(pack.dbPath)
        if (!dbFile.isFile) return null
        val db = SQLiteDatabase.openDatabase(pack.dbPath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            readEntryById(db, pack.dirPath, entryId)
        } finally {
            db.close()
        }
    }

    fun listAllEntries(): List<KnowledgeEntry> {
        val pack = activePack ?: return emptyList()
        val dbFile = File(pack.dbPath)
        if (!dbFile.isFile) return emptyList()
        val db = SQLiteDatabase.openDatabase(pack.dbPath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            val list = mutableListOf<KnowledgeEntry>()
            db.rawQuery(
                """
                SELECT id, name, scientific_name, category, keywords, visual_cues,
                       habitat, distinguish_rules, recheck_prompt, confirm_choices_json,
                       sop_level, sop_action, required_fields_json, thumb_rel_path
                FROM entries ORDER BY rowid ASC
                """.trimIndent(),
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    list += cursorToEntry(c, pack.dirPath)
                }
            }
            list
        } finally {
            db.close()
        }
    }

    private fun readEntryById(
        db: SQLiteDatabase,
        packDir: String,
        entryId: String,
    ): KnowledgeEntry? {
        db.rawQuery(
            """
            SELECT id, name, scientific_name, category, keywords, visual_cues,
                   habitat, distinguish_rules, recheck_prompt, confirm_choices_json,
                   sop_level, sop_action, required_fields_json, thumb_rel_path
            FROM entries WHERE id = ? LIMIT 1
            """.trimIndent(),
            arrayOf(entryId),
        ).use { c ->
            return if (c.moveToFirst()) cursorToEntry(c, packDir) else null
        }
    }

    private fun cursorToEntry(c: android.database.Cursor, packDir: String): KnowledgeEntry {
        val thumbRel = c.getString(13).orEmpty()
        val thumbAbs = if (thumbRel.isNotBlank()) {
            File(packDir, thumbRel).takeIf { it.isFile }?.absolutePath
        } else {
            null
        }
        return KnowledgeEntry(
            id = c.getString(0),
            name = c.getString(1),
            scientificName = c.getString(2).orEmpty(),
            category = c.getString(3),
            keywords = c.getString(4).orEmpty(),
            visualCues = c.getString(5),
            habitat = c.getString(6).orEmpty(),
            distinguishRules = c.getString(7),
            recheckPrompt = c.getString(8),
            confirmChoices = parseJsonStringList(c.getString(9)),
            sopLevel = SopLevel.fromWire(c.getString(10)),
            sopAction = c.getString(11).orEmpty(),
            requiredFields = parseJsonStringList(c.getString(12)),
            thumbRelPath = thumbRel,
            thumbAbsPath = thumbAbs,
        )
    }

    private fun parseJsonStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                arr.optString(idx).trim().takeIf { it.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
    }
}
