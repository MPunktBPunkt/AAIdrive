package me.hufman.androidautoidrive.lab

import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Writes binary artifacts under a capture bundle directory. */
class ResearchCaptureArtifactWriter(private val root: File) {
    private val imageCounter = AtomicInteger()
    private val frameCounter = AtomicInteger()
    private val resourceCounter = AtomicInteger()

    init {
        root.mkdirs()
    }

    fun writeBytes(relativeName: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) {
            return null
        }
        val safe = sanitize(relativeName)
        val file = when {
            safe.endsWith(".jpg") || safe.endsWith(".png") || safe.contains("frame") ->
                root.resolve("resources/images/${frameCounter.incrementAndGet()}-$safe")
            safe.contains("description") ->
                root.resolve("resources/rhmi/$safe")
            else ->
                root.resolve("resources/rhmi/${resourceCounter.incrementAndGet()}-$safe")
        }
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file.relativeTo(root.parentFile ?: root).path.replace('\\', '/')
    }

    fun writeMirrorFrame(bytes: ByteArray, ext: String = "jpg"): String? {
        if (bytes.isEmpty()) {
            return null
        }
        val id = frameCounter.incrementAndGet()
        val file = root.resolve("mirror/frames/frame-${"%06d".format(id)}.$ext")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file.relativeTo(root.parentFile ?: root).path.replace('\\', '/')
    }

    fun writeDescriptionXml(ident: String, bytes: ByteArray): String {
        val file = root.resolve("descriptions/raw-$ident.xml")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file.relativeTo(root.parentFile ?: root).path.replace('\\', '/')
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)
}