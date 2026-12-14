package com.winlator.cmod.surrounddead

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

/** One installed mod. [name] always ends in ".pak"; a disabled mod's file is "[name].disabled". */
data class PakMod(val file: File, val name: String, val enabled: Boolean, val sizeBytes: Long)

/**
 * File operations for `<GameDir>/SurrounDead/Content/Paks/~mods`.
 * Uses plain File access (the app holds all-files access); SAF is only used to read picked files.
 */
class PakModRepository(private val context: Context, gameDir: File) {
    val modsDir: File = File(SurroundConfig.paksDir(gameDir), MODS_FOLDER)

    fun list(): List<PakMod> {
        val files = modsDir.listFiles() ?: return emptyList()
        return files.asSequence()
            .filter { it.isFile }
            .mapNotNull { f ->
                val lower = f.name.lowercase()
                when {
                    lower.endsWith(".pak") -> PakMod(f, f.name, true, f.length())
                    lower.endsWith(".pak.disabled") ->
                        PakMod(f, f.name.dropLast(DISABLED_SUFFIX.length), false, f.length())
                    else -> null
                }
            }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    /** Copies one picked .pak into ~mods (created if missing). Returns the stored file name. */
    @Throws(IOException::class)
    fun import(uri: Uri): String {
        val display = queryDisplayName(uri) ?: throw IOException("Unknown file name")
        val safe = sanitize(display)
        if (!safe.lowercase().endsWith(".pak")) throw IOException("$display is not a .pak file")
        if (!modsDir.isDirectory && !modsDir.mkdirs()) throw IOException("Cannot create ${modsDir.path}")

        val target = uniqueTarget(safe)
        val temp = File(modsDir, target.name + ".part")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Cannot open $display")
            if (!temp.renameTo(target)) throw IOException("Cannot move $display into place")
        } finally {
            if (temp.exists()) temp.delete()
        }
        return target.name
    }

    /** Renames between "x.pak" and "x.pak.disabled". Returns false if it could not be done. */
    fun setEnabled(mod: PakMod, enabled: Boolean): Boolean {
        if (mod.enabled == enabled) return true
        val target = File(modsDir, if (enabled) mod.name else mod.name + DISABLED_SUFFIX)
        if (target.exists()) return false
        return mod.file.renameTo(target)
    }

    fun delete(mod: PakMod): Boolean = mod.file.delete()

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment

    private fun sanitize(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        return base.replace(Regex("[^A-Za-z0-9._ +()~\\[\\]-]"), "_").trimStart('.', ' ')
    }

    private fun uniqueTarget(safeName: String): File {
        val stem = safeName.dropLast(".pak".length)
        var n = 0
        while (true) {
            val candidate = if (n == 0) "$stem.pak" else "$stem ($n).pak"
            if (!File(modsDir, candidate).exists() && !File(modsDir, candidate + DISABLED_SUFFIX).exists())
                return File(modsDir, candidate)
            n++
        }
    }

    companion object {
        const val MODS_FOLDER = "~mods"
        private const val DISABLED_SUFFIX = ".disabled"
    }
}
