package com.winlator.cmod.surrounddead

import android.content.Context
import java.io.File

/**
 * Persistent settings and path rules for the single-game SurrounDead wrapper.
 * Everything SurrounDead-specific lives in this package so upstream merges stay easy.
 */
object SurroundConfig {
    private const val PREFS = "surrounddead"
    private const val KEY_GAME_DIR = "game_dir"
    private const val KEY_CONTAINER_ID = "container_id"
    private const val KEY_DX11 = "launch_dx11"

    /** Wine drive letter the game folder is mapped to. */
    const val GAME_DRIVE_LETTER = "G"
    const val SHORTCUT_FILE_NAME = "SurrounDead.desktop"

    private const val EXE_RELATIVE = "SurrounDead/Binaries/Win64/SurrounDead-Win64-Shipping.exe"
    private const val EXE_RELATIVE_DOS = "SurrounDead\\Binaries\\Win64\\SurrounDead-Win64-Shipping.exe"

    /** Windows-style path of the shipping exe as seen inside the container. */
    val exeDosPath: String get() = "$GAME_DRIVE_LETTER:\\$EXE_RELATIVE_DOS"

    /** `<GameDir>/SurrounDead/Content/Paks` (used by the mod manager in Milestone 2). */
    fun paksDir(gameDir: File) = File(gameDir, "SurrounDead/Content/Paks")

    fun exeFile(gameDir: File) = File(gameDir, EXE_RELATIVE)

    fun isValidGameDir(gameDir: File?): Boolean = gameDir != null && exeFile(gameDir).isFile

    /**
     * The user may pick the outer folder (contains SurrounDead.exe, Engine/, SurrounDead/) or the
     * inner project folder (contains Binaries/). Returns the outer folder, or null if neither fits.
     */
    fun resolveGameRoot(picked: File): File? {
        if (isValidGameDir(picked)) return picked
        val parent = picked.parentFile
        if (parent != null && picked.name.equals("SurrounDead", ignoreCase = true) && isValidGameDir(parent)) return parent
        return null
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun gameDir(context: Context): File? =
        prefs(context).getString(KEY_GAME_DIR, null)?.takeIf { it.isNotBlank() }?.let(::File)

    fun setGameDir(context: Context, dir: File) {
        prefs(context).edit().putString(KEY_GAME_DIR, dir.absolutePath).apply()
    }

    fun containerId(context: Context): Int = prefs(context).getInt(KEY_CONTAINER_ID, 0)

    fun setContainerId(context: Context, id: Int) {
        prefs(context).edit().putInt(KEY_CONTAINER_ID, id).apply()
    }

    /** Optional `-dx11` launch argument. The Tweaks screen (Milestone 3) will expose this toggle. */
    fun isDx11(context: Context): Boolean = prefs(context).getBoolean(KEY_DX11, false)

    fun setDx11(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DX11, enabled).apply()
    }
}
