package dev.glidecue

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

internal val colors = darkColorScheme(
    primary = Color(0xff92efd5), secondary = Color(0xffaccaff),
    background = Color(0xff101620), surface = Color(0xff1c2736)
)

@Composable
internal fun Screen(heading: String, content: @Composable ColumnScope.() -> Unit) {
    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(
                Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Image(painterResource(R.drawable.icon), null, Modifier.size(56.dp))
                Text(heading, style = MaterialTheme.typography.headlineLarge)
                content()
            }
        }
    }
}

class Main : ComponentActivity() {
    internal var timings by mutableStateOf(emptyList<String>())
    internal var connected by mutableStateOf(false)
    override fun onResume() {
        super.onResume()
        connected = Cue.active != null
        timings = VoiceTimings.report()
    }

    internal val voice by lazy { HomeVoice(this) }
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && voice.running) {
            voice.stop()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.filterTouchesWhenObscured = true
        retireLogin()
        setContent { Home(this) }
    }
    override fun onStop() {
        voice.stop()
        super.onStop()
    }
}
