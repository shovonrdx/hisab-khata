package com.hisabkhata.app

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.client.extensions.android.http.AndroidHttp
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File as DriveFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Handles Google Sign-In and Drive appDataFolder backup/restore.
 *
 * NOTE: For production use you must configure an OAuth 2.0 client ID in
 * Google Cloud Console (package name + SHA-1) and enable the Drive API.
 */
class DriveBackupManager(private val context: Context) {

    companion object {
        private const val BACKUP_FILE_NAME = "hisab_khata_backup.json"
        private const val APP_DATA_FOLDER = "appDataFolder"
    }

    fun getSignInClient(): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DriveScopes.DRIVE_APPDATA))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun getSignInIntent(): Intent = getSignInClient().signInIntent

    fun getSignedInAccount(): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(context)

    fun isSignedIn(): Boolean = getSignedInAccount() != null

    fun signOut(onDone: () -> Unit) {
        getSignInClient().signOut().addOnCompleteListener { onDone() }
    }

    private fun driveService(account: GoogleSignInAccount): Drive {
        val credential = GoogleAccountCredential.usingOAuth2(
            context, listOf(DriveScopes.DRIVE_APPDATA)
        )
        credential.selectedAccount = account.account
        return Drive.Builder(
            AndroidHttp.newCompatibleTransport(),
            GsonFactory.getDefaultInstance(),
            credential
        ).setApplicationName(context.getString(R.string.app_name)).build()
    }

    suspend fun backup(json: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val account = getSignedInAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
            val drive = driveService(account)
            val content = ByteArrayContent("application/json", json.toByteArray(Charsets.UTF_8))

            // Find existing backup file in appDataFolder
            val existing = drive.files().list()
                .setSpaces(APP_DATA_FOLDER)
                .setFields("files(id, name)")
                .setQ("name = '$BACKUP_FILE_NAME' and trashed = false")
                .execute()
                .files
                .firstOrNull()

            if (existing != null) {
                drive.files().update(existing.id, null, content).execute()
            } else {
                val metadata = DriveFile().apply {
                    name = BACKUP_FILE_NAME
                    parents = listOf(APP_DATA_FOLDER)
                }
                drive.files().create(metadata, content).setFields("id").execute()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restore(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val account = getSignedInAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
            val drive = driveService(account)
            val existing = drive.files().list()
                .setSpaces(APP_DATA_FOLDER)
                .setFields("files(id, name)")
                .setQ("name = '$BACKUP_FILE_NAME' and trashed = false")
                .execute()
                .files
                .firstOrNull() ?: return@withContext Result.failure(IllegalStateException("No backup found"))

            val output = ByteArrayOutputStream()
            drive.files().get(existing.id).executeMediaAndDownloadTo(output)
            val json = output.toString(Charsets.UTF_8.name())
            if (json.isBlank()) Result.failure(IllegalStateException("Empty backup"))
            else Result.success(json)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
