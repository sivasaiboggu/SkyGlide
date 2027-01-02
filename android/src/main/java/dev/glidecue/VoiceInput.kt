package dev.glidecue

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal fun supportedInput(rate:Int, channels:Int, format:Int) =
    rate==16000 && channels==1 && format==AudioFormat.ENCODING_PCM_16BIT

// OEMs can omit these effects or already apply them to a capture source.
internal class VoiceEffects(session:Int) {
    private val echo=if (session>0) runCatching { AcousticEchoCanceler.create(session) }.getOrNull() else null
    private val noise=if (session>0) runCatching { NoiseSuppressor.create(session) }.getOrNull() else null
    private fun enable(effect:AudioEffect?) = runCatching {
        if (effect!=null && !effect.enabled) effect.enabled=true
        effect?.enabled==true
    }.getOrDefault(false)
    val status="Echo control "+(if(enable(echo)) "on" else "unconfirmed")+
        " · Noise suppression "+(if(enable(noise)) "on" else "unconfirmed")
    fun close() {
        runCatching { echo?.release() }
        runCatching { noise?.release() }
    }
}

internal class VoiceInput(val recorder:AudioRecord, private val effects:VoiceEffects) {
    fun close() {
        runCatching { recorder.stop() }
        effects.close()
        recorder.release()
    }
}

// Retry initialization only. Once audio leaves the recorder, never splice
// another route or upload a second recording as part of this utterance.
internal suspend fun openVoiceInput(context:Context, capacity:Int):VoiceInput {
    for (source in listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION,MediaRecorder.AudioSource.VOICE_RECOGNITION)) {
        currentCoroutineContext().ensureActive()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw AccountFailure("Allow microphone access or use typing.")
        var recorder:AudioRecord?=null
        var effects:VoiceEffects?=null
        var handedOff=false
        try {
            val mic=AudioRecord(source,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,capacity)
            recorder=mic
            if (mic.state==AudioRecord.STATE_INITIALIZED && supportedInput(mic.sampleRate,mic.channelCount,mic.audioFormat)) {
                val fx=VoiceEffects(mic.audioSessionId)
                effects=fx
                currentCoroutineContext().ensureActive()
                mic.startRecording()
                if (mic.recordingState==AudioRecord.RECORDSTATE_RECORDING) {
                    currentCoroutineContext().ensureActive()
                    handedOff=true
                    return VoiceInput(mic,fx)
                }
            }
        } catch (denied:SecurityException) {
            throw AccountFailure("Android blocked recording. Check microphone permission and privacy controls.")
        } catch (cancelled:kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_:IllegalArgumentException) {
            // Unsupported source on this device.
        } catch (_:IllegalStateException) {
            // Audio server or route changed during initialization.
        } finally {
            if (!handedOff) {
                effects?.close()
                recorder?.release()
            }
        }
        if (source==MediaRecorder.AudioSource.VOICE_COMMUNICATION) delay(120)
    }
    throw AccountFailure("Could not start 16 kHz mono PCM16 input. Close other recorders and run the mic test.")
}
