package com.winlator.cmod.surrounddead

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.winlator.cmod.MainActivity
import com.winlator.cmod.OnboardingActivity
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.container.Container
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.xenvironment.ImageFs
import com.winlator.cmod.xenvironment.ImageFsInstaller
import java.io.File

/**
 * "SurrounDead Mobile" hub: the launcher screen of the single-game wrapper.
 * The stock multi-container UI (MainActivity) stays reachable through the Advanced link.
 */
class SurroundHubActivity : AppCompatActivity() {
    private var gameDirPath by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)

    private val pickGameFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            if (uri != null) onFolderPicked(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // First run: the existing onboarding installs the ImageFS and Proton runtime.
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        if (!prefs.getBoolean(OnboardingActivity.PREF_ONBOARDING_COMPLETE, false)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        // After an app update the ImageFS may need a refresh; the stock activity handles that.
        val imageFs = ImageFs.find(this)
        if (!imageFs.isValid || imageFs.version < ImageFsInstaller.LATEST_VERSION.toInt()) {
            Toast.makeText(this, "Updating the Wine runtime…", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
            return
        }

        gameDirPath = SurroundConfig.gameDir(this)?.takeIf { SurroundConfig.isValidGameDir(it) }?.absolutePath

        setContent {
            WinZTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    HubScreen()
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun HubScreen() {
        val ready = gameDirPath != null
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("SurrounDead Mobile", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                text = gameDirPath ?: "No game folder selected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            Button(
                onClick = ::onPlay,
                enabled = ready && !busy,
                modifier = Modifier.fillMaxWidth().height(64.dp)
            ) {
                Text(if (busy) "Preparing… (first launch takes a while)" else "Play", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { pickGameFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                Text("Game Folder")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = ::openMods, modifier = Modifier.fillMaxWidth()) {
                Text("Mods")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { comingSoon("Performance Tweaks") }, modifier = Modifier.fillMaxWidth()) {
                Text("Performance Tweaks")
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { startActivity(Intent(this@SurroundHubActivity, MainActivity::class.java)) }) {
                Text("Advanced (full Winlator UI)")
            }
        }
    }

    private fun openMods() {
        if (gameDirPath == null) {
            Toast.makeText(this, "Select your SurrounDead game folder first.", Toast.LENGTH_LONG).show()
            return
        }
        startActivity(Intent(this, ModManagerActivity::class.java))
    }

    private fun comingSoon(name: String) {
        Toast.makeText(this, "$name arrives in the next milestone", Toast.LENGTH_SHORT).show()
    }

    private fun onFolderPicked(uri: Uri) {
        val path = FileUtils.getFilePathFromUri(this, uri)
        val root = path?.let { SurroundConfig.resolveGameRoot(File(it)) }
        when {
            root == null ->
                Toast.makeText(
                    this,
                    "That folder doesn't contain SurrounDead/Binaries/Win64/SurrounDead-Win64-Shipping.exe " +
                        "(only internal storage folders are supported).",
                    Toast.LENGTH_LONG
                ).show()
            root.absolutePath.contains(':') ->
                Toast.makeText(this, "Folder paths containing ':' are not supported.", Toast.LENGTH_LONG).show()
            else -> {
                SurroundConfig.setGameDir(this, root)
                gameDirPath = root.absolutePath
            }
        }
    }

    private fun onPlay() {
        if (busy) return
        val dir = SurroundConfig.gameDir(this)
        if (!SurroundConfig.isValidGameDir(dir) || dir == null) {
            gameDirPath = null
            Toast.makeText(this, "Select your SurrounDead game folder first.", Toast.LENGTH_LONG).show()
            return
        }
        if (!SurroundPermissions.ensureAllFilesAccess(this)) return
        busy = true
        SurroundBootstrap.ensureContainer(this, dir) { container ->
            busy = false
            if (container == null) {
                Toast.makeText(this, "Could not prepare the SurrounDead container.", Toast.LENGTH_LONG).show()
            } else {
                launchGame(container)
            }
        }
    }

    private fun launchGame(container: Container) {
        val shortcut = File(container.desktopDir, SurroundConfig.SHORTCUT_FILE_NAME)
        startActivity(
            Intent(this, XServerDisplayActivity::class.java)
                .putExtra("container_id", container.id)
                .putExtra("shortcut_path", shortcut.path)
                .putExtra("shortcut_name", "SurrounDead")
        )
    }
}
