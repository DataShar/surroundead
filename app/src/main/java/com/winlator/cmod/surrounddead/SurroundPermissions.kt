package com.winlator.cmod.surrounddead

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast

object SurroundPermissions {
    /** Returns true when plain File access to shared storage works; otherwise opens the settings page. */
    fun ensureAllFilesAccess(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) return true
        Toast.makeText(activity, "Allow access to all files, then try again.", Toast.LENGTH_LONG).show()
        activity.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${activity.packageName}"))
        )
        return false
    }
}
