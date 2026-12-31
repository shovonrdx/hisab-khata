package com.hisabkhata.app

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {
    // Manifest hosted in the GitHub repo (update this file when releasing new version)
    const val MANIFEST_URL =
        "https://raw.githubusercontent.com/shovonrdx/hisab-khata/main/update.json"

    data class Manifest(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val changelog: String
    )

    suspend fun check(): Result<Manifest?> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "HisabKhata-Updater")
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code !in 200..299) return@withContext Result.failure(Exception("HTTP $code"))
            val json = JSONObject(body)
            val manifest = Manifest(
                versionCode = json.optInt("versionCode", 0),
                versionName = json.optString("versionName", ""),
                apkUrl = json.optString("apkUrl", ""),
                changelog = json.optString("changelog", "")
            )
            val current = BuildConfig.VERSION_CODE
            if (manifest.versionCode > current && manifest.apkUrl.startsWith("https://")) {
                Result.success(manifest)
            } else {
                Result.success(null)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun canInstall(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun downloadAndInstall(context: Context, manifest: Manifest) {
        try {
            val fileName = "HisabKhata-${manifest.versionName}.apk"
            val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
            val dest = File(downloadsDir, fileName)
            if (dest.exists()) dest.delete()

            val request = DownloadManager.Request(Uri.parse(manifest.apkUrl))
                .setTitle("হিসাব খাতা আপডেট ${manifest.versionName}")
                .setDescription("নতুন ভার্সন ডাউনলোড হচ্ছে...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationUri(Uri.fromFile(dest))
                .setMimeType("application/vnd.android.package-archive")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = dm.enqueue(request)
            Toast.makeText(context, "আপডেট ডাউনলোড শুরু হয়েছে...", Toast.LENGTH_SHORT).show()

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                    if (id != downloadId) return
                    try { ctx.unregisterReceiver(this) } catch (_: Exception) {}
                    val uri = runCatching { dm.getUriForDownloadedFile(downloadId) }.getOrNull()
                    installApk(ctx, dest, uri)
                }
            }
            val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
        } catch (e: Exception) {
            Toast.makeText(context, "আপডেট ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(manifest.apkUrl)))
            } catch (_: Exception) {}
        }
    }

    private fun installApk(context: Context, file: File, downloadUri: Uri?) {
        try {
            val uri = if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                downloadUri ?: return
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "ইনস্টল শুরু করা যায়নি: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
