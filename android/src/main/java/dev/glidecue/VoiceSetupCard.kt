package dev.glidecue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun VoiceSetupCard(
    input: LocalVoiceInput,
    checking: Boolean,
    detail: String,
    allowMicrophone: () -> Unit,
    appPermissions: () -> Unit,
    checkSpeech: () -> Unit,
    stopCheck: () -> Unit
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Microphone check", style = MaterialTheme.typography.titleMedium)
            Text("Check local speech without Gemini or Accessibility. The check does not save what you say.")
            Text(when (input) {
                LocalVoiceInput.ANDROID_TOO_OLD -> "On-device speech needs Android 12 or newer."
                LocalVoiceInput.NO_SERVICE -> "Android did not find an on-device recognizer. Check your phone’s speech settings and language downloads, then return here."
                LocalVoiceInput.NEEDS_PERMISSION -> "Microphone permission is off. Allow it to run a check. Granting permission does not start listening."
                LocalVoiceInput.CAN_TEST -> "Microphone permission is allowed. Test the current language to check whether speech is recognized."
            })
            when {
                checking -> OutlinedButton(stopCheck) { Text("Stop speech check") }
                input == LocalVoiceInput.CAN_TEST -> OutlinedButton(checkSpeech) { Text("Test local speech") }
                input == LocalVoiceInput.NEEDS_PERMISSION -> {
                    OutlinedButton(allowMicrophone) { Text("Allow microphone") }
                    TextButton(appPermissions) { Text("Open app permissions") }
                }
            }
            Text(detail, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.primary)
        }
    }
}
