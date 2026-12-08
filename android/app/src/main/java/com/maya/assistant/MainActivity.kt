package com.maya.assistant

import android.os.Bundle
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MayaScreen() }
    }
}

@Composable
fun MayaScreen() {
    var message by remember { mutableStateOf("") }
    var messages by remember {
        mutableStateOf(listOf("नमस्ते! मैं Maya हूँ। आप मुझसे क्या बात करना चाहते हैं?"))
    }

    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Text("Maya AI", style = MaterialTheme.typography.headlineLarge)
            Text("आपकी हिंदी सहायक", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(messages) { item ->
                    Text(item, modifier = Modifier.padding(vertical = 8.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("यहाँ लिखें...") }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = {
                    if (message.isNotBlank()) {
                        messages = messages + "आप: $message"
                        message = ""
                    }
                }) {
                    Text("भेजें")
                }
            }
        }
    }
}
