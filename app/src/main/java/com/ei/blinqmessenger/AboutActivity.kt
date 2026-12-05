package com.ei.blinqmessenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ei.blinqmessenger.ui.theme.BlinqMessengerTheme

class AboutActivity : ComponentActivity() {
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
            val prefs = getSharedPreferences(BlinqAppState.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            BlinqMessengerTheme(themeColor = prefs.getString("theme", "#1d9bf0").orEmpty()) {
                AboutScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(BlinqAppState.PREFS_NAME, android.content.Context.MODE_PRIVATE) }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primary)
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.baseline_arrow_back_24),
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("About", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Blinq Messenger Android", color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
    ) { innerPadding ->
        Surface(Modifier.fillMaxSize().padding(innerPadding).navigationBarsPadding(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    InfoCard("About Blinq Messenger") {
                        Text("Blinq Messenger Android is the mobile LAN companion for Blinq Messenger.")
                        Text("It discovers Blinq devices on your local network and supports presence, private chat, rich messages, image messages, drawings, whistles, and live theme color sharing.")
                    }
                }
                item {
                    InfoCard("Debug Info") {
                        DebugLines(
                            listOf(
                                "Application: Blinq Messenger",
                                "Android package: com.ei.blinqmessenger",
                                "Version: 1.0",
                                "Mode: Local Area Network",
                                "Discovery: UDP broadcast (port 45454)",
                                "Transport: Direct TCP JSON (ports 45455–45475)"
                            )
                        )
                    }
                }
                item {
                    InfoCard("Android Notes") {
                        Text("Messages are delivered directly while this app is active and connected to the same local network. Android may restrict discovery and message reception while the app is in the background or force-stopped.")
                    }
                }
                item {
                    InfoCard("License") {
                        licenseParagraphs.forEach { Text(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun DebugLines(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}


private val licenseParagraphs = listOf(
    "Blinq Messenger is provided as freeware by Exe Innovate. You may use the application to communicate, share messages, send files, and use LAN chat features for personal or business work.",
    "You are responsible for the messages, files, images, drawings, profile information, and other content you send or receive with the application. Do not use Blinq Messenger to harass, impersonate, distribute illegal content, invade privacy, violate workplace or school rules, or break any applicable law.",
    "Exe Innovate is not responsible for how users choose to use the application, for content exchanged between users, or for consequences caused by misuse, unauthorized sharing, offensive messages, unsafe files, or communication with unintended recipients.",
    "LAN communication is limited to devices reachable on the same local network. Users are responsible for choosing contacts carefully and following applicable rules for communication.",
    "The software is provided as-is, without warranty of any kind. Exe Innovate does not guarantee uninterrupted communication, message delivery, compatibility, security, or fitness for a particular purpose.",
    "Redistribution is allowed only when the application remains unmodified and credited to Exe Innovate. Commercial resale, reverse branding, or claiming authorship is not permitted."
)
