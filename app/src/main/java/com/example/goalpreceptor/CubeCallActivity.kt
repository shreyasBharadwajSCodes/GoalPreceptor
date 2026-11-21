package com.example.goalpreceptor

import android.app.NotificationManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class CubeCallActivity : ComponentActivity() {
    private var answered by mutableStateOf(false)
    private var ringtone: Ringtone? = null
    private var speaker: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val contact = intent.getStringExtra("contact").orEmpty()
        if (intent.data?.pathSegments?.firstOrNull() == "answer" || savedInstanceState?.getBoolean("answered") == true) {
            answer()
        }
        setContent {
            LaunchedEffect(answered) {
                if (!answered) {
                    delay(45_000)
                    hangUp()
                }
            }
            BackHandler { hangUp() }
            MaterialTheme(colorScheme = GoalTheme.UltraDark.colors) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                    ) {
                        Text(contact, style = MaterialTheme.typography.headlineLarge)
                        if (answered) {
                            Button(onClick = ::hangUp) { Text(stringResource(R.string.end_reminder_call)) }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                TextButton(onClick = ::hangUp) { Text(stringResource(R.string.decline_reminder_call)) }
                                Button(onClick = ::answer) { Text(stringResource(R.string.answer_reminder_call)) }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!answered) {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            ringtone?.isLooping = true
            ringtone?.play()
        }
    }

    override fun onStop() {
        ringtone?.stop()
        ringtone = null
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("answered", answered)
    }

    private fun answer() {
        if (answered) return
        answered = true
        ringtone?.stop()
        dismissNotification()
        speaker = TextToSpeech(this) { status ->
            runOnUiThread {
                if (!isFinishing && !isDestroyed && status == TextToSpeech.SUCCESS) {
                    speaker?.speak(intent.getStringExtra("title").orEmpty(), TextToSpeech.QUEUE_FLUSH, null, "activity")
                }
            }
        }
    }

    private fun dismissNotification() {
        getSystemService(NotificationManager::class.java).cancel(intent.data?.lastPathSegment, 1)
    }

    private fun hangUp() {
        dismissNotification()
        finish()
    }

    override fun onDestroy() {
        speaker?.stop()
        speaker?.shutdown()
        super.onDestroy()
    }
}
