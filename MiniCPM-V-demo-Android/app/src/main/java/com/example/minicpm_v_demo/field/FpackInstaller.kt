package com.example.minicpm_v_demo.field

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Installs, verifies, lists, and switches portable .fpack knowledge bundles on device.
 * Enforces Zip-Slip path traversal checks and SHA-256 verification of kb.db.
 */
object FpackInstaller {

    private const val PREFS_NAME = "field_pack_prefs"
    private const val KEY_ACTIVE_PACK_ID = "active_pack_id"
    private const val KEY_BUILTIN_METADATA = "builtin_pack_ids"
    private const val PACKS_ROOT_DIR = "fpacks"
    private const val ASSETS_PACKS_DIR = "packs"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun packsRootDir(context: Context): File =
        File(context.filesDir, PACKS_ROOT_DIR).apply { if (!exists()) mkdirs() }

    /** Ensures built-in packs under assets/packs/ are unpacked on first launch. */
    fun ensureBuiltInPacksInstalled(context: Context): List<InstalledKnowledgePack> {
        val builtInIds = prefs(context).getStringSet(KEY_BUILTIN_METADATA, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        val assetNames = runCatching { context.assets.list(ASSETS_PACKS_DIR)?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .filter { it.endsWith(".fpack", ignoreCase = true) || it.endsWith(".zip", ignoreCase = true) }

        val root = packsRootDir(context)
        for (fileName in assetNames) {
            val expectedPackDirHint = fileName.substringBeforeLast(".")
            val installedDir = root.listFiles()?.firstOrNull { dir ->
                dir.isDirectory && File(dir, "manifest.json").isFile && File(dir, "kb.db").isFile &&
                    (dir.name == expectedPackDirHint || readManifestQuietly(File(dir, "manifest.json"))?.packId?.startsWith(expectedPackDirHint.substringBefore("_v")) == true)
            }
            val assetSha = context.assets.open("$ASSETS_PACKS_DIR/$fileName").use { stream ->
                readAssetManifestSha(stream)
            }
            val installedSha = installedDir?.let { readManifestQuietly(File(it, "manifest.json"))?.dbSha256 }
            val needInstall = installedDir == null || (assetSha != null && assetSha != installedSha)
            if (needInstall) {
                context.assets.open("$ASSETS_PACKS_DIR/$fileName").use { stream ->
                    val installed = installFromStream(context, stream, isBuiltIn = true)
                    builtInIds.add(installed.manifest.packId)
                }
            }
        }
        prefs(context).edit().putStringSet(KEY_BUILTIN_METADATA, builtInIds).apply()

        val all = listInstalledPacks(context)
        val active = getActivePackId(context)
        if (active == null || all.none { it.manifest.packId == active }) {
            val preferred = all.firstOrNull { it.manifest.packId.contains("xinglong") } ?: all.firstOrNull()
            if (preferred != null) {
                setActivePackId(context, preferred.manifest.packId)
            }
        }
        return all
    }

    fun installFromStream(
        context: Context,
        inputStream: InputStream,
        isBuiltIn: Boolean = false,
    ): InstalledKnowledgePack {
        val root = packsRootDir(context)
        val staging = File(root, ".staging_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            extractZipSafely(inputStream, staging)
            val manifestFile = File(staging, "manifest.json")
            val dbFile = File(staging, "kb.db")
            require(manifestFile.isFile) { "知识包缺少 manifest.json" }
            require(dbFile.isFile) { "知识包缺少 kb.db" }

            val manifest = parseManifest(manifestFile.readText(Charsets.UTF_8))
            if (manifest.dbSha256.isNotBlank()) {
                val actual = sha256Hex(dbFile)
                require(actual.equals(manifest.dbSha256, ignoreCase = true)) {
                    "知识包 kb.db 校验失败（文件可能损坏）"
                }
            }

            val safeId = sanitizeId(manifest.packId)
            val finalDir = File(root, safeId)
            if (finalDir.exists()) {
                finalDir.deleteRecursively()
            }
            if (!staging.renameTo(finalDir)) {
                staging.copyRecursively(finalDir, overwrite = true)
                staging.deleteRecursively()
            }

            if (isBuiltIn) {
                val builtIns = prefs(context).getStringSet(KEY_BUILTIN_METADATA, emptySet())?.toMutableSet()
                    ?: mutableSetOf()
                builtIns.add(manifest.packId)
                prefs(context).edit().putStringSet(KEY_BUILTIN_METADATA, builtIns).apply()
            }

            return InstalledKnowledgePack(
                manifest = manifest,
                dirPath = finalDir.absolutePath,
                dbPath = File(finalDir, "kb.db").absolutePath,
                builtIn = isBuiltIn,
            )
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
    }

    fun listInstalledPacks(context: Context): List<InstalledKnowledgePack> {
        val root = packsRootDir(context)
        val builtInIds = prefs(context).getStringSet(KEY_BUILTIN_METADATA, emptySet()) ?: emptySet()
        return root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.mapNotNull { dir ->
                val mf = File(dir, "manifest.json")
                val db = File(dir, "kb.db")
                if (!mf.isFile || !db.isFile) return@mapNotNull null
                val manifest = readManifestQuietly(mf) ?: return@mapNotNull null
                InstalledKnowledgePack(
                    manifest = manifest,
                    dirPath = dir.absolutePath,
                    dbPath = db.absolutePath,
                    builtIn = manifest.packId in builtInIds,
                )
            }
            ?.sortedWith(compareByDescending<InstalledKnowledgePack> { it.manifest.packId.contains("xinglong") }.thenBy { it.manifest.title })
            ?: emptyList()
    }

    fun getActivePackId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_PACK_ID, null)

    fun setActivePackId(context: Context, packId: String) {
        prefs(context).edit().putString(KEY_ACTIVE_PACK_ID, packId).apply()
    }

    fun getActivePack(context: Context): InstalledKnowledgePack? {
        val packs = listInstalledPacks(context)
        val activeId = getActivePackId(context)
        return packs.firstOrNull { it.manifest.packId == activeId } ?: packs.firstOrNull()
    }

    fun deletePack(context: Context, packId: String): Boolean {
        val target = listInstalledPacks(context).firstOrNull { it.manifest.packId == packId } ?: return false
        val ok = File(target.dirPath).deleteRecursively()
        if (ok && getActivePackId(context) == packId) {
            listInstalledPacks(context).firstOrNull()?.let { setActivePackId(context, it.manifest.packId) }
        }
        return ok
    }

    internal fun extractZipSafely(inputStream: InputStream, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(inputStream).use { zis ->
            val buf = ByteArray(16 * 1024)
            var entry = readNextEntryGuarded(zis)
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (canonicalOut != canonicalDest && !canonicalOut.startsWith(canonicalDest + File.separator)) {
                    throw SecurityException("Blocked Zip-Slip path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        var read = zis.read(buf)
                        while (read > 0) {
                            fos.write(buf, 0, read)
                            read = zis.read(buf)
                        }
                    }
                }
                zis.closeEntry()
                entry = readNextEntryGuarded(zis)
            }
        }
    }

    private fun readNextEntryGuarded(zis: ZipInputStream) = try {
        zis.nextEntry
    } catch (e: ZipException) {
        if (e.message?.contains("Invalid zip entry path", ignoreCase = true) == true) {
            throw SecurityException("Blocked Zip-Slip path: ${e.message}", e)
        }
        throw e
    }

    private fun readAssetManifestSha(inputStream: InputStream): String? = runCatching {
        ZipInputStream(inputStream).use { zis ->
            var entry = readNextEntryGuarded(zis)
            while (entry != null) {
                if (entry.name == "manifest.json") {
                    val jsonStr = zis.readBytes().toString(Charsets.UTF_8)
                    return@use parseManifest(jsonStr).dbSha256
                }
                zis.closeEntry()
                entry = readNextEntryGuarded(zis)
            }
            null
        }
    }.getOrNull()

    internal fun parseManifest(rawJson: String): KnowledgePackManifest {
        val obj = JSONObject(rawJson)
        val packId = obj.optString("pack_id").trim()
        val title = obj.optString("title").trim()
        require(packId.isNotEmpty() && title.isNotEmpty()) { "Invalid manifest.json: missing pack_id or title" }
        return KnowledgePackManifest(
            packId = packId,
            title = title,
            domain = obj.optString("domain", ""),
            region = obj.optString("region", ""),
            version = obj.optString("version", "1.0.0"),
            createdAt = obj.optString("created_at", ""),
            schemaVersion = obj.optString("schema_version", "1.0"),
            entryCount = obj.optInt("entry_count", 0),
            dbSha256 = obj.optString("db_sha256", ""),
        )
    }

    private fun readManifestQuietly(file: File): KnowledgePackManifest? =
        runCatching { parseManifest(file.readText(Charsets.UTF_8)) }.getOrNull()

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64).ifBlank { "pack" }

    internal fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            var read = ins.read(buf)
            while (read > 0) {
                md.update(buf, 0, read)
                read = ins.read(buf)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
