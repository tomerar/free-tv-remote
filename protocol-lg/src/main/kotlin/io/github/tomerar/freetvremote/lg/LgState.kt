package io.github.tomerar.freetvremote.lg

import kotlinx.serialization.json.JsonObject

/** Reads what the TV reports. Kept apart from [LgRemote] so each rule is tested on its own. */
public object LgState {
    private val OFF_STATES = setOf("active standby", "suspend", "power off")
    private val OFF_PROCESSING = listOf("power off", "standby", "suspend")

    /**
     * From a `getPowerState` update. Off: standby, suspend or power off, or on the way there (`processing`). On:
     * everything else, including "Screen Off" (the TV runs with its picture off) and "Screen Saver".
     */
    public fun isOn(payload: JsonObject): Boolean {
        val state = payload.string("state").orEmpty().lowercase()
        val processing = payload.string("processing").orEmpty().lowercase()
        return state !in OFF_STATES && OFF_PROCESSING.none { it in processing }
    }

    /** (volume, muted) from a `getVolume` update, in the newer (`volumeStatus`) or older shape; `null` if neither. */
    public fun volume(payload: JsonObject): Pair<Int?, Boolean?>? {
        val status = payload.obj("volumeStatus")
        val volume = (status?.int("volume") ?: payload.int("volume"))?.takeIf { it >= 0 } // -1: an external speaker
        val muted = status?.bool("muteStatus") ?: payload.bool("muted") ?: payload.bool("mute")
        return if (volume == null && muted == null) null else volume to muted
    }

    /** The wired and Wi‑Fi MAC addresses from `connectionmanager/getinfo`, as reported. */
    public fun macs(payload: JsonObject): List<String> =
        listOf("wiredInfo", "wifiInfo")
            .mapNotNull { payload.obj(it)?.string("macAddress") }
            .filter { it.isNotBlank() }
            .distinct()

    /** App id → its name, from `listLaunchPoints`. */
    public fun appNames(payload: JsonObject): Map<String, String> =
        payload
            .array("launchPoints")
            .mapNotNull { element ->
                val point = element.asObject() ?: return@mapNotNull null
                val id = point.string("id") ?: return@mapNotNull null
                val title = point.string("title") ?: return@mapNotNull null
                id to title
            }.toMap()
}
