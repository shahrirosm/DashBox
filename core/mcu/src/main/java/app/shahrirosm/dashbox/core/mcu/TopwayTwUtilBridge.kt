package app.shahrirosm.dashbox.core.mcu

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.BtDeviceInfo
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.MediaCommand
import app.shahrirosm.dashbox.core.model.MediaMetadataProvider
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.reflect.Method

/**
 * Native Topway Bluetooth MCU bridge using `android.tw.john.TWUtil(8)` (verified live on sun8iw11p1):
 * - w=55: Track ID3 metadata (`TWObject.obj3` = Title, `TWObject.obj4` = Artist)
 * - w=21: Play/Pause state (`arg1=0` paused, `arg1=1` playing)
 * - w=19: A2DP stream state (`arg1=3` playing)
 * - w=769: Audio source (`arg1=8` = Bluetooth Music)
 * - Controls: write(20, 0)=Play/Pause | write(20, 2)=Next | write(20, 3)=Prev
 * - Audio routing: write(40465, 192, 8) + write(46, 1) = BT ON; (..., 136) + (46, 0) = BT OFF
 */
class TopwayTwUtilBridge : MediaMetadataProvider {

    override val tier: CaptureTier = CaptureTier.MCU_BROADCAST
    override val priority: Int = 75

    private val _snapshot = MutableStateFlow<PlaybackSnapshot?>(null)
    override val snapshot: StateFlow<PlaybackSnapshot?> = _snapshot.asStateFlow()

    private val _btConnected = MutableStateFlow(false)
    val btConnected: StateFlow<Boolean> = _btConnected.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<BtDeviceInfo>>(emptyList())
    val pairedDevices: StateFlow<List<BtDeviceInfo>> = _pairedDevices.asStateFlow()

    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile
    var debugStatus: String = "Probing TWUtil(8)..."
        private set

    @Volatile
    var lastMessageDebug: String = "No TWUtil(8) messages yet"
        private set

    private val recentMessages = ArrayDeque<String>(10)
    private val pairedBuffer = ArrayList<BtDeviceInfo>(8)

    private var twUtilInstance: Any? = null
    private var write1IntMethod: Method? = null
    private var write2IntMethod: Method? = null
    private var write3IntMethod: Method? = null

    private var lastTitle: String = ""
    private var lastArtist: String = ""
    private var lastPlaying: Boolean = true

    // Guards against Topway re-sending the previous track's w=55 right after Next/Prev is tapped
    private var ignoreTitleUntilMs: Long = 0L
    private var skippedFromTitle: String = ""

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val fields = extractTwStrings(msg.obj)
            val fieldsSummary = fields.mapIndexedNotNull { idx, s ->
                s?.takeIf { it.isNotBlank() }?.let { "o${idx + 1}=${it.take(28)}" }
            }.joinToString(" ")

            val entry = "w=${msg.what} a1=${msg.arg1} a2=${msg.arg2} $fieldsSummary".trim()
            synchronized(recentMessages) {
                if (recentMessages.lastOrNull() != entry) {
                    if (recentMessages.size >= 8) recentMessages.removeFirst()
                    recentMessages.addLast(entry)
                }
                lastMessageDebug = recentMessages.joinToString("\n")
            }

            val obj3 = fields.getOrNull(2) ?: fields.getOrNull(0)
            val obj4 = fields.getOrNull(3) ?: fields.getOrNull(1)

            when (msg.what) {
                // Paired / Connected BT Device Names
                4 -> {
                    if (msg.arg1 == 0) {
                        if (!obj3.isNullOrBlank()) _connectedDeviceName.value = obj3
                    } else {
                        if (msg.arg1 == 1) pairedBuffer.clear()
                        if (!obj3.isNullOrBlank()) {
                            val addr = obj4?.takeIf { it.isNotBlank() } ?: "BT-${pairedBuffer.size + 1}"
                            val isCurr = obj3 == _connectedDeviceName.value
                            pairedBuffer.add(BtDeviceInfo(name = obj3, address = addr, isConnected = isCurr))
                            _pairedDevices.value = pairedBuffer.toList()
                        }
                    }
                }
                // BT Connection State
                7 -> {
                    val connected = msg.arg1 == 2
                    _btConnected.value = connected
                    if (connected) write2(3, 1)
                }
                9 -> {
                    val connected = msg.arg1 in 3..6
                    _btConnected.value = connected
                    if (connected) write2(3, 1)
                }
                // EXACT Topway A2DP Stream State (verified: w=19 a1=3 = playing)
                19 -> {
                    val playing = msg.arg1 == 3
                    if (playing != lastPlaying) {
                        lastPlaying = playing
                        emitCurrentNow()
                    }
                }
                // EXACT Topway Play/Pause State (verified: w=21 a1=0 = paused, a1=1 = playing)
                21 -> {
                    val playing = msg.arg1 == 1
                    if (playing != lastPlaying) {
                        lastPlaying = playing
                        emitCurrentNow()
                    }
                }
                // EXACT Topway ID3 Track Metadata (verified: w=55 o3=Title o4=Artist)
                55 -> {
                    val cleanTitle = cleanTopwayId3Field(obj3)
                    val cleanArtist = cleanTopwayId3Field(obj4)
                    if (cleanTitle.isBlank()) return

                    val now = SystemClock.elapsedRealtime()
                    // Drop stale echo of the previous track right after user taps Next/Prev
                    if (now < ignoreTitleUntilMs && cleanTitle.equals(skippedFromTitle, ignoreCase = true)) {
                        return
                    }

                    lastTitle = cleanTitle
                    lastArtist = cleanArtist
                    lastPlaying = true
                    emitCurrentNow()
                }
            }
        }
    }

    fun start() {
        try {
            val clazz = Class.forName("android.tw.john.TWUtil")
            val ctorInt = clazz.constructors.firstOrNull {
                it.parameterTypes.size == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            val instance = ctorInt?.newInstance(8) ?: clazz.getDeclaredConstructor().newInstance()
            twUtilInstance = instance

            write1IntMethod = clazz.methods.firstOrNull {
                it.name == "write" && it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType))
            }
            write2IntMethod = clazz.methods.firstOrNull {
                it.name == "write" && it.parameterTypes.contentEquals(
                    arrayOf(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                )
            }
            write3IntMethod = clazz.methods.firstOrNull {
                it.name == "write" && it.parameterTypes.contentEquals(
                    arrayOf(
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType
                    )
                )
            }

            val channels = shortArrayOf(
                513.toShort(),      // 0x0201
                769.toShort(),      // 0x0301
                (-25080).toShort(), // 0x9E08
                (-25059).toShort()  // 0x9E1D
            )

            val open2 = clazz.methods.firstOrNull {
                it.name == "open" && it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == ShortArray::class.java &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            }
            val open1 = clazz.methods.firstOrNull {
                it.name == "open" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == ShortArray::class.java
            }

            val openResult = if (open2 != null) {
                open2.invoke(instance, channels, 115200)
            } else {
                open1?.invoke(instance, channels)
            }

            val addHandlerMethod = clazz.methods.firstOrNull {
                it.name == "addHandler" && it.parameterTypes.size == 2
            }
            addHandlerMethod?.invoke(instance, "DashBox", handler)

            val startMethod = clazz.methods.firstOrNull {
                it.name == "start" && it.parameterTypes.isEmpty()
            }
            startMethod?.invoke(instance)

            isAvailable = (openResult as? Int) == 0
            debugStatus = if (isAvailable) "CONNECTED TWUtil(8) open=0" else "TWUtil(8) open=$openResult"

            if (isAvailable) {
                write1(8)
                write2(3, 1)
                write2(3, 2)
            }
        } catch (e: ClassNotFoundException) {
            isAvailable = false
            debugStatus = "Not a Topway TWUtil ROM"
        } catch (e: Throwable) {
            isAvailable = false
            debugStatus = "TWUtil(8) err: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    fun activateBluetoothAudioSource() {
        if (!isAvailable) return
        write3(40465, 192, 8)
        write2(46, 1)
    }

    fun releaseBluetoothAudioSource() {
        if (!isAvailable) return
        write3(40465, 192, 136)
        write2(46, 0)
    }

    fun sendMediaCommand(command: MediaCommand): Boolean {
        if (!isAvailable) return false
        activateBluetoothAudioSource()
        return when (command) {
            MediaCommand.PLAY_PAUSE -> {
                // Optimistically flip Play/Pause UI immediately (synced when w=21/w=19 arrives)
                lastPlaying = !lastPlaying
                emitCurrentNow()
                write2(20, 0)
            }
            MediaCommand.NEXT -> {
                skippedFromTitle = lastTitle
                ignoreTitleUntilMs = SystemClock.elapsedRealtime() + 1_500L
                lastPlaying = true
                write2(20, 2)
            }
            MediaCommand.PREVIOUS -> {
                skippedFromTitle = lastTitle
                ignoreTitleUntilMs = SystemClock.elapsedRealtime() + 1_500L
                lastPlaying = true
                write2(20, 3)
            }
        }
    }

    private fun emitCurrentNow() {
        if (lastTitle.isBlank()) return
        _snapshot.value = PlaybackSnapshot(
            source = AudioSource.BLUETOOTH_A2DP,
            track = TrackIdentity(
                title = lastTitle,
                artist = lastArtist,
                durationMs = 0L
            ),
            isPlaying = lastPlaying,
            reportedPositionMs = -1L,
            snapshotElapsedMs = SystemClock.elapsedRealtime(),
            captureTier = CaptureTier.MCU_BROADCAST,
            sourcePackage = "com.tw.bt"
        )
    }

    private fun extractTwStrings(obj: Any?): List<String?> {
        if (obj == null) return emptyList()
        if (obj is String) return listOf(obj.trim())
        if (obj is ByteArray) return listOf(obj.toString(Charsets.UTF_8).trim())

        return try {
            val c = obj.javaClass
            val names = listOf("obj1", "obj2", "obj3", "obj4", "obj5")
            val extracted = names.map { name ->
                val v = c.fields.firstOrNull { it.name == name }?.get(obj)
                when (v) {
                    is String -> v.trim()
                    is ByteArray -> v.toString(Charsets.UTF_8).trim()
                    else -> null
                }
            }
            if (extracted.any { !it.isNullOrBlank() }) extracted else emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun write1(cmd: Int): Boolean {
        val inst = twUtilInstance ?: return false
        val m = write1IntMethod ?: return false
        return try {
            m.invoke(inst, cmd)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun write2(cmd: Int, a1: Int): Boolean {
        val inst = twUtilInstance ?: return false
        val m = write2IntMethod ?: return false
        return try {
            m.invoke(inst, cmd, a1)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun write3(cmd: Int, a1: Int, a2: Int): Boolean {
        val inst = twUtilInstance ?: return false
        val m = write3IntMethod ?: return false
        return try {
            m.invoke(inst, cmd, a1, a2)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        // Strips trailing garbage digits appended by Topway's C++ BT UART buffer (e.g. "Joji11719" -> "Joji")
        private val TRAILING_STUCK_DIGITS = Regex("""(?<=\p{L})\d{3,}$""")
        private val TRAILING_SEPARATED_BIG_NUM = Regex("""\s+\d{4,}$""")
        private val CONTROL_CHARS = Regex("""[\u0000-\u001F\u007F]""")

        internal fun cleanTopwayId3Field(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var s = raw
                .replace(CONTROL_CHARS, "")
                .trim()
                .replace(TRAILING_STUCK_DIGITS, "")
                .replace(TRAILING_SEPARATED_BIG_NUM, "")
                .trim()
            if (s.matches(Regex("""^[\d\s:+\-./()]+$"""))) return ""
            if (s.equals("unknown", ignoreCase = true) || s.equals("null", ignoreCase = true)) return ""
            return s
        }
    }
}
