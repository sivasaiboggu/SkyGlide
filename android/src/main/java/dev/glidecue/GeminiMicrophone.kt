package dev.glidecue

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Start solely from a visible, consented Activity. Never restart on boot or process death. */
class GeminiMicrophone : Service() {
    private var task: Job? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "microphone" || task != null) {
            task?.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("gemini","Gemini voice",NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 0, Intent(this,GeminiMicrophone::class.java).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(76,Notification.Builder(this,"gemini").setSmallIcon(R.drawable.icon)
                .setContentTitle("SkyGlide voice task").setContentText("Tap to stop sharing with Google")
                .setContentIntent(stop).setOngoing(true).build())
            val cue = requireNotNull(Cue.active)
            task = cue.googleSession(intent.getLongExtra("session",-1), "", intent.getBooleanExtra("preview",true))
            task?.invokeOnCompletion { stopSelf() }
        } catch (_: Exception) {
            android.widget.Toast.makeText(this,"Microphone unavailable. Check permission and Accessibility.",android.widget.Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() { task?.cancel(); super.onDestroy() }
}

/** PCM packet memory belongs to one turn. Reuse the same utterance for fallback. */
internal class GeminiAudio(private val cue: Cue,private val show: suspend (String)->Unit) {
    val bytes = ByteArray(16000*2*12)
    private var size=0
    var started=false
        private set
    private var finished=false
    suspend fun collect(emit:suspend (ByteArray)->Unit) {
        if (finished) return
        if (started) throw AccountFailure("Audio stream interrupted. Ask again.")
        if (cue.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw AccountFailure("Allow microphone access or type a request.")
        val buffer=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        if (buffer<=0) throw AccountFailure("This microphone cannot record mono 16 kHz audio.")
        val mic=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(buffer,16384))
        try {
            mic.startRecording()
            if (mic.recordingState!=AudioRecord.RECORDSTATE_RECORDING) throw AccountFailure("Microphone busy. Close other recorders.")
            started=true
            show("Listening…")
            var speech=0
            var quiet=0
            while (size+1280<=bytes.size) {
                currentCoroutineContext().ensureActive()
                val count=mic.read(bytes,size,1280,AudioRecord.READ_BLOCKING)
                if (count<=0 || count%2!=0) throw AccountFailure("Microphone disconnected.")
                var energy=0L
                for (i in size until size+count step 2) {
                    val sample=(bytes[i].toInt() and 255) or (bytes[i+1].toInt() shl 8)
                    energy+=sample*sample
                }
                emit(bytes.copyOfRange(size,size+count))
                size+=count
                if (energy>count/2*180L*180L) { speech+=count;quiet=0 } else quiet+=count
                if (speech>=5120 && quiet>=23040) { finished=true;break }
            }
            if (!finished) throw AccountFailure(if (speech<5120) "No clear speech. Check your microphone." else "Pause after a shorter request.")
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
        show("Checking…")
    }
    fun wav():ByteArray {
        check(finished)
        return ByteBuffer.allocate(size+44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36+size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(size).put(bytes,0,size).array()
    }
}
