package com.example.techtech

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.techtech.ui.theme.TechtechTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

// what the sensors should do, null while the screen is paused (= sensors off)
data class SensorConfig(val gestures: Boolean, val earSpeak: Boolean, val tilt: Float, val slow: Boolean)

class CardsActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private lateinit var prefs: Prefs
    private val sensorConfig = mutableStateOf<SensorConfig?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        tts = TextToSpeech(this, this)

        val mode = intent.getStringExtra("mode") ?: "all"
        val deckId = intent.getLongExtra("deck_id", 0)
        val title = intent.getStringExtra("title") ?: ""

        setContent {
            TechtechTheme {
                CardsScreen(
                    mode = mode,
                    deckId = deckId,
                    title = if (mode == "deck") title else "Review all",
                    config = sensorConfig.value,
                    speak = { speak(it) },
                    goBack = { finish() }
                )
            }
        }
    }

    // sensors only run while the screen is actually visible
    override fun onResume() {
        super.onResume()
        sensorConfig.value = SensorConfig(
            gestures = prefs.gestures,
            earSpeak = prefs.earSpeak,
            tilt = prefs.tilt,
            slow = prefs.batterySaver && isBatteryLow()
        )
    }

    override fun onPause() {
        sensorConfig.value = null
        super.onPause()
    }

    // ACTION_BATTERY_CHANGED is a sticky broadcast so we can just read the last value
    private fun isBatteryLow(): Boolean {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (level < 0 || scale <= 0) return false
        return !charging && level * 100 / scale <= 15
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = if (prefs.voice == "US") Locale.US else Locale.UK
            ttsReady = true
        }
    }

    private fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word")
        } else {
            Toast.makeText(this, "Voice is not ready yet", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun CardsScreen(
    mode: String,
    deckId: Long,
    title: String,
    config: SensorConfig?,
    speak: (String) -> Unit,
    goBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val currentSpeak by rememberUpdatedState(speak)

    val cards = remember { mutableStateListOf<WordCard>() }
    var index by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var learned by remember { mutableIntStateOf(0) }
    var repeat by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) {
            if (mode == "deck") DBHelper.get(context).getCards(deckId) else DBHelper.get(context).getCards()
        }
        cards.addAll(list)
        loaded = true
    }

    fun markLearned() {
        if (index >= cards.size) return
        val c = cards[index]
        cards[index] = c.copy(status = "learned")
        learned++
        index++
        scope.launch(Dispatchers.IO) { DBHelper.get(context).updateStatus(c.id, "learned") }
    }

    // card goes to the end of the list so it comes up again this round
    fun markRepeat() {
        if (index >= cards.size) return
        val c = cards.removeAt(index)
        cards.add(c.copy(status = "repeat"))
        repeat++
        scope.launch(Dispatchers.IO) { DBHelper.get(context).updateStatus(c.id, "repeat") }
    }

    fun shuffle() {
        if (cards.size < 2) return
        val list = cards.shuffled()
        cards.clear()
        cards.addAll(list)
        index = 0
        Toast.makeText(context, "Shuffled", Toast.LENGTH_SHORT).show()
    }

    // re-registers when the config changes (settings, pause/resume)
    DisposableEffect(config) {
        if (config == null) return@DisposableEffect onDispose { }

        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        var tilted = false
        var lastShake = 0L
        var wasNear = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val total = sqrt(x * x + y * y + z * z)

                    if (total > 25 && System.currentTimeMillis() - lastShake > 1000) {
                        lastShake = System.currentTimeMillis()
                        shuffle()
                    }

                    // x goes negative when the phone tilts right, positive when it tilts left
                    if (!tilted && total < 12) {
                        if (x < -config.tilt) {
                            tilted = true
                            markLearned()
                        } else if (x > config.tilt) {
                            tilted = true
                            markRepeat()
                        }
                    }
                    if (abs(x) < 3) tilted = false
                }

                if (event.sensor.type == Sensor.TYPE_PROXIMITY) {
                    val near = event.values[0] < event.sensor.maximumRange
                    if (near && !wasNear && index < cards.size) {
                        currentSpeak(cards[index].word)
                    }
                    wasNear = near
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        if (config.gestures && accelerometer != null) {
            // battery saver: NORMAL is slower than UI, tilting still works just a bit less snappy
            val delay = if (config.slow) SensorManager.SENSOR_DELAY_NORMAL else SensorManager.SENSOR_DELAY_UI
            sensorManager.registerListener(listener, accelerometer, delay)
        }
        if (config.earSpeak && proximity != null) {
            sensorManager.registerListener(listener, proximity, SensorManager.SENSOR_DELAY_NORMAL)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    Scaffold(
        topBar = {
            TopBar(title, onBack = goBack) {
                if (index < cards.size) {
                    Text("${index + 1} / ${cards.size}", modifier = Modifier.padding(end = 16.dp))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            if (!loaded) {
                Text("Loading...")
            } else if (cards.isEmpty()) {
                EmptyState("No words here yet.\nGenerate a deck on the main screen first.", "Back", goBack)
            } else if (index >= cards.size) {
                FinishedView(learned, repeat, onAgain = { index = 0; learned = 0; repeat = 0 }, goBack = goBack)
            } else {
                val card = cards[index]

                LinearProgressIndicator(
                    progress = { index.toFloat() / cards.size },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    sensorHint(config),
                    fontSize = 12.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(vertical = 8.dp)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    WordCardView(card)
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    ActionButton(Icons.Filled.PlayArrow, "Listen") { speak(card.word) }
                    ActionButton(Icons.Filled.Refresh, "Shuffle") { shuffle() }
                    ActionButton(Icons.Filled.Share, "Share") { shareCard(context, card) }
                    ActionButton(Icons.Filled.Search, "YouGlish") { openYouGlish(context, card.word) }
                    ActionButton(Icons.Filled.Create, "Sentence") {
                        context.startActivity(
                            Intent(context, SentenceActivity::class.java)
                                .putExtra("card_id", card.id)
                                .putExtra("word", card.word)
                                .putExtra("example", card.example1)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { markRepeat() }, modifier = Modifier.weight(1f).height(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                        Text("Repeat")
                    }
                    Button(onClick = { markLearned() }, modifier = Modifier.weight(1f).height(52.dp)) {
                        Text("Learned")
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
fun FinishedView(learned: Int, repeat: Int, onAgain: () -> Unit, goBack: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Round done!", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Learned: $learned\nTo repeat: $repeat", textAlign = TextAlign.Center, fontSize = 18.sp)
            Spacer(Modifier.height(20.dp))
            Row {
                OutlinedButton(onClick = goBack) { Text("Back") }
                Spacer(Modifier.width(12.dp))
                Button(onClick = onAgain) { Text("Go again") }
            }
        }
    }
}

fun sensorHint(config: SensorConfig?): String {
    if (config == null) return ""
    var hint = ""
    if (config.gestures) hint += "Tilt right = learned, tilt left = repeat, shake = shuffle. "
    if (config.earSpeak) hint += "Phone to ear = listen. "
    if (config.slow) hint += "(battery saver on)"
    if (hint == "") hint = "Gestures are off, you can turn them on in settings"
    return hint.trim()
}

fun shareCard(context: Context, card: WordCard) {
    var text = card.word
    if (card.transcription != "") text += " " + card.transcription
    text += " - " + card.meaning
    if (card.example1 != "") text += "\n\nExample: " + card.example1
    if (card.antiExample != "") text += "\nDon't say: " + card.antiExample
    text += "\n\n(sent from techtech)"

    val intent = Intent(Intent.ACTION_SEND)
        .putExtra(Intent.EXTRA_TEXT, text)
        .setType("text/plain")
    context.startActivity(Intent.createChooser(intent, "Share card"))
}

fun openYouGlish(context: Context, word: String) {
    val url = "https://youglish.com/pronounce/" + Uri.encode(word) + "/english"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        Toast.makeText(context, "Can't open the browser", Toast.LENGTH_SHORT).show()
    }
}
