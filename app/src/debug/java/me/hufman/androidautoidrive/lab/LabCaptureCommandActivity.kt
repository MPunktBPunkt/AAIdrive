package me.hufman.androidautoidrive.lab

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import java.io.File
import java.util.concurrent.Executors

/**
 * Headless Research Capture control for lab automation:
 * `adb shell am start -a me.hufman.androidautoidrive.lab.action.CAPTURE_START ...`
 */
class LabCaptureCommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.action
        val statusFile = File(filesDir, "lab/capture-cmd-last.txt").apply {
            parentFile?.mkdirs()
        }
        val message = when (action) {
            ACTION_CAPTURE_START -> captureStart()
            ACTION_CAPTURE_STOP -> captureStop()
            ACTION_CAPTURE_SEND -> captureSendAsync(statusFile)
            ACTION_CAPTURE_STOP_SEND -> {
                val stop = captureStop()
                if (stop.startsWith("Capture gestoppt")) {
                    captureSendAsync(statusFile)
                    "$stop — SFTP upload scheduled"
                } else {
                    stop
                }
            }
            else -> "Unknown action: $action"
        }
        if (action != ACTION_CAPTURE_SEND && action != ACTION_CAPTURE_STOP_SEND) {
            statusFile.writeText(message)
        } else if (!message.contains("scheduled")) {
            statusFile.writeText(message)
        }
        setResult(if (message.startsWith("Capture") || message.startsWith("gestoppt")) RESULT_OK else RESULT_CANCELED)
        finish()
    }

    private fun captureStart(): String {
        if (ResearchCapture.state == ResearchCapture.State.RUNNING) {
            return "Capture läuft bereits."
        }
        val comment = intent.getStringExtra(EXTRA_COMMENT)?.trim().orEmpty().ifBlank { "adb capture" }
        val id = intent.getStringExtra(EXTRA_CAPTURE_ID)?.trim()?.takeIf { it.isNotEmpty() }
        val mode = when (intent.getStringExtra(EXTRA_CAPTURE_MODE)?.trim()?.uppercase()) {
            "MIRROR_CAPTURE", "MIRROR" -> ResearchCaptureMode.MIRROR_CAPTURE
            "FULL_CAPTURE", "FULL" -> ResearchCaptureMode.FULL_CAPTURE
            else -> ResearchCaptureMode.RESEARCH_CAPTURE
        }
        val captureId = ResearchCapture.start(
            this,
            ResearchCapture.StartConfig(comment = comment, captureId = id, captureMode = mode),
        )
        return "Capture gestartet: $captureId"
    }

    private fun captureStop(): String {
        if (ResearchCapture.state != ResearchCapture.State.RUNNING) {
            return "Kein laufender Capture."
        }
        val result = ResearchCapture.stop()
            ?: return "STOP fehlgeschlagen."
        return "Capture gestoppt: ${result.captureId} sha=${result.bundleSha256.take(16)}…"
    }

    private fun captureSendAsync(statusFile: File): String {
        Executors.newSingleThreadExecutor().execute {
            val msg = LabCaptureUpload.uploadLatestStoppedCapture(applicationContext)
            statusFile.writeText(msg)
        }
        return "SFTP upload scheduled — see files/lab/capture-cmd-last.txt"
    }

    companion object {
        const val ACTION_CAPTURE_START = "me.hufman.androidautoidrive.lab.action.CAPTURE_START"
        const val ACTION_CAPTURE_STOP = "me.hufman.androidautoidrive.lab.action.CAPTURE_STOP"
        const val ACTION_CAPTURE_SEND = "me.hufman.androidautoidrive.lab.action.CAPTURE_SEND"
        const val ACTION_CAPTURE_STOP_SEND = "me.hufman.androidautoidrive.lab.action.CAPTURE_STOP_SEND"
        const val EXTRA_COMMENT = "comment"
        const val EXTRA_CAPTURE_ID = "captureId"
        /** Optional: `MIRROR_CAPTURE`, `FULL_CAPTURE`, or default research capture. */
        const val EXTRA_CAPTURE_MODE = "captureMode"
    }
}