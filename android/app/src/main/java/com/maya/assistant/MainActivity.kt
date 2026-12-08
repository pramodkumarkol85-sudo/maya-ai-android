package com.maya.assistant

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MayaScreen() }
    }
}

@Composable
fun MayaScreen() {
    var message by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var messages by remember {
        mutableStateOf(listOf("नमस्ते! मैं Maya हूँ। आप मुझसे क्या बात करना चाहते हैं?"))
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }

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
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("यहाँ लिखें...") },
                    enabled = !isLoading
                )

                Spacer(modifier = Modifier.width(8.dp))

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
                                        put("max_tokens", 120)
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
                                } catch (e: Exception) {
                                    "माफ़ कीजिए, AI से जवाब नहीं मिला। ${e.message ?: "कनेक्शन जाँचें।"}"
                                }

                                mainHandler.post {
                                    messages = messages + "Maya: $answer"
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
