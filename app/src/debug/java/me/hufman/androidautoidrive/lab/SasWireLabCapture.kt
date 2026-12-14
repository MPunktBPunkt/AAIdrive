package me.hufman.androidautoidrive.lab

import android.content.Context
import me.hufman.androidautoidrive.BuildConfig
import me.hufman.androidautoidrive.security.SasWireLog
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Persists last SAS wire PKCS#7 bundles and a small journal for SFTP upload (labdbg).
 */
class SasWireLabCapture(context: Context) : SasWireLog.LabCapture {
    private val appContext = context.applicationContext
    val directory: File = appContext.filesDir.resolve("lab/sas-wire")

    private val journalFile: File
        get() = directory.resolve("sas-wire-journal.jsonl")

    override fun onBundle(phase: String, label: String, bytes: ByteArray?) {
        directory.mkdirs()
        appendJournal(
            JSONObject()
                .put("type", "bundle")
                .put("phase", phase)
                .put("label", label)
                .put("empty", bytes == null || bytes.isEmpty())
                .put("bytes", bytes?.size ?: 0),
        )
        if (bytes == null || bytes.isEmpty()) {
            return
        }
        val safeLabel = label.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        directory.resolve("bundle-$safeLabel.p7b").writeBytes(bytes)
        directory.resolve("last-wire-bundle.p7b").writeBytes(bytes)
    }

    override fun onChallenge(phase: String, challenge: ByteArray?) {
        directory.mkdirs()
        val len = challenge?.size ?: 0
        appendJournal(
            JSONObject()
                .put("type", "challenge")
                .put("phase", phase)
                .put("len", len)
                .put("ok", len == 16)
                .put("hex", challenge?.toHex() ?: ""),
        )
        if (challenge != null && challenge.isNotEmpty()) {
            directory.resolve("last-challenge.bin").writeBytes(challenge)
        }
    }

    override fun onSignResponse(phase: String, response: ByteArray?) {
        directory.mkdirs()
        val len = response?.size ?: 0
        appendJournal(
            JSONObject()
                .put("type", "sign_response")
                .put("phase", phase)
                .put("len", len)
                .put("hex", response?.toHex() ?: ""),
        )
        if (response != null && response.isNotEmpty()) {
            directory.resolve("last-sign-response.bin").writeBytes(response)
        }
    }

    override fun onContext(phase: String, installPackage: String, oemPackage: String) {
        directory.mkdirs()
        val manifest = JSONObject()
            .put("installPackage", installPackage)
            .put("oemSecurityPackage", oemPackage)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("applicationId", BuildConfig.APPLICATION_ID)
            .put("capturedAt", isoNow())
        directory.resolve("manifest.json").writeText(manifest.toString(2))
        appendJournal(
            JSONObject()
                .put("type", "context")
                .put("phase", phase)
                .put("installPackage", installPackage)
                .put("oemSecurityPackage", oemPackage),
        )
    }

    fun refreshManifestNote(note: String) {
        val file = directory.resolve("manifest.json")
        if (!file.isFile) {
            return
        }
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return
        json.put("uploadNote", note)
        json.put("updatedAt", isoNow())
        file.writeText(json.toString(2))
    }

    fun relativeFiles(): List<String> {
        if (!directory.isDirectory) {
            return emptyList()
        }
        return directory.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
    }

    fun hasPayload(): Boolean {
        return directory.resolve("last-wire-bundle.p7b").isFile ||
            journalFile.length() > 0L
    }

    private fun appendJournal(event: JSONObject) {
        val line = event.put("ts", isoNow()).toString()
        journalFile.appendText("$line\n")
    }

    private fun isoNow(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    companion object {
        fun inboxRemoteDir(stamp: String): String = "idrive-lab/inbox/aaidrive-sas-$stamp"

        fun uploadStamp(): String {
            val format = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date())
        }
    }
}