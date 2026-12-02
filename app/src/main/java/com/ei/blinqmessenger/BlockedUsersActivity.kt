package com.ei.blinqmessenger

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ei.blinqmessenger.ui.theme.BlinqMessengerTheme

class BlockedUsersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE)
            BlinqMessengerTheme(themeColor = prefs.getString("theme", "#1d9bf0").orEmpty()) {
                BlockedUsersScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun BlockedUsersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE) }
    val theme = appThemeColor(prefs.getString("theme", "#1d9bf0").orEmpty())
    var query by remember { mutableStateOf("") }
    var blockedUsers by remember { mutableStateOf(loadBlockedUsers(prefs)) }
    val filteredUsers = remember(blockedUsers, query) {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) blockedUsers else blockedUsers.filter {
            it.name.lowercase().contains(needle) || it.blinqId.lowercase().contains(needle)
        }
    }
    var unblockUser by remember { mutableStateOf<BlockedUserEntry?>(null) }

    fun unblock(peerId: String) {
        val nextIds = prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEERS, emptySet()).orEmpty()
            .filterNot { it == peerId }
            .toSet()
        val nextNames = prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEER_NAMES, emptySet()).orEmpty()
            .filterNot { it.substringBefore('\t') == peerId }
            .toSet()
        val nextBlinqIds = prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEER_BLINQ_IDS, emptySet()).orEmpty()
            .filterNot { it.substringBefore('\t') == peerId }
            .toSet()
        prefs.edit()
            .putStringSet(BlinqAppState.KEY_BLOCKED_PEERS, nextIds)
            .putStringSet(BlinqAppState.KEY_BLOCKED_PEER_NAMES, nextNames)
            .putStringSet(BlinqAppState.KEY_BLOCKED_PEER_BLINQ_IDS, nextBlinqIds)
            .apply()
        blockedUsers = loadBlockedUsers(prefs)
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme)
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
                    Text("Blocked Users", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${blockedUsers.size} blocked", color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
    ) { innerPadding ->
        Surface(Modifier.fillMaxSize().padding(innerPadding), color = appThemeSoftColor(theme)) {
            LazyColumn(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search blocked users") }
                    )
                }
                if (filteredUsers.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                if (blockedUsers.isEmpty()) "No blocked users." else "No blocked users match your search.",
                                modifier = Modifier.padding(14.dp),
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
                items(filteredUsers, key = { it.id }) { user ->
                    BlockedUserRow(user, onUnblock = { unblockUser = user })
                }
            }
        }
    }
    unblockUser?.let { user ->
        AlertDialog(
            onDismissRequest = { unblockUser = null },
            title = { Text("Unblock user?") },
            text = { Text("${user.name} will appear in your contacts again.") },
            confirmButton = {
                OutlinedButton(onClick = {
                    unblock(user.id)
                    unblockUser = null
                }) {
                    Text("Unblock")
                }
            },
            dismissButton = {
                TextButton(onClick = { unblockUser = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BlockedUserRow(user: BlockedUserEntry, onUnblock: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(user.name, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(user.blinqId, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = onUnblock) {
                Text("Unblock")
            }
        }
    }
}

private data class BlockedUserEntry(val id: String, val name: String, val blinqId: String)

private fun loadBlockedUsers(prefs: android.content.SharedPreferences): List<BlockedUserEntry> {
    val namesById = prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEER_NAMES, emptySet()).orEmpty()
        .toStoredMap()
    val blinqIdsById = prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEER_BLINQ_IDS, emptySet()).orEmpty()
        .toStoredMap()
    return prefs.getStringSet(BlinqAppState.KEY_BLOCKED_PEERS, emptySet()).orEmpty()
        .sortedBy { namesById[it].orEmpty().ifBlank { it } }
        .map { id ->
            val name = namesById[id].orEmpty().ifBlank { id }
            BlockedUserEntry(id, name, blockedBlinqId(id, name, blinqIdsById[id].orEmpty()))
        }
}

private fun Set<String>.toStoredMap(): Map<String, String> {
    return mapNotNull { entry ->
        val id = entry.substringBefore('\t')
        val value = entry.substringAfter('\t', "")
        if (id.isBlank()) null else id to value
    }.toMap()
}

private fun blockedBlinqId(peerId: String, name: String, savedBlinqId: String): String {
    if (savedBlinqId.isNotBlank()) return savedBlinqId
    if (name.contains("@")) return name
    val normalized = name.trim().lowercase()
    return if (normalized.matches(Regex("[a-z0-9._-]{2,32}"))) {
        "$normalized@blinqm.net"
    } else {
        peerId
    }
}

private fun appThemeColor(value: String): Color {
    return runCatching { Color(AndroidColor.parseColor(value.ifBlank { "#1d9bf0" })) }
        .getOrDefault(Color(0xFF1D9BF0))
}

private fun appThemeSoftColor(color: Color): Color {
    return Color(
        red = color.red * 0.08f + 0.92f,
        green = color.green * 0.08f + 0.92f,
        blue = color.blue * 0.08f + 0.92f,
        alpha = 1f
    )
}
