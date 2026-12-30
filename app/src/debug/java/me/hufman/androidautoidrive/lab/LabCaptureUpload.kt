package me.hufman.androidautoidrive.lab

import android.content.Context
import com.jcraft.jsch.ChannelSftp
import java.io.File

/** SFTP upload for Research Capture bundles (shared by Lab UI and adb command activity). */
object LabCaptureUpload {
    fun uploadBundle(context: Context, local: File): String {
        val app = context.applicationContext
        val store = LabServerStore(app)
        val config = store.read()
        if (config.host.isBlank() || config.username.isBlank() || !config.hasPassword) {
            return "Zuerst Host, Benutzer und Passwort speichern."
        }
        val password = store.password()
        return try {
            val sftp = LabSftp(File(app.filesDir, "secrets/lab_known_hosts"))
            sftp.use(LabSftp.Endpoint(config.host, config.port, config.username, password)) { channel ->
                channel.ensureLabDrop()
                val remoteDir = "${LabDistPaths.CAPTURES_INBOX}/${local.name}"
                uploadCaptureDir(channel, local, remoteDir)
                "Capture gesendet → $remoteDir"
            }
        } catch (error: Exception) {
            error.message ?: error.javaClass.simpleName
        } finally {
            password.fill('\u0000')
        }
    }

    fun uploadLatestStoppedCapture(context: Context): String {
        if (ResearchCapture.state == ResearchCapture.State.RUNNING) {
            return "Zuerst STOP."
        }
        val root = ResearchCaptureSession.capturesRoot(context)
        val latest = root.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.lastModified() }
            ?: return "Kein Capture-Bundle auf dem Telefon."
        return uploadBundle(context, latest)
    }

    private fun uploadCaptureDir(channel: ChannelSftp, local: File, remoteDir: String) {
        local.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(local).path.replace('\\', '/')
            channel.putFile("$remoteDir/$rel", file)
        }
    }
}