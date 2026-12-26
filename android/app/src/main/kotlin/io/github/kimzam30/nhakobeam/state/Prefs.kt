package io.github.kimzam30.nhakobeam.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemePref { System, Light, Dark }
enum class MotionPref { System, Full, Reduced }
enum class SoundPref { Loud, Soft, Off }

/** Settings that only the app needs (the engine keeps its own): onboarding done, theme, motion, sounds, always ready. */
interface Prefs {
    var onboarded: Boolean
    var theme: ThemePref
    var motion: MotionPref
    /** Soft by default. */
    var sounds: SoundPref
    /** The version whose Home banner was closed with Not now. */
    var updateSeen: String?
    /** Keep receiving with no screen open, from the moment the phone starts (on by default). */
    var alwaysReady: Boolean
    /** Simple floating device orbs (default) or the optional Lofi Room. */
    var homeStage: HomeStage
    /** Who's asleep at the desk in Home's room. */
    var roomPerson: RoomPerson
    /** The devices you picked for the room; null until you first tick one (it fills up by itself till then). */
    var roomPicked: Set<String>?
    /** Custom user-rearranged order of device bubbles in Simple Stage. */
    var bubbleOrder: List<String>
    /** Per-room item-to-device bindings (`roomKey -> (anchorId -> deviceId)`). */
    var roomBindings: Map<String, Map<String, String>>

    fun setRoomBinding(roomKey: String, anchorId: String, deviceId: String?) {
        val current = roomBindings.toMutableMap()
        val roomMap = current[roomKey]?.toMutableMap() ?: mutableMapOf()
        if (deviceId != null) {
            // Keep each device bound to at most one room item in this room.
            roomMap.entries.removeAll { it.value == deviceId }
            roomMap[anchorId] = deviceId
        } else {
            roomMap.remove(anchorId)
        }
        if (roomMap.isEmpty()) current.remove(roomKey) else current[roomKey] = roomMap
        roomBindings = current
    }
}

enum class HomeStage { Simple, Room }
enum class RoomPerson(val key: String, val label: String) {
    Boy("boy", "Lofi Boy"),
    Girl("girl", "Lofi Girl"),
    Gamer("gamer", "Bright Gamer"),
    Sunset("sunset", "Sunset Retro"),
    Midnight("midnight", "Midnight Blinds"),
    DevDesk("devdesk", "Night Dev Desk"),
}

/** Saved in SharedPreferences; the Compose state makes theme and motion switch live. */
class SharedPrefs(context: Context) : Prefs {
    private val sp = context.getSharedPreferences("nhako", Context.MODE_PRIVATE)
    private var themeState by mutableStateOf(runCatching { ThemePref.valueOf(sp.getString("theme", null) ?: "System") }.getOrDefault(ThemePref.System))
    private var motionState by mutableStateOf(runCatching { MotionPref.valueOf(sp.getString("motion", null) ?: "System") }.getOrDefault(MotionPref.System))
    // "sounds" was an on/off switch before Loud, Soft and Off.
    private var soundsState by mutableStateOf(
        runCatching { SoundPref.valueOf(sp.getString("soundLevel", null) ?: "") }.getOrNull()
            ?: if (sp.getBoolean("sounds", true)) SoundPref.Soft else SoundPref.Off,
    )

    override var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()
    override var theme: ThemePref
        get() = themeState
        set(v) {
            themeState = v
            sp.edit().putString("theme", v.name).apply()
        }
    override var motion: MotionPref
        get() = motionState
        set(v) {
            motionState = v
            sp.edit().putString("motion", v.name).apply()
        }
    override var sounds: SoundPref
        get() = soundsState
        set(v) {
            soundsState = v
            sp.edit().putString("soundLevel", v.name).apply()
        }
    override var updateSeen: String?
        get() = sp.getString("updateSeen", null)
        set(v) = sp.edit().putString("updateSeen", v).apply()
    private var alwaysState by mutableStateOf(
        if (!sp.getBoolean("alwaysReadyV22Migrated", false)) {
            sp.edit().putBoolean("alwaysReady", false).putBoolean("alwaysReadyV22Migrated", true).apply()
            false
        } else {
            sp.getBoolean("alwaysReady", false)
        },
    )
    override var alwaysReady: Boolean
        get() = alwaysState
        set(v) {
            alwaysState = v
            sp.edit().putBoolean("alwaysReady", v).putBoolean("alwaysReadyV22Migrated", true).apply()
        }
    private var stageState by mutableStateOf(runCatching { HomeStage.valueOf(sp.getString("homeStage", null) ?: "Simple") }.getOrDefault(HomeStage.Simple))
    override var homeStage: HomeStage
        get() = stageState
        set(v) {
            stageState = v
            sp.edit().putString("homeStage", v.name).apply()
        }
    private var personState by mutableStateOf(runCatching { RoomPerson.valueOf(sp.getString("roomPerson", null) ?: "Boy") }.getOrDefault(RoomPerson.Boy))
    override var roomPerson: RoomPerson
        get() = personState
        set(v) {
            personState = v
            sp.edit().putString("roomPerson", v.name).apply()
        }
    private var pickedState by mutableStateOf(sp.getStringSet("roomPicked", null)?.toSet())
    override var roomPicked: Set<String>?
        get() = pickedState
        set(v) {
            pickedState = v
            sp.edit().putStringSet("roomPicked", v).apply()
        }
    private var bubbleOrderState by mutableStateOf(
        sp.getString("bubbleOrder", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
    )
    override var bubbleOrder: List<String>
        get() = bubbleOrderState
        set(v) {
            val clean = v.distinct().filter { it.isNotBlank() }
            bubbleOrderState = clean
            sp.edit().putString("bubbleOrder", clean.joinToString(",")).apply()
        }
    private var roomBindingsState by mutableStateOf(parseBindings(sp.getString("roomBindings", null)))
    override var roomBindings: Map<String, Map<String, String>>
        get() = roomBindingsState
        set(v) {
            roomBindingsState = v
            sp.edit().putString("roomBindings", encodeBindings(v)).apply()
        }
}

private fun parseBindings(raw: String?): Map<String, Map<String, String>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = org.json.JSONObject(raw)
        val out = LinkedHashMap<String, Map<String, String>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val room = keys.next()
            val inner = root.optJSONObject(room) ?: continue
            val map = LinkedHashMap<String, String>()
            val iKeys = inner.keys()
            while (iKeys.hasNext()) {
                val anchor = iKeys.next()
                val dev = inner.optString(anchor, "")
                if (dev.isNotBlank()) map[anchor] = dev
            }
            if (map.isNotEmpty()) out[room] = map
        }
        out
    }.getOrDefault(emptyMap())
}

private fun encodeBindings(map: Map<String, Map<String, String>>): String {
    val root = org.json.JSONObject()
    for ((room, pairs) in map) {
        val inner = org.json.JSONObject()
        for ((anchor, dev) in pairs) inner.put(anchor, dev)
        root.put(room, inner)
    }
    return root.toString()
}

/** For previews and tests. */
class MemoryPrefs(onboarded: Boolean = true) : Prefs {
    override var onboarded by mutableStateOf(onboarded)
    override var theme by mutableStateOf(ThemePref.System)
    override var motion by mutableStateOf(MotionPref.System)
    override var sounds by mutableStateOf(SoundPref.Soft)
    override var updateSeen: String? = null
    override var alwaysReady by mutableStateOf(false)
    override var homeStage by mutableStateOf(HomeStage.Simple)
    override var roomPerson by mutableStateOf(RoomPerson.Boy)
    override var roomPicked by mutableStateOf<Set<String>?>(null)
    override var bubbleOrder by mutableStateOf<List<String>>(emptyList())
    override var roomBindings by mutableStateOf<Map<String, Map<String, String>>>(emptyMap())
}
