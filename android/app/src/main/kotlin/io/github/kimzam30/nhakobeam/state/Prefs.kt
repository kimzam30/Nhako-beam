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
}

enum class HomeStage { Simple, Room }
enum class RoomPerson { Boy, Girl }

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
    private var alwaysState by mutableStateOf(sp.getBoolean("alwaysReady", true))
    override var alwaysReady: Boolean
        get() = alwaysState
        set(v) {
            alwaysState = v
            sp.edit().putBoolean("alwaysReady", v).apply()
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
}

/** For previews and tests. */
class MemoryPrefs(onboarded: Boolean = true) : Prefs {
    override var onboarded by mutableStateOf(onboarded)
    override var theme by mutableStateOf(ThemePref.System)
    override var motion by mutableStateOf(MotionPref.System)
    override var sounds by mutableStateOf(SoundPref.Soft)
    override var updateSeen: String? = null
    override var alwaysReady by mutableStateOf(true)
    override var homeStage by mutableStateOf(HomeStage.Simple)
    override var roomPerson by mutableStateOf(RoomPerson.Boy)
    override var roomPicked by mutableStateOf<Set<String>?>(null)
    override var bubbleOrder by mutableStateOf<List<String>>(emptyList())
}
