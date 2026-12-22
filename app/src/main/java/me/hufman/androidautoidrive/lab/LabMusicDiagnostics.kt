package me.hufman.androidautoidrive.lab

import me.hufman.androidautoidrive.music.MusicAppInfo
import org.json.JSONArray
import org.json.JSONObject

/** Lab-only summaries for music discovery / AM registration (remoting journal). */
object LabMusicDiagnostics {
    fun logEnvironment(
        spotifyApiKeyConfigured: Boolean,
        spotifyInstalled: Boolean,
        notificationListenerGranted: Boolean,
        id5Playback: Boolean,
    ) {
        LabRemotingLog.logMusicDiscovery(
            "environment",
            JSONObject()
                .put("spotifyApiKeyConfigured", spotifyApiKeyConfigured)
                .put("spotifyInstalled", spotifyInstalled)
                .put("notificationListenerGranted", notificationListenerGranted)
                .put("id5Playback", id5Playback),
        )
    }

    fun logValidApps(apps: List<MusicAppInfo>, registeredCount: Int) {
        val arr = JSONArray()
        apps.take(32).forEach { app ->
            arr.put(
                JSONObject()
                    .put("packageName", app.packageName)
                    .put("name", app.name)
                    .put("connectable", app.connectable)
                    .put("controllable", app.controllable)
                    .put("hidden", app.hidden)
                    .put("probed", app.probed),
            )
        }
        LabRemotingLog.logMusicDiscovery(
            "valid_apps",
            JSONObject()
                .put("count", apps.size)
                .put("amRegistered", registeredCount)
                .put("apps", arr),
        )
    }

    fun logProbeResult(app: MusicAppInfo) {
        LabRemotingLog.logMusicDiscovery(
            "probe_finished",
            JSONObject()
                .put("packageName", app.packageName)
                .put("name", app.name)
                .put("connectable", app.connectable)
                .put("browseable", app.browseable)
                .put("searchable", app.searchable)
                .put("controllable", app.controllable),
        )
    }

    fun logProbeBatchStart(force: Boolean, browseApps: Int, toProbe: Int) {
        LabRemotingLog.logMusicDiscovery(
            "probe_batch_start",
            JSONObject()
                .put("force", force)
                .put("browseApps", browseApps)
                .put("toProbe", toProbe),
        )
    }

    fun logProbeNoController(app: MusicAppInfo) {
        LabRemotingLog.logMusicDiscovery(
            "probe_no_controller",
            JSONObject()
                .put("packageName", app.packageName)
                .put("name", app.name)
                .put("className", app.className ?: ""),
        )
    }

    fun logProbeTimeout(app: MusicAppInfo) {
        LabRemotingLog.logMusicDiscovery(
            "probe_timeout",
            JSONObject()
                .put("packageName", app.packageName)
                .put("name", app.name),
        )
    }

    fun logMediaSessions(sessionCount: Int, hasPermission: Boolean, packages: List<String>) {
        val arr = JSONArray()
        packages.take(16).forEach { arr.put(it) }
        LabRemotingLog.logMusicDiscovery(
            "media_sessions",
            JSONObject()
                .put("count", sessionCount)
                .put("notificationListenerGranted", hasPermission)
                .put("packages", arr),
        )
    }

    fun logAmSync(
        validApps: List<MusicAppInfo>,
        amApps: List<MusicAppInfo>,
        id5Playback: Boolean,
        spotifyExcludedFromAm: Boolean,
    ) {
        val registered = JSONArray()
        amApps.take(32).forEach {
            registered.put(
                JSONObject()
                    .put("amAppId", it.amAppIdentifier)
                    .put("packageName", it.packageName)
                    .put("name", it.name),
            )
        }
        LabRemotingLog.logMusicDiscovery(
            "am_sync",
            JSONObject()
                .put("validCount", validApps.size)
                .put("amRegisterCount", amApps.size)
                .put("id5Playback", id5Playback)
                .put("spotifyExcludedFromAm", spotifyExcludedFromAm)
                .put("registered", registered),
        )
    }

    fun logSpotifyConnectFailure(errorClass: String?, message: String?) {
        LabRemotingLog.logMusicDiscovery(
            "spotify_connect_failed",
            JSONObject()
                .put("errorClass", errorClass ?: "")
                .put("message", message?.take(240) ?: ""),
        )
    }
}