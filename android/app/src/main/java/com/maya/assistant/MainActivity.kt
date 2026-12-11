package com.maya.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MayaScreen() }
    }
}

private fun handleLocalMath(question: String): String? {
    val q = question.trim()
    val pattern = Regex(
        """(?i)^(?:maya[\s,]*)?(?:solve\s*)?(-?\d+(?:\.\d+)?)\s*([+\-*/×÷])\s*(-?\d+(?:\.\d+)?)(?:\s*(?:kitna\s+(?:hota\s+hai|hoga)|कितना\s+(?:होता\s+है|होगा)|हल\s+करो))?[?.!।]*$"""
    )
    val match = pattern.matchEntire(q) ?: return null
    val left = match.groupValues[1].toBigDecimalOrNull() ?: return null
    val right = match.groupValues[3].toBigDecimalOrNull() ?: return null

    val result = when (match.groupValues[2]) {
        "+" -> left.add(right)
        "-" -> left.subtract(right)
        "*", "×" -> left.multiply(right)
        "/", "÷" -> {
            if (right.compareTo(java.math.BigDecimal.ZERO) == 0) {
                return "शून्य से भाग नहीं किया जा सकता।"
            }
            left.divide(right, 8, java.math.RoundingMode.HALF_UP)
        }
        else -> return null
    }

    return "जवाब है: ${result.stripTrailingZeros().toPlainString()}"
}

private fun handleLocalKnowledge(question: String): String? {
    val q = question.trim().lowercase(Locale.ROOT)
        .trim()

    val asksIndiaCapital =
        q.contains("bharat ki rajdhani") ||
        q.contains("india ki capital") ||
        q.contains("capital of india") ||
        q.contains("भारत की राजधानी") ||
        q.contains("भारत की कैपिटल")

    return if (asksIndiaCapital) "भारत की राजधानी नई दिल्ली है।" else null
}


private fun fetchWikipediaAnswer(question: String): String? {
    val q = question.trim()
    val lower = q.lowercase(Locale.ROOT)

    // निजी सवालों को सार्वजनिक खोज सेवा पर न भेजें।
    if (lower.contains("mera naam") || lower.contains("my name") ||
        q.contains("मेरा नाम") || lower.startsWith("mujhe ") ||
        lower.startsWith("main ")) return null

    fun getJson(address: String): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL(address).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "MayaAI/1.0 (Android)")
            }
            connection = conn
            if (conn.responseCode !in 200..299) null
            else JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    return try {
        val encodedQuery = java.net.URLEncoder.encode(q.take(180), "UTF-8")
        val searchUrl =
            "https://hi.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedQuery&format=json&utf8=1&srlimit=1"
        val search = getJson(searchUrl) ?: return null
        val results = search.getJSONObject("query").getJSONArray("search")
        if (results.length() == 0) return null

        val title = results.getJSONObject(0).getString("title")
        val encodedTitle = java.net.URLEncoder.encode(title, "UTF-8")
        val detailUrl =
            "https://hi.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&exintro=1&exsentences=3&titles=$encodedTitle&format=json"
        val details = getJson(detailUrl) ?: return null
        val pages = details.getJSONObject("query").getJSONObject("pages")
        val keys = pages.keys()
        if (!keys.hasNext()) return null

        val extract = pages.getJSONObject(keys.next()).optString("extract").trim()
        if (extract.length < 25) null
        else "विकिपीडिया के अनुसार: ${extract.take(650)}"
    } catch (_: Exception) {
        null
    }
}

private fun handleLocalMemory(context: android.content.Context, question: String): String? {
    val prefs = context.getSharedPreferences("maya_memory", android.content.Context.MODE_PRIVATE)

    if (!prefs.contains("user_name")) {
        prefs.edit().putString("user_name", "Pramod").apply()
    }

    val q = question.trim()
    val lower = q.lowercase(Locale.ROOT)

    val asksName = lower.contains("mera naam kya hai") ||
        q.contains("मेरा नाम क्या है") ||
        lower.contains("what is my name") ||
        lower.contains("mera naam batao")

    if (asksName) {
        val name = prefs.getString("user_name", "Pramod") ?: "Pramod"
        return "आपका नाम $name है।"
    }

    val patterns = listOf(
        Regex("""(?i)^(?:maya[\s,]*)?(?:mera naam|my name is)\s+(.+?)\s*(?:hai)?[.!?।]*$"""),
        Regex("""^मेरा नाम\s+(.+?)\s*(?:है)?[.!?।]*$""")
    )

    for (pattern in patterns) {
        val match = pattern.find(q) ?: continue
        val name = match.groupValues[1].trim()
            .replace(Regex("""(?i)\s+hai$"""), "")
            .replace(Regex("""\s+है$"""), "")
            .trim()
            .trimEnd('.', '!', '?', '।')

        if (name.length in 2..30 &&
            Regex("""[\p{L}][\p{L}\s'-]*""").matches(name)
        ) {
            prefs.edit().putString("user_name", name).apply()
            return "ठीक है, मैंने आपका नाम $name याद रख लिया है।"
        }
    }

    return null
}

@Composable
fun MayaScreen() {
    val context = LocalContext.current
    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(ImageDecoderDecoder.Factory()) }
            .build()
    }

    var message by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var messages by remember {
        mutableStateOf(listOf("नमस्ते! मैं Maya हूँ। आप मुझसे क्या बात करना चाहते हैं?"))
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val speechEngine = remember { mutableStateOf<TextToSpeech?>(null) }
    val isSpeaking = remember { mutableStateOf(false) }
    val avatarScale by animateFloatAsState(
        targetValue = if (isSpeaking.value) 1.08f else 1f,
        animationSpec = tween(durationMillis = 450),
        label = "mayaAvatarScale"
    )

    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("hi", "IN")
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { isSpeaking.value = true }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { isSpeaking.value = false }
                    }
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { isSpeaking.value = false }
                    }
                })
            }
        }
        speechEngine.value = engine

        onDispose {
            engine?.stop()
            engine?.shutdown()
            speechEngine.value = null
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()

            if (!spoken.isNullOrBlank()) {
                message = spoken
            }
        }
    }

    val startListening = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Maya से बोलिए")
        }
        speechLauncher.launch(intent)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            messages = messages + "Maya: माइक्रोफोन की अनुमति नहीं मिली।"
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB388FF),
            background = Color(0xFF080B35),
            surface = Color(0xFF17134B),
            onSurface = Color.White
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF080B35)) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Surface(
                    Modifier.fillMaxWidth(),
                    color = Color(0xFF21134F),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = R.drawable.maya_dance,
                            imageLoader = imageLoader,
                            contentDescription = "Maya dancing avatar",
                            modifier = Modifier.size(96.dp).graphicsLayer(scaleX = avatarScale, scaleY = avatarScale),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Maya AI ♡", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            Text("आपकी हिंदी AI साथी", color = Color(0xFFD8C7FF))
                            Text("● ऑनलाइन", color = Color(0xFF78F0A5))
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("नमस्ते! मैं Maya हूँ ❤️", color = Color(0xFFE4D5FF), style = MaterialTheme.typography.titleMedium)
                Text("आप मुझसे कुछ भी पूछ सकते हैं।", color = Color(0xFFBDB5E8))
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages) { item ->
                        val isUser = item.startsWith("आप:")
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                color = if (isUser) Color(0xFF5631A8) else Color(0xFF211B55),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.widthIn(max = 300.dp)
                            ) {
                                Text(
                                    item.removePrefix("आप:").removePrefix("Maya:").trim(),
                                    Modifier.padding(14.dp),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                if (isLoading) {
                    Text("✨ Maya सोच रही है...", color = Color(0xFFD8C7FF), modifier = Modifier.padding(vertical = 8.dp))
                }

                Surface(
                    Modifier.fillMaxWidth(),
                    color = Color(0xFF17134B),
                    shape = RoundedCornerShape(26.dp)
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = !isLoading,
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    startListening()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF713FE0))
                        ) { Text("🎤") }

                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Maya से बात करें...") },
                            enabled = !isLoading,
                            shape = RoundedCornerShape(20.dp),
                            singleLine = true
                        )
                        Spacer(Modifier.width(6.dp))

                        Button(
                            enabled = !isLoading && message.isNotBlank(),
                            onClick = {
                                val question = message.trim()
                                if (question.isNotEmpty()) {
                                    messages = messages + "आप: $question"
                                    message = ""
                                    isLoading = true

                                    Thread {
                                        val answer = try {
                                            val localAnswer = handleLocalMath(question) ?: handleLocalKnowledge(question) ?: handleLocalMemory(context, question) ?: fetchWikipediaAnswer(question)
                                            if (localAnswer != null) {
                                                localAnswer
                                            } else {
                                                val payload = JSONObject().apply {
                                                    put("messages", JSONArray().apply {
                                                        put(JSONObject().apply {
                                                            put("role", "system")
                                                            put("content", "तुम Maya हो। सरल और स्वाभाविक हिंदी में जवाब दो। हमेशा सही और छोटे जवाब दो। गणित में सही उत्तर दो।")
                                                        })
                                                        put(JSONObject().apply {
                                                            put("role", "user")
                                                            put("content", question)
                                                        })
                                                    })
                                                    put("temperature", 0.1)
                                                    put("max_tokens", 60)
                                                }
                                                val connection = (URL("http://127.0.0.1:45829/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                                                    requestMethod = "POST"
                                                    connectTimeout = 10000
                                                    readTimeout = 180000
                                                    doOutput = true
                                                    setRequestProperty("Content-Type", "application/json")
                                                }
                                                try {
                                                    connection.outputStream.use {
                                                        it.write(payload.toString().toByteArray(Charsets.UTF_8))
                                                    }
                                                    val code = connection.responseCode
                                                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                                                    val response = stream.bufferedReader().use { it.readText() }
                                                    if (code !in 200..299) throw Exception("Server Error $code: $response")
                                                    JSONObject(response).getJSONArray("choices").getJSONObject(0)
                                                        .getJSONObject("message").getString("content").trim()
                                                } finally {
                                                    connection.disconnect()
                                                }
                                            }
                                        } catch (e: Exception) {
                                            "माफ़ कीजिए, AI से जवाब नहीं मिला। ${e.message ?: "कनेक्शन जाँचें।"}"
                                        }
                                        mainHandler.post {
                                            messages = messages + "Maya: $answer"
                                            speechEngine.value?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "maya-answer")
                                            isLoading = false
                                        }
                                    }.start()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF713FE0))
                        ) { Text("भेजें") }
                    }
                }
            }
        }
    }
}
