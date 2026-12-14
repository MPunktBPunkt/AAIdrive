package me.hufman.androidautoidrive.security

import android.util.Log
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * SAS wire diagnostics for lab builds (iDriveLab parity). Logs metadata only — no raw PKCS#7.
 */
object SasWireLog {
    const val TAG = "AaidriveSasWire"

    /** Labdbg only: set from [me.hufman.androidautoidrive.lab.LabFeaturesBootstrap]. */
    @Volatile
    var labCapture: LabCapture? = null

    interface LabCapture {
        fun onBundle(phase: String, label: String, bytes: ByteArray?)
        fun onChallenge(phase: String, challenge: ByteArray?)
        fun onSignResponse(phase: String, response: ByteArray?)
        fun onContext(phase: String, installPackage: String, oemPackage: String)
    }

    fun logBundle(phase: String, label: String, bytes: ByteArray?) {
        if (!me.hufman.androidautoidrive.BuildConfig.SAS_WIRE_DEBUG) {
            return
        }
        labCapture?.onBundle(phase, label, bytes)
        if (bytes == null || bytes.isEmpty()) {
            Log.i(TAG, "phase=$phase label=$label empty=true")
            return
        }
        val cns = loadSubjectCns(bytes)
        Log.i(
            TAG,
            "phase=$phase label=$label bytes=${bytes.size} sha256=${sha256Prefix(bytes)} " +
                "leafCount=${cns.size} cns=${cns.joinToString("|")}",
        )
    }

    fun logChallenge(phase: String, challenge: ByteArray?) {
        if (!me.hufman.androidautoidrive.BuildConfig.SAS_WIRE_DEBUG) {
            return
        }
        labCapture?.onChallenge(phase, challenge)
        val len = challenge?.size ?: 0
        val ok = len == 16
        val prefix = if (challenge != null && challenge.isNotEmpty()) sha256Prefix(challenge) else ""
        Log.i(TAG, "phase=$phase challengeLen=$len challengeOk=$ok challengeSha256=$prefix")
    }

    fun logSignResponse(phase: String, response: ByteArray?) {
        if (!me.hufman.androidautoidrive.BuildConfig.SAS_WIRE_DEBUG) {
            return
        }
        labCapture?.onSignResponse(phase, response)
        val len = response?.size ?: 0
        val prefix = if (response != null && response.isNotEmpty()) sha256Prefix(response) else ""
        Log.i(TAG, "phase=$phase signResponseLen=$len signResponseSha256=$prefix")
    }

    fun logContext(phase: String, installPackage: String, oemPackage: String) {
        if (!me.hufman.androidautoidrive.BuildConfig.SAS_WIRE_DEBUG) {
            return
        }
        labCapture?.onContext(phase, installPackage, oemPackage)
        Log.i(TAG, "phase=$phase installPackage=$installPackage oemSecurityPackage=$oemPackage")
    }

    private fun sha256Prefix(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun loadSubjectCns(bundle: ByteArray): List<String> {
        return runCatching {
            val factory = CertificateFactory.getInstance("X.509")
            @Suppress("UNCHECKED_CAST")
            factory.generateCertificates(ByteArrayInputStream(bundle))
                .mapNotNull { cert ->
                    (cert as? X509Certificate)?.subjectX500Principal?.name
                        ?.substringAfter("CN=", missingDelimiterValue = "")
                        ?.substringBefore(',')
                        ?.takeIf { it.isNotEmpty() }
                }
        }.getOrDefault(emptyList())
    }
}