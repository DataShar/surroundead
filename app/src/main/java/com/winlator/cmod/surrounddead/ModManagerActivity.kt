package com.winlator.cmod.surrounddead

import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.winlator.cmod.ui.theme.WinZTheme
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Lists, imports, toggles and deletes .pak mods in `<GameDir>/SurrounDead/Content/Paks/~mods`. */
class ModManagerActivity : AppCompatActivity() {
    private lateinit var repository: PakModRepository
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val mods = mutableStateListOf<PakMod>()
    private var busy by mutableStateOf(false)
    private var pendingDelete by mutableStateOf<PakMod?>(null)

    private val pickPaks =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
            if (uris.isNotEmpty()) importAll(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gameDir = SurroundConfig.gameDir(this)
        if (gameDir == null || !SurroundConfig.isValidGameDir(gameDir)) {
            Toast.makeText(this, "Select your SurrounDead game folder first.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (!SurroundPermissions.ensureAllFilesAccess(this)) {
            finish()
            return
        }
        repository = PakModRepository(this, gameDir)
        refresh()

        setContent {
            WinZTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ModsScreen()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    @Composable
    private fun ModsScreen() {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { finish() }) { Text("Back") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { pickPaks.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(if (busy) "Working…" else "Import .pak")
                }
            }
            Text("Mods", style = MaterialTheme.typography.headlineMedium)
            Text(
                repository.modsDir.path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            if (mods.isEmpty()) {
                Text("No mods installed yet. Tap Import .pak to add one.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(mods, key = { it.file.name }) { mod -> ModRow(mod) }
                }
            }
        }

        pendingDelete?.let { mod ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("Delete mod?") },
                text = { Text("${mod.name} will be removed from the game folder.") },
                confirmButton = {
                    TextButton(onClick = { pendingDelete = null; delete(mod) }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
            )
        }
    }

    @Composable
    private fun ModRow(mod: PakMod) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(mod.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    Formatter.formatShortFileSize(this@ModManagerActivity, mod.sizeBytes) +
                        if (mod.enabled) "" else " · disabled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = mod.enabled, enabled = !busy, onCheckedChange = { toggle(mod, it) })
            IconButton(onClick = { pendingDelete = mod }, enabled = !busy) {
                Icon(Icons.Default.Delete, contentDescription = "Delete ${mod.name}")
            }
        }
    }

    private fun refresh() {
        io.execute {
            val list = repository.list()
            runOnUiThread { mods.clear(); mods.addAll(list) }
        }
    }

    private fun importAll(uris: List<Uri>) {
        busy = true
        io.execute {
            var imported = 0
            val errors = mutableListOf<String>()
            for (uri in uris) {
                try { repository.import(uri); imported++ }
                catch (e: Exception) { errors += e.message ?: "Import failed" }
            }
            val list = repository.list()
            runOnUiThread {
                mods.clear(); mods.addAll(list)
                busy = false
                val msg = buildString {
                    if (imported > 0) append("Imported $imported mod(s). ")
                    if (errors.isNotEmpty()) append(errors.first())
                }
                if (msg.isNotBlank()) Toast.makeText(this, msg.trim(), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun toggle(mod: PakMod, enabled: Boolean) {
        busy = true
        io.execute {
            val ok = repository.setEnabled(mod, enabled)
            val list = repository.list()
            runOnUiThread {
                mods.clear(); mods.addAll(list)
                busy = false
                if (!ok) Toast.makeText(this, "Could not rename ${mod.name}.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun delete(mod: PakMod) {
        busy = true
        io.execute {
            val ok = repository.delete(mod)
            val list = repository.list()
            runOnUiThread {
                mods.clear(); mods.addAll(list)
                busy = false
                if (!ok) Toast.makeText(this, "Could not delete ${mod.name}.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
