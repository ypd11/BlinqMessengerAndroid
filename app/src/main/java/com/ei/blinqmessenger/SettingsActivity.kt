package com.ei.blinqmessenger

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ei.blinqmessenger.ui.theme.BlinqMessengerTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val prefs = getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE)
            BlinqMessengerTheme(themeColor = prefs.getString("theme", "#1d9bf0").orEmpty()) {
                SettingsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE) }
    val theme = MaterialTheme.colorScheme.primary
    var showNotifications by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_SHOW_NOTIFICATIONS, true)) }
    var directMessageNotifications by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_DIRECT_MESSAGE_NOTIFICATIONS, true)) }
    var openChatOnMessage by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_OPEN_CHAT_ON_MESSAGE, false)) }
    var playSounds by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_PLAY_SOUNDS, true)) }
    var sendTypingIndicators by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_SEND_TYPING_INDICATORS, true)) }
    var messageDisplayStyle by remember {
        mutableStateOf(prefs.getString(BlinqAppState.KEY_MESSAGE_DISPLAY_STYLE, BlinqAppState.STYLE_MODERN)
            ?.takeIf { it == BlinqAppState.STYLE_MSN } ?: BlinqAppState.STYLE_MODERN)
    }

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(theme).statusBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(painter = painterResource(R.drawable.baseline_arrow_back_24), contentDescription = "Back", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text("Settings", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Blinq Messenger Android", color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
    ) { innerPadding ->
        Surface(Modifier.fillMaxSize().padding(innerPadding).navigationBarsPadding(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    InfoCard("Local Network") {
                        Text("Blinq Messenger discovers nearby devices and sends messages directly over your Wi-Fi network. No Blinq account, VPS, cloud relay, or push service is used.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Your phone and the other device must be connected to the same local network. Guest Wi-Fi or access-point isolation can prevent devices from seeing each other.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    InfoCard("Behavior") {
                        PreferenceSwitch("Show notifications", "Allow Blinq Messenger to show Android notifications.", showNotifications) {
                            showNotifications = it
                            saveBoolean(BlinqAppState.KEY_SHOW_NOTIFICATIONS, it)
                        }
                        PreferenceSwitch("Direct message notifications", "Notify when a nearby contact sends a message, image, drawing, or whistle.", directMessageNotifications) {
                            directMessageNotifications = it
                            saveBoolean(BlinqAppState.KEY_DIRECT_MESSAGE_NOTIFICATIONS, it)
                        }
                        PreferenceSwitch("Open chat on message", "Jump to the chat when a new message arrives.", openChatOnMessage) {
                            openChatOnMessage = it
                            saveBoolean(BlinqAppState.KEY_OPEN_CHAT_ON_MESSAGE, it)
                        }
                        PreferenceSwitch("Play sounds", "Play message bubble sounds and the whistle sound.", playSounds) {
                            playSounds = it
                            saveBoolean(BlinqAppState.KEY_PLAY_SOUNDS, it)
                        }
                        PreferenceSwitch("Send typing indicators", "Let nearby contacts see when you are typing.", sendTypingIndicators) {
                            sendTypingIndicators = it
                            saveBoolean(BlinqAppState.KEY_SEND_TYPING_INDICATORS, it)
                        }
                    }
                }
                item {
                    InfoCard("Chat") {
                        Text("Message Display Style", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        PreferenceChoice(
                            "Modern",
                            "Compact message containers that wrap around their content, with side accent lines.",
                            messageDisplayStyle == BlinqAppState.STYLE_MODERN
                        ) {
                            messageDisplayStyle = BlinqAppState.STYLE_MODERN
                            prefs.edit().putString(BlinqAppState.KEY_MESSAGE_DISPLAY_STYLE, messageDisplayStyle).apply()
                        }
                        PreferenceChoice(
                            "MSN Messenger",
                            "Classic transcript with colored sender names, timestamps, and no message bubbles.",
                            messageDisplayStyle == BlinqAppState.STYLE_MSN
                        ) {
                            messageDisplayStyle = BlinqAppState.STYLE_MSN
                            prefs.edit().putString(BlinqAppState.KEY_MESSAGE_DISPLAY_STYLE, messageDisplayStyle).apply()
                        }
                    }
                }
                item {
                    Button(modifier = Modifier.fillMaxWidth(), onClick = {
                        context.startActivity(Intent(context, BlockedUsersActivity::class.java))
                    }) { Text("Manage Blocked Users") }
                }
                item {
                    Button(modifier = Modifier.fillMaxWidth(), onClick = {
                        context.startActivity(Intent(context, AboutActivity::class.java))
                    }) { Text("About Blinq Messenger") }
                }
            }
        }
    }
}

@Composable
private fun PreferenceChoice(title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(10.dp))
        RadioButton(selected = selected, onClick = onSelect)
    }
}

@Composable
private fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

