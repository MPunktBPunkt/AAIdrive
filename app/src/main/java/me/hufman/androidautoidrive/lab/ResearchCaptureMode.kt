package me.hufman.androidautoidrive.lab

enum class ResearchCaptureMode(val id: String) {
    /** Default lab research capture (wire + artifacts). */
    RESEARCH_CAPTURE("RESEARCH_CAPTURE"),
    /** Alias: full wire capture (same engine). */
    FULL_CAPTURE("FULL_CAPTURE"),
    /** Prioritize mirror/frame binary metadata and post-stop frame stats. */
    MIRROR_CAPTURE("MIRROR_CAPTURE"),
}