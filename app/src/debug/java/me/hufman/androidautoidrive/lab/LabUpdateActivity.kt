package me.hufman.androidautoidrive.lab

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.hufman.androidautoidrive.R
import java.io.File

class LabUpdateActivity : AppCompatActivity() {
    private val store by lazy { LabServerStore(this) }
    private val sftp by lazy { LabSftp(File(filesDir, "secrets/lab_known_hosts")) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.lab_update_title)
        setContentView(R.layout.activity_lab_update)

        val hostField = findViewById<TextInputEditText>(R.id.lab_host)
        val portField = findViewById<TextInputEditText>(R.id.lab_port)
        val userField = findViewById<TextInputEditText>(R.id.lab_user)
        val passwordField = findViewById<TextInputEditText>(R.id.lab_password)
        val status = findViewById<TextView>(R.id.lab_status)

        val config = store.read()
        hostField.setText(config.host)
        portField.setText(config.port.toString())
        userField.setText(config.username)
        if (config.hasPassword) {
            passwordField.hint = getString(R.string.lab_update_password_set)
        }

        findViewById<Button>(R.id.lab_save).setOnClickListener {
            val port = portField.text?.toString()?.toIntOrNull()
            if (port == null || port !in 1..65535) {
                status.text = "Port muss zwischen 1 und 65535 liegen."
                return@setOnClickListener
            }
            val password = passwordField.text?.toString()?.toCharArray() ?: CharArray(0)
            passwordField.text?.clear()
            store.save(
                host = hostField.text?.toString().orEmpty(),
                port = port,
                username = userField.text?.toString().orEmpty(),
                password = password.takeIf { it.isNotEmpty() },
            )
            password.fill('\u0000')
            status.text = "Gespeichert."
            if (store.read().hasPassword) {
                passwordField.hint = getString(R.string.lab_update_password_set)
            }
        }

        findViewById<Button>(R.id.lab_test).setOnClickListener {
            runSftp(status) { channel ->
                channel.ensureLabDrop()
                channel.lstat(LabDistPaths.REMOTE_APK)
                "SFTP ok — Inbox und ${LabDistPaths.REMOTE_APK} erreichbar."
            }
        }

        findViewById<Button>(R.id.lab_send_sas).setOnClickListener {
            val lab = LabFeaturesBootstrap.diagnosticsCapture(this)
            LabFeaturesBootstrap.sasCapture(this)
            if (!lab.hasPayload()) {
                status.text =
                    "Noch keine Lab-Daten — mit Auto verbinden (myBMW), Menü/Karte nutzen, dann erneut senden."
                return@setOnClickListener
            }
            runSftp(status) { channel ->
                channel.ensureLabDrop()
                val stamp = LabDiagnosticsCapture.uploadStamp()
                val remoteDir = LabDiagnosticsCapture.inboxRemoteDir(stamp)
                val names = lab.relativeFiles()
                for (rel in names.filter { it != "manifest.json" }) {
                    channel.putFile("$remoteDir/$rel", File(lab.root, rel))
                }
                val rotated = lab.rotateJournalsAfterUpload()
                lab.writeManifestForUpload(rotated, remoteDir, names)
                channel.putFile("$remoteDir/manifest.json", File(lab.root, "manifest.json"))
                channel.putText(
                    "$remoteDir/README.txt",
                    "AAIdrive labdbg export. remoting-journal.jsonl (RHMI/AM/AV RPC, music_discovery), " +
                        "screen-mirror-journal.jsonl (Karten-Frames), rhmi/ (Capabilities + Resources), " +
                        "sas-wire/ (PKCS#7 SAS). Host: scripts/analyze-lab-music-journal.py\n",
                )
                "Lab-Diagnose gesendet → $remoteDir (${names.size} Dateien, journalRotated=$rotated)."
            }
        }

        val captureIdField = findViewById<TextInputEditText>(R.id.lab_capture_id)
        val captureCommentField = findViewById<TextInputEditText>(R.id.lab_capture_comment)
        val captureObservationField = findViewById<TextInputEditText>(R.id.lab_capture_observation)

        findViewById<Button>(R.id.lab_capture_start).setOnClickListener {
            if (ResearchCapture.state == ResearchCapture.State.RUNNING) {
                status.text = "Capture läuft bereits."
                return@setOnClickListener
            }
            val comment = captureCommentField.text?.toString().orEmpty().ifBlank { "research capture" }
            val id = captureIdField.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val captureId = ResearchCapture.start(
                this,
                ResearchCapture.StartConfig(
                    comment = comment,
                    captureId = id,
                ),
            )
            status.text = "Capture gestartet: $captureId"
        }

        findViewById<Button>(R.id.lab_capture_stop).setOnClickListener {
            if (ResearchCapture.state != ResearchCapture.State.RUNNING) {
                status.text = "Kein laufender Capture."
                return@setOnClickListener
            }
            val result = ResearchCapture.stop()
            status.text = "Capture gestoppt: ${result?.captureId} — Bundle SHA-256 ${result?.bundleSha256?.take(16)}…"
        }

        findViewById<Button>(R.id.lab_capture_observe).setOnClickListener {
            val text = captureObservationField.text?.toString().orEmpty().trim()
            if (text.isEmpty()) {
                status.text = "Beobachtungstext eingeben."
                return@setOnClickListener
            }
            if (ResearchCapture.state != ResearchCapture.State.RUNNING) {
                status.text = "Beobachtung nur während laufendem Capture."
                return@setOnClickListener
            }
            ResearchCapture.recordObservation(text)
            captureObservationField.text?.clear()
            status.text = "Beobachtung gespeichert (HUMAN_OBSERVATION)."
        }

        findViewById<Button>(R.id.lab_capture_send).setOnClickListener {
            if (ResearchCapture.state == ResearchCapture.State.RUNNING) {
                status.text = "Zuerst STOP drücken."
                return@setOnClickListener
            }
            val root = ResearchCaptureSession.capturesRoot(this)
            val latest = root.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.lastModified() }
            if (latest == null) {
                status.text = "Kein Capture-Bundle auf dem Telefon."
                return@setOnClickListener
            }
            runSftp(status) { channel ->
                channel.ensureLabDrop()
                val remoteDir = "${LabDistPaths.CAPTURES_INBOX}/${latest.name}"
                uploadCaptureDir(channel, latest, remoteDir)
                "Capture gesendet → $remoteDir"
            }
        }

        findViewById<Button>(R.id.lab_fetch_update).setOnClickListener {
            runSftp(status) { channel ->
                val destination = File(cacheDir, "updates/AAIdrive-labdbg-debug.apk")
                try {
                    channel.fetch(LabDistPaths.REMOTE_APK, destination)
                } catch (error: SftpException) {
                    if (error.missingRemoteFile()) {
                        return@runSftp "Auf dem Server fehlt ${LabDistPaths.REMOTE_APK}. Zuerst am Research-Host bauen/publizieren."
                    }
                    throw error
                }
                LabApkInstall.start(this, destination)
            }
        }
    }

    private fun uploadCaptureDir(channel: com.jcraft.jsch.ChannelSftp, local: File, remoteDir: String) {
        local.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(local).path.replace('\\', '/')
            channel.putFile("$remoteDir/$rel", file)
        }
    }

    private fun runSftp(status: TextView, block: (com.jcraft.jsch.ChannelSftp) -> String) {
        status.text = getString(R.string.lab_update_working)
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                val config = store.read()
                if (config.host.isBlank() || config.username.isBlank() || !config.hasPassword) {
                    return@withContext "Zuerst Host, Benutzer und Passwort speichern."
                }
                val password = runCatching { store.password() }.getOrElse { error ->
                    return@withContext error.message ?: "Passwort nicht lesbar"
                }
                try {
                    sftp.use(
                        LabSftp.Endpoint(config.host, config.port, config.username, password),
                    ) { channel ->
                        block(channel)
                    }
                } catch (error: Exception) {
                    error.message ?: error.javaClass.simpleName
                } finally {
                    password.fill('\u0000')
                }
            }
            status.text = message
        }
    }
}