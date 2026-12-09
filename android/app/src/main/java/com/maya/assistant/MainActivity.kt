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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MayaScreen() }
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

    var message by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var messages by remember {
        mutableStateOf(listOf("नमस्ते! मैं Maya हूँ। आप मुझसे क्या बात करना चाहते हैं?"))
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val speechEngine = remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("hi", "IN")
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

    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Text("Maya AI", style = MaterialTheme.typography.headlineLarge)
            Text("आपकी हिंदी सहायक", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(messages) { item ->
                    Text(item, modifier = Modifier.padding(vertical = 8.dp))
                }
            }

            if (isLoading) {
                Text("Maya सोच रही है...")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    enabled = !isLoading,
                    onClick = {
                        if (
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            startListening()
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                ) {
                    Text("🎤")
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("यहाँ लिखें...") },
                    enabled = !isLoading
                )

                Spacer(modifier = Modifier.width(6.dp))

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
                                    val localMemoryAnswer = handleLocalMemory(context, question)
                                    if (localMemoryAnswer != null) {
                                        localMemoryAnswer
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

                                    val connection = (URL(
                                        "http://127.0.0.1:45829/v1/chat/completions"
                                    ).openConnection() as HttpURLConnection).apply {
                                        requestMethod = "POST"
                                        connectTimeout = 10000
                                        readTimeout = 180000
                                        doOutput = true
                                        setRequestProperty(
                                            "Content-Type",
                                            "application/json"
                                        )
                                    }

                                    try {
                                        connection.outputStream.use {
                                            it.write(payload.toString().toByteArray(Charsets.UTF_8))
                                        }

                                        val code = connection.responseCode
                                        val stream = if (code in 200..299) {
                                            connection.inputStream
                                        } else {
                                            connection.errorStream
                                        }

                                        val response = stream.bufferedReader().use {
                                            it.readText()
                                        }

                                        if (code !in 200..299) {
                                            throw Exception("Server Error $code: $response")
                                        }

                                        JSONObject(response)
                                            .getJSONArray("choices")
                                            .getJSONObject(0)
                                            .getJSONObject("message")
                                            .getString("content")
                                            .trim()
                                    } finally {
                                        connection.disconnect()
                                    }
                                    }
                                } catch (e: Exception) {
                                    "माफ़ कीजिए, AI से जवाब नहीं मिला। ${e.message ?: "कनेक्शन जाँचें।"}"
                                }

                                mainHandler.post {
                                    messages = messages + "Maya: $answer"
                                    speechEngine.value?.speak(
                                        answer,
                                        TextToSpeech.QUEUE_FLUSH,
                                        null,
                                        "maya-answer"
                                    )
                                    isLoading = false
                                }
                            }.start()
                        }
                    }
                ) {
                    Text("भेजें")
                }
            }
        }
    }
}
