package me.hufman.androidautoidrive.lab

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.UserInfo
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

object LabDistPaths {
    const val ROOT = "idrive-lab"
    const val INBOX = "$ROOT/inbox"
    const val CAPTURES_INBOX = "$INBOX/aaidrive-captures"
    const val REMOTE_APK = "$ROOT/dist/AAIdrive-labdbg-debug.apk"
}

class LabSftp(private val knownHosts: File) {
    data class Endpoint(
        val host: String,
        val port: Int,
        val username: String,
        val password: CharArray,
    )

    fun <T> use(endpoint: Endpoint, block: (ChannelSftp) -> T): T {
        val password = String(endpoint.password)
        endpoint.password.fill('\u0000')
        val jsch = JSch()
        knownHosts.parentFile?.mkdirs()
        if (!knownHosts.exists()) {
            knownHosts.writeBytes(ByteArray(0))
        }
        jsch.setKnownHosts(knownHosts.absolutePath)
        jsch.hostKeyRepository = pinFirstKey(jsch.hostKeyRepository)
        val session = jsch.getSession(endpoint.username, endpoint.host, endpoint.port)
        session.setPassword(password)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "password")
        session.timeout = 15_000
        try {
            session.connect(15_000)
            val channel = session.openChannel("sftp") as ChannelSftp
            channel.connect(15_000)
            try {
                return block(channel)
            } finally {
                channel.disconnect()
            }
        } finally {
            session.disconnect()
        }
    }

    private fun pinFirstKey(delegate: HostKeyRepository): HostKeyRepository {
        return object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val result = delegate.check(host, key)
                if (result != HostKeyRepository.NOT_INCLUDED) {
                    return result
                }
                delegate.add(HostKey(host, key), null)
                save(delegate)
                return HostKeyRepository.OK
            }

            override fun add(hostkey: HostKey, ui: UserInfo?) {
                delegate.add(hostkey, ui)
                save(delegate)
            }

            override fun remove(host: String, type: String) = delegate.remove(host, type)

            override fun remove(host: String, type: String, key: ByteArray) = delegate.remove(host, type, key)

            override fun getKnownHostsRepositoryID(): String = delegate.knownHostsRepositoryID

            override fun getHostKey(): Array<HostKey> = delegate.hostKey

            override fun getHostKey(host: String, type: String?): Array<HostKey> = delegate.getHostKey(host, type)
        }
    }

    private fun save(repository: HostKeyRepository) {
        val text = repository.hostKey.joinToString(separator = "\n") { key ->
            listOf(key.host, key.type, key.key).joinToString(" ")
        }
        knownHosts.writeText(if (text.isEmpty()) "" else "$text\n")
    }
}

fun ChannelSftp.fetch(remote: String, destination: File) {
    destination.parentFile?.mkdirs()
    val temporary = File(destination.parentFile, destination.name + ".part")
    if (temporary.exists()) {
        temporary.delete()
    }
    try {
        get(remote, temporary.absolutePath)
    } catch (error: SftpException) {
        temporary.delete()
        throw error
    }
    if (!temporary.renameTo(destination)) {
        temporary.copyTo(destination, overwrite = true)
        temporary.delete()
    }
}

fun SftpException.missingRemoteFile(): Boolean = id == ChannelSftp.SSH_FX_NO_SUCH_FILE

fun ChannelSftp.ensureLabDrop() {
    ensureDir(LabDistPaths.INBOX)
    ensureDir(LabDistPaths.ROOT + "/dist")
}

fun ChannelSftp.putText(remote: String, text: String) {
    val parent = remote.substringBeforeLast('/', "")
    if (parent.isNotEmpty()) {
        ensureDir(parent)
    }
    val bytes = text.toByteArray(StandardCharsets.UTF_8)
    put(ByteArrayInputStream(bytes), remote, ChannelSftp.OVERWRITE)
}

fun ChannelSftp.putFile(remote: String, local: File) {
    val parent = remote.substringBeforeLast('/', "")
    if (parent.isNotEmpty()) {
        ensureDir(parent)
    }
    put(local.absolutePath, remote, ChannelSftp.OVERWRITE)
}

private fun ChannelSftp.ensureDir(path: String) {
    val parts = path.split('/').filter { it.isNotEmpty() }
    var current = ""
    for (part in parts) {
        current = if (current.isEmpty()) part else "$current/$part"
        if (missingRemoteDir(current)) {
            mkdir(current)
        }
    }
}

private fun ChannelSftp.missingRemoteDir(path: String): Boolean {
    return try {
        lstat(path)
        false
    } catch (error: SftpException) {
        if (error.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) {
            true
        } else {
            throw error
        }
    }
}