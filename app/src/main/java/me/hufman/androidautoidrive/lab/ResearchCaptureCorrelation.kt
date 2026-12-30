package me.hufman.androidautoidrive.lab

/**
 * Ties app-layer RHMI calls to the same [correlationId] as the following server/proxy Etch call
 * on the same thread (sync path). Async [RHMIApplicationEtchBackground] uses layer ASYNC_BG only.
 */
object ResearchCaptureCorrelation {
    private val current = ThreadLocal<String?>()

    fun get(): String? = current.get()

    fun runWith(id: String, block: () -> Unit) {
        val previous = current.get()
        current.set(id)
        try {
            block()
        } finally {
            current.set(previous)
        }
    }

    fun clear() {
        current.remove()
    }
}