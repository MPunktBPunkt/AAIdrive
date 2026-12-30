package me.hufman.androidautoidrive.lab

enum class ResearchCaptureMirrorPolicy(val id: String) {
    ALL("ALL"),
    EVERY_NTH_FRAME("EVERY_NTH_FRAME"),
    MAX_FPS("MAX_FPS"),
    FIRST_N("FIRST_N"),
    UNTIL_STOP("UNTIL_STOP"),
}

class ResearchCaptureMirrorSampler(
    private val policy: ResearchCaptureMirrorPolicy,
    private val nth: Int = 3,
    private val maxFps: Double = 5.0,
    private val firstN: Int = 30,
) {
    private var frameIndex = 0
    private var storedCount = 0
    private var lastStoredMs = 0L

    fun shouldStoreFrame(nowMs: Long = System.currentTimeMillis()): Boolean {
        frameIndex++
        return when (policy) {
            ResearchCaptureMirrorPolicy.ALL,
            ResearchCaptureMirrorPolicy.UNTIL_STOP,
            -> true
            ResearchCaptureMirrorPolicy.EVERY_NTH_FRAME -> frameIndex % nth == 0
            ResearchCaptureMirrorPolicy.FIRST_N -> storedCount < firstN
            ResearchCaptureMirrorPolicy.MAX_FPS -> {
                val minInterval = (1000.0 / maxFps).toLong().coerceAtLeast(1L)
                if (nowMs - lastStoredMs >= minInterval) {
                    true
                } else {
                    false
                }
            }
        }.also { accepted ->
            if (accepted) {
                storedCount++
                lastStoredMs = nowMs
            }
        }
    }
}