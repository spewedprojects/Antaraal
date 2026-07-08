package com.gratus.usagepeek

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.gratus.usagepeek.data.UsageDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object DatabaseExporter {
    fun exportDatabase(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                UsageDb.get(context).dao().checkpointDb(
                    androidx.sqlite.db.SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)")
                )
            } catch (e: Exception) {
                // ignore
            }

            val src = context.getDatabasePath("usagepeek.db")
            if (!src.exists()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Database not found", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(System.currentTimeMillis())
            val fileName = "usagepeek_$stamp.db"

            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Files.FileColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.Files.FileColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Files.FileColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/UsagePeekExports")
                    put(MediaStore.Files.FileColumns.IS_PENDING, 1)
                }

                val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        src.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Files.FileColumns.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Saved to Documents/UsagePeekExports", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    if (context is Activity) {
                        withContext(Dispatchers.Main) {
                            ActivityCompat.requestPermissions(
                                context as Activity,
                                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                                101
                            )
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Storage permission required", Toast.LENGTH_LONG).show()
                        }
                    }
                    return@launch
                }
                val destDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "UsagePeekExports").apply { mkdirs() }
                val dest = File(destDir, fileName)
                src.inputStream().use { it.copyTo(dest.outputStream()) }

                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Saved to ${dest.relativeTo(Environment.getExternalStorageDirectory())}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
