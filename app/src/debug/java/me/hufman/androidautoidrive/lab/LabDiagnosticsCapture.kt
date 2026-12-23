package me.hufman.androidautoidrive.lab

import android.content.Context
import me.hufman.androidautoidrive.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Persists lab journals and RHMI artifacts under files/lab/ for SFTP upload.
 */
class LabDiagnosticsCapture(context: Context) : LabRemotingLog.Journal {
    private val appContext = context.applicationContext
    val root: File = appContext.filesDir.resolve("lab")

    private val remotingJournal: File
        get() = root.resolve("remoting-journal.jsonl")

    private val screenMirrorJournal: File
        get() = root.resolve("screen-mirror-journal.jsonl")

    private val rhmiDir: File
        get() = root.resolve("rhmi")

    init {
        // Manifest is rewritten on each Lab-Diagnose upload (see [writeManifestForUpload]).
    }

    override fun appendRemoting(event: JSONObject) {
        root.mkdirs()
        remotingJournal.appendText("$event\n")
    }

    override fun appendScreenMirror(event: JSONObject) {
        root.mkdirs()
        screenMirrorJournal.appendText("$event\n")
    }

    override fun storeCapabilities(source: String, capabilities: Map<*, *>) {
        rhmiDir.mkdirs()
        val json = JSONObject()
        capabilities.forEach { (key, value) ->
            val k = key?.toString() ?: return@forEach
            json.put(k, value?.toString() ?: "")
        }
        rhmiDir.resolve("capabilities-$source.json").writeText(json.toString(2))
        rhmiDir.resolve("capabilities-latest.json").writeText(json.toString(2))
        rhmiDir.resolve("capabilities-latest.meta.json").writeText(
            JSONObject()
                .put("source", source)
                .put("entryCount", capabilities.size)
                .put("capturedAt", isoNow())
                .toString(2),
        )
    }

    override fun storeRhmiResource(app: String, resourceType: String, bytes: ByteArray) {
        rhmiDir.mkdirs()
        val safeApp = app.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeType = resourceType.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = rhmiDir.resolve("resource-$safeApp-$safeType.bin")
        file.writeBytes(bytes)
        val index = rhmiDir.resolve("resources-index.jsonl")
        index.appendText(
            JSONObject()
                .put("ts", isoNow())
                .put("app", app)
                .put("resourceType", resourceType)
                .put("bytes", bytes.size)
                .put("file", file.name)
                .toString() + "\n",
        )
    }

    fun hasPayload(): Boolean {
        return listOf(remotingJournal, screenMirrorJournal, root.resolve("sas-wire/sas-wire-journal.jsonl"))
            .any { it.isFile && it.length() > 0L } ||
            rhmiDir.listFiles()?.any { it.isFile } == true
    }

    fun relativeFiles(): List<String> {
        if (!root.isDirectory) {
            return emptyList()
        }
        val paths = ArrayList<String>()
        root.walkTopDown().forEach { file ->
            if (file.isFile) {
                paths.add(file.relativeTo(root).path.replace('\\', '/'))
            }
        }
        return paths.sorted()
    }

    /**
     * After a successful SFTP upload, truncate rolling journals so the next car session
     * does not append to the same inbox-sized files (F20 lab: missing screen-mirror rotation).
     */
    fun rotateJournalsAfterUpload(): Boolean {
        root.mkdirs()
        val stamp = uploadStamp()
        val archive = root.resolve("upload-archive").resolve(stamp)
        archive.mkdirs()
        var rotated = false
        for (relative in listOf(
            "remoting-journal.jsonl",
            "screen-mirror-journal.jsonl",
            "sas-wire/sas-wire-journal.jsonl",
        )) {
            val file = root.resolve(relative)
            if (!file.isFile || file.length() == 0L) {
                continue
            }
            rotated = true
            file.parentFile?.mkdirs()
            val archived = archive.resolve(relative)
            archived.parentFile?.mkdirs()
            file.copyTo(archived, overwrite = true)
            file.writeText("")
        }
        return rotated
    }

    fun writeManifestForUpload(
        journalRotated: Boolean,
        uploadRemoteDir: String,
        artifacts: List<String> = relativeFiles(),
    ) {
        root.mkdirs()
        val now = isoNow()
        val previousCapturedAt = readPreviousCapturedAt()
        val json = JSONObject()
            .put("applicationId", BuildConfig.APPLICATION_ID)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("capturedAt", now)
            .put("flavor", BuildConfig.FLAVOR ?: "")
            .put("journalRotated", journalRotated)
            .put("uploadNote", "uploaded to $uploadRemoteDir")
            .put("artifacts", JSONArray(artifacts))
        if (previousCapturedAt != null && previousCapturedAt != now) {
            json.put("previousUploadAt", previousCapturedAt)
        }
        root.resolve("manifest.json").writeText(json.toString(2))
    }

    private fun readPreviousCapturedAt(): String? {
        val file = root.resolve("manifest.json")
        if (!file.isFile) {
            return null
        }
        return runCatching {
            JSONObject(file.readText()).optString("capturedAt").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun isoNow(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    companion object {
        fun inboxRemoteDir(stamp: String): String = "idrive-lab/inbox/aaidrive-lab-$stamp"

        fun uploadStamp(): String {
            val format = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date())
        }
    }
}