package com.winlator.cmod.surrounddead

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.StringUtils
import com.winlator.cmod.core.WineInfo
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import org.json.JSONObject
import java.io.File

/**
 * Creates and maintains the single locked SurrounDead container and its shortcut.
 *
 * Fixed profile (Snapdragon 8 Gen 3 / Adreno 750 + Unreal Engine 5):
 * Proton ARM64EC + FEXCore (PERFORMANCE preset) + "wrapper" graphics driver (Turnip)
 * + dxvk+vkd3d. `-dx11` is only a launch argument; the wrapper stack stays the same.
 */
object SurroundBootstrap {
    private const val TAG = "SurroundBootstrap"
    const val CONTAINER_NAME = "SurrounDead"

    /** Calls [callback] on the main thread with the ready container, or null on failure. */
    fun ensureContainer(context: Context, gameDir: File, callback: (Container?) -> Unit) {
        val manager = ContainerManager(context)
        val existing = manager.getContainerById(SurroundConfig.containerId(context))
        if (existing != null) {
            applyLockedProfile(context, existing, gameDir)
            callback(existing)
            return
        }

        val contents = ContentsManager(context).apply { syncContents() }
        val wine = WineInfo.fromIdentifier(context, contents, WineInfo.MAIN_WINE_VERSION.identifier())
        if (wine.path.isNullOrBlank()) {
            Log.e(TAG, "Proton ARM64EC is not installed yet")
            callback(null)
            return
        }

        manager.createContainerAsync(buildContainerJson(gameDir), contents) { created ->
            if (created == null) {
                callback(null)
            } else {
                SurroundConfig.setContainerId(context, created.id)
                applyLockedProfile(context, created, gameDir)
                callback(created)
            }
        }
    }

    private fun gameDrives(gameDir: File): String =
        SurroundConfig.GAME_DRIVE_LETTER + ":" + gameDir.absolutePath + Container.DEFAULT_DRIVES

    private fun buildContainerJson(gameDir: File): JSONObject = JSONObject().apply {
        put("name", CONTAINER_NAME)
        put("screenSize", Container.DEFAULT_SCREEN_SIZE)
        put("envVars", cleanContainerEnvironment(Container.DEFAULT_ENV_VARS))
        // Snapdragon 8 Gen 3 has 8 cores (1 prime + 5 performance + 2 efficiency).
        put("cpuList", "0,1,2,3,4,5,6,7")
        put("cpuListWoW64", "0,1,2,3,4,5,6,7")
        put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER)          // "wrapper" (Turnip)
        put("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG)
        put("dxwrapper", Container.DEFAULT_DXWRAPPER)                      // "dxvk+vkd3d"
        put("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG)
        put("audioDriver", Container.DEFAULT_AUDIO_DRIVER)
        put("emulator", "FEXCore")
        put("fexcorePreset", FEXCorePreset.PERFORMANCE)
        put("box64Preset", Box64Preset.PERFORMANCE)                        // only used for 32-bit WoW64
        put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
        put("drives", gameDrives(gameDir))
        put("showFPS", false)
        put("wineVersion", WineInfo.MAIN_WINE_VERSION.identifier())
        put("extraData", JSONObject().put("hudMode", "0").put("autoMesaGlVersionOverride", "0"))
    }

    /**
     * Re-asserts the locked settings, remaps the game drive and rewrites the shortcut.
     * Called on every Play so the profile stays locked even if the container was edited elsewhere.
     */
    fun applyLockedProfile(context: Context, container: Container, gameDir: File) {
        container.setEmulator("FEXCore")
        container.setFEXCorePreset(FEXCorePreset.PERFORMANCE)
        container.setBox64Preset(Box64Preset.PERFORMANCE)
        container.setGraphicsDriver(Container.DEFAULT_GRAPHICS_DRIVER)
        container.setGraphicsDriverConfig(Container.DEFAULT_GRAPHICSDRIVERCONFIG)
        container.setDXWrapper(Container.DEFAULT_DXWRAPPER)
        container.setDXWrapperConfig(Container.DEFAULT_DXWRAPPERCONFIG)
        container.setDrives(gameDrives(gameDir))
        container.saveData()
        writeShortcut(context, container)
    }

    /**
     * Writes `<container>/Desktop/SurrounDead.desktop`. It is rewritten on every launch on purpose:
     * Shortcut snapshots container settings into the file on first load, and rewriting keeps
     * the shortcut in sync with the locked profile.
     */
    fun writeShortcut(context: Context, container: Container): File {
        val desktopDir = container.desktopDir.also { it.mkdirs() }
        val file = File(desktopDir, SurroundConfig.SHORTCUT_FILE_NAME)
        val winePrefix = File(container.rootDir, ".wine").path
        val body = buildString {
            append("[Desktop Entry]\n")
            append("Name=SurrounDead\n")
            append("Exec=env WINEPREFIX=\"").append(winePrefix).append("\" wine ")
                .append(StringUtils.escapeFileDOSPath(SurroundConfig.exeDosPath)).append('\n')
            append("Type=Application\n")
            append("container_id:").append(container.id).append('\n')
            append("\n[Extra Data]\n")
            if (SurroundConfig.isDx11(context)) append("execArgs=-dx11\n")
        }
        FileUtils.writeString(file, body)
        return file
    }
}
