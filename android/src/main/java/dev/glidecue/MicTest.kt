package dev.glidecue

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

// Independent of speech services. No files, permissions in the background,
// transcripts or network. Capture and playback are mutually exclusive.
class MicTest : Activity() {
    private val serial = Executors.newSingleThreadExecutor()
    private val session = AtomicInteger()
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private lateinit var status: TextView
    private lateinit var meter: ProgressBar
    private lateinit var record: Button
    private var focus: AudioFocusRequest? = null
    private var busy = false

    private lateinit var diagnostics: TextView
    private lateinit var checkSpeech: Button
    private var checking = false
    private var started = 0L
    private val doctor by lazy {
        LocalSpeechCheck(this, android.os.Handler(mainLooper), doctor = true) { running, detail ->
            checking = running
            record.isEnabled = !running
            checkSpeech.text = if (running) "Stop English check" else "Check English speech"
            if (detail.isNotEmpty()) status.text = "$detail · total ${SystemClock.elapsedRealtime() - started} ms"
        }
    }

    override fun onResume() {
        super.onResume()
        val restricted = Build.VERSION.SDK_INT >= 28 &&
            getSystemService(android.app.ActivityManager::class.java).isBackgroundRestricted
        diagnostics.text = doctorReport(
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            audio.isMicrophoneMute, audio.getDevices(AudioManager.GET_DEVICES_INPUTS).size,
            runCatching { GuideSpeech.LOCAL.available(this) }.getOrDefault(false), Cue.active != null,
            restricted, !getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (22 * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun line(label: String, size: Float = 16f) = TextView(this).apply {
            textSize = size
            text = label
            setPadding(0, pad / 2, 0, pad / 2)
            panel.addView(this)
        }
        fun action(label: String, work: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { work() }
            panel.addView(this)
        }
        line("Microphone test", 25f)
        line("Say a short phrase. SkyGlide records three seconds in memory, closes the microphone and plays it back aloud. Nothing is saved or sent.")
        meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).also {
            it.max = 100
            it.contentDescription = "Live input level"
            panel.addView(it)
        }
        status = line("Ready")
        status.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        record = action("Record and replay") {
            if (checking) return@action
            if (busy) stop("Test stopped")
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 8)
            else begin()
        }
        checkSpeech = action("Check English speech") {
            when {
                checking -> doctor.stop("English check stopped.")
                busy -> return@action
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 9)
                else -> {
                    started = SystemClock.elapsedRealtime()
                    doctor.start("en-IN")
                }
            }
        }
        line("Voice Doctor", 21f)
        diagnostics = line("")
        line("If a sideloaded app is blocked, review App info → More → Allow restricted settings only if you trust the build. If unavailable, check device policy or Advanced Protection. Do not disable protection.")
        action("Microphone and battery settings") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        line("If listening stops when another app opens, close calls and recorders, return to SkyGlide and start again. Check the microphone privacy switch and battery restrictions under App info.")
        action("Back to SkyGlide") { finish() }
        setContentView(ScrollView(this).apply { addView(panel) })
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 9) status.text = if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Permission granted. Tap Check English speech when ready."
        else "Permission denied. Allow microphone access in App info."
        if (code == 8) status.text = if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Permission granted. Tap Record and replay when ready."
        else "Permission denied. Allow microphone access in App info."
    }

    private fun stop(message: String) {
        session.incrementAndGet()
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        busy = false
        checkSpeech.isEnabled = true
        meter.progress = 0
        record.text = "Record and replay"
        status.text = message
    }

    private fun begin() {
        if (audio.isMicrophoneMute) return stop("Microphone muted. Check the privacy switch.")
        if (audio.getDevices(AudioManager.GET_DEVICES_INPUTS).isEmpty()) return stop("No microphone connected.")
        val id = session.incrementAndGet()
        fun update(block: () -> Unit) = runOnUiThread { if (session.get() == id) block() }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener {
                if (it < 0) update { stop("Audio interrupted. Close the other app and retry.") }
            }.build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            return stop("Audio is busy. End the call or close the other app.")
        focus = request
        busy = true
        checkSpeech.isEnabled = false
        status.text = "Recording · speak now"
        record.text = "Stop"
        serial.execute {
            val pcm = ShortArray(48000)
            var playing = false
            try {
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) return@execute update { stop("No compatible microphone. Reconnect the device.") }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    return@execute update { stop("Allow microphone access in App info.") }
                val input = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
                try {
                    check(input.state == AudioRecord.STATE_INITIALIZED)
                    val effects = listOfNotNull(
                        runCatching { AcousticEchoCanceler.create(input.audioSessionId) }.getOrNull(),
                        runCatching { NoiseSuppressor.create(input.audioSessionId) }.getOrNull())
                    try {
                        effects.forEach { runCatching { it.enabled = true } }
                        if (session.get() != id) return@execute
                        input.startRecording()
                        check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                        if (input.sampleRate != 16000 || input.channelCount != 1 ||
                            input.audioFormat != AudioFormat.ENCODING_PCM_16BIT)
                            return@execute update { stop("Unexpected input format. Reconnect a microphone supporting 16 kHz mono PCM16.") }
                        var route = input.routedDevice?.id
                        val captureStart = SystemClock.elapsedRealtime()
                        val deadline = captureStart + 5200
                        var pos = 0
                        while (pos < pcm.size && session.get() == id) {
                            if (SystemClock.elapsedRealtime() >= deadline)
                                return@execute update {
                                    stop(if (pos == 0) "Microphone opened but returned no audio. Check privacy settings and reconnect the input."
                                        else "Audio stopped during capture. Check the headset connection and retry.")
                                }
                            if (Build.VERSION.SDK_INT >= 29 && input.activeRecordingConfiguration?.isClientSilenced == true)
                                return@execute update { stop("Android silenced the microphone. Close other recording apps or turn microphone access on.") }
                            val currentRoute = input.routedDevice?.id
                            if (route == null) route = currentRoute
                            if (route != null && currentRoute != route)
                                return@execute update { stop("Audio route changed. Reconnect the microphone and retry.") }
                            val n = input.read(pcm, pos, minOf(640, pcm.size - pos), AudioRecord.READ_NON_BLOCKING)
                            check(n >= 0)
                            if (n == 0) { SystemClock.sleep(10); continue }
                            if (pos == 0) {
                                val delay = SystemClock.elapsedRealtime() - captureStart
                                val rate = input.sampleRate
                                update { status.text = "First audio · $delay ms · $rate Hz mono PCM16" }
                            }
                            var high = 0
                            for (j in pos until pos + n) high = maxOf(high, abs(pcm[j].toInt()))
                            pos += n
                            update { meter.progress = minOf(100, high / 64) }
                        }
                    } finally { effects.forEach { it.release() } }
                } finally { input.release() }
                if (session.get() != id) return@execute
                val issue = signalIssue(pcm)
                if (issue != null) return@execute update { stop(issue) }
                playing = true
                update { status.text = "Playing back · microphone off"; meter.progress = 0 }
                val track = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(
                    AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                try {
                    check(track.write(pcm, 0, pcm.size) == pcm.size)
                    if (session.get() != id) return@execute
                    track.play()
                    val deadline = SystemClock.elapsedRealtime() + 4500
                    while (session.get() == id && track.playbackHeadPosition < pcm.size) {
                        check(SystemClock.elapsedRealtime() < deadline)
                        SystemClock.sleep(20)
                    }
                } finally { track.release() }
                update { stop("Replay finished. Check media volume if you did not hear yourself.") }
            } catch (_: SecurityException) {
                update { stop("Permission denied. Allow microphone access in App info.") }
            } catch (_: RuntimeException) {
                update { stop(if (playing) "Playback failed. Check your output device." else "Microphone busy or disconnected. Close other audio apps and retry.") }
            } finally { pcm.fill(0) }
        }
    }

    override fun onPause() {
        if (checking) doctor.stop("English check stopped when SkyGlide lost focus.")
        if (busy) stop("Test stopped when SkyGlide lost focus.")
        super.onPause()
    }

    override fun onDestroy() {
        session.incrementAndGet()
        serial.shutdownNow()
        super.onDestroy()
    }
}
