package io.github.kimzam30.nhakobeam.engine

import io.github.kimzam30.nhakobeam.model.Connection
import io.github.kimzam30.nhakobeam.model.EngineEvent
import io.github.kimzam30.nhakobeam.model.FileItem
import io.github.kimzam30.nhakobeam.model.LinkShare
import io.github.kimzam30.nhakobeam.model.PairingCode
import io.github.kimzam30.nhakobeam.model.RedeemResult
import io.github.kimzam30.nhakobeam.model.SelfInfo
import io.github.kimzam30.nhakobeam.model.ServerCheck
import io.github.kimzam30.nhakobeam.model.Snapshot
import io.github.kimzam30.nhakobeam.model.UpdateInfo
import io.github.kimzam30.nhakobeam.model.WhoCanSend
import kotlinx.coroutines.flow.Flow

/**
 * The app's view of the engine: the same contract as the desktop app's (types.ts), in Kotlin.
 * - [RealEngine]: the Rust core (ffi/), for the app.
 * - [FakeEngine]: a pretend one, for previews and screenshot tests.
 * Calls that answer are `suspend`; the rest return at once and report back through [events].
 */
interface Engine {
    val events: Flow<EngineEvent>

    /** Starts the engine (once) and returns what to draw. [name] is saved first (onboarding). */
    suspend fun start(name: String? = null): Snapshot
    fun stop()
    fun rescan()

    /** The network changed, or local network access was just allowed: look again now. */
    fun networkChanged()

    /** Whether the app is on screen. In the background the engine checks on devices less often. */
    fun setForeground(on: Boolean)

    /** Turns files picked or shared from other apps (content:// URIs) into items to send. */
    suspend fun stage(uris: List<String>): Staged
    /** Turns a folder picked in the system picker (a tree content:// URI) into items to send,
     *  each with the folder it's in. */
    suspend fun stageFolder(treeUri: String): Staged
    /** Resolves to the transfer id. Throws [EngineException] with a message ready to show. */
    suspend fun send(deviceId: String, files: List<FileItem>): String
    /** Sends text (a note, a link, a clipboard). Resolves to the transfer id. */
    suspend fun sendText(deviceId: String, text: String): String
    suspend fun accept(requestId: String, trust: Boolean = false, autoAccept: Boolean = false): String?
    fun decline(requestId: String)
    fun pause(transferId: String)
    fun resume(transferId: String)
    fun cancel(transferId: String)
    fun retry(transferId: String)
    /** The transfer's card was dismissed, so Try again is gone: lets go of what it kept for that. */
    fun forget(transferId: String)

    suspend fun createCode(): PairingCode
    fun cancelCode()
    suspend fun redeemCode(words: List<String>): RedeemResult

    fun setTrusted(deviceId: String, trusted: Boolean)
    /** Asks a nearby device to trust this one, and to be trusted back. [EngineEvent.TrustWaiting]
     *  follows, then [EngineEvent.Paired] (via nearby) or [EngineEvent.TrustEnded]. */
    suspend fun askTrust(deviceId: String)
    fun cancelTrust(deviceId: String)
    /** Answers another device's ask. */
    /** With [replace], a yes also removes the old entry the ask named in `replaces`, keeping its Always accept. */
    fun answerTrust(deviceId: String, yes: Boolean, replace: Boolean)
    fun setAutoAccept(deviceId: String, on: Boolean)
    /** Removes a trusted device and broadcasts the revocation across Beam Device Circle. */
    fun revokeDevice(deviceId: String) = setTrusted(deviceId, false)
    /** Triggers an immediate Beam Device Circle roster sync with reachable trusted devices. */
    fun syncCircle() {}
    /** Maximum total bytes auto-accepted without confirmation (0 = unlimited). */
    suspend fun getAutoAcceptMaxBytes(): Long = 0L
    suspend fun setAutoAcceptMaxBytes(bytes: Long) {}
    suspend fun renameSelf(name: String)
    suspend fun getSelf(): SelfInfo

    suspend fun getConnection(): Connection
    /** Saves the setting and reconnects through it. Throws [EngineException] if it can't. */
    suspend fun setConnection(c: Connection)
    /** Never throws: problems come back in the result. */
    suspend fun checkServer(c: Connection.Own): ServerCheck

    /** Where a received transfer's files are, to open or share them (also from History). */
    suspend fun savedFiles(transferId: String): List<String>

    /** Whether this device announces itself and looks for others on the local network. */
    suspend fun getLanDiscovery(): Boolean
    /** Saves it and reconnects. Throws [EngineException] if it can't (transfers still running). */
    suspend fun setLanDiscovery(on: Boolean)

    /** Who may send requests here. Applies to the next request, no reconnect. */
    suspend fun getWhoCanSend(): WhoCanSend
    suspend fun setWhoCanSend(who: WhoCanSend)

    /** Starts sharing files and or text with a link, replacing one already shared. Throws
     *  [EngineException] with a message ready to show (off a local network, a file that's gone). */
    suspend fun shareLink(files: List<FileItem>, text: String?): LinkShare
    fun stopLink()
    /** Lets a browser in to the shared link, or turns it away. */
    fun answerVisitor(visitorId: String, allow: Boolean)

    /** Settings > About > Check for new versions. Null in builds that get updates from a store. */
    suspend fun getUpdateCheck(): Boolean?
    suspend fun setUpdateCheck(on: Boolean)
    /** Checks GitHub immediately for a newer version, bypassing the daily throttle. */
    suspend fun checkUpdate(): UpdateInfo? = null
    /** Downloads and verifies the pending APK update (SHA-256 + minisign). */
    suspend fun downloadUpdate() {}

    /** Forgets every History entry. Received files stay where they are. */
    fun clearHistory()

    /** Settings > About > Copy diagnostics: a plain-text report on the network and nearby
     *  discovery, with recent logs. Leaves out device names, file names and internet addresses. */
    suspend fun diagnostics(): String

    /** This phone's wake token from Firebase (null when push isn't set up), shared with trusted devices. */
    fun setWakeToken(token: String?) {}
}

/** Files ready to send, and how many shared items couldn't be read. */
data class Staged(val files: List<FileItem>, val skipped: Int)

/** A problem from the engine, in plain language, ready to show. */
class EngineException(message: String) : Exception(message)
