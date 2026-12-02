package com.ei.blinqmessenger

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ei.blinqmessenger.ui.theme.BlinqMessengerTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
    val accountController = remember { SettingsAccountController(context.applicationContext) }
    val theme = appThemeColor(prefs.getString("theme", "#1d9bf0").orEmpty())
    var showNotifications by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_SHOW_NOTIFICATIONS, true)) }
    var directMessageNotifications by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_DIRECT_MESSAGE_NOTIFICATIONS, true)) }
    var openChatOnMessage by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_OPEN_CHAT_ON_MESSAGE, false)) }
    var playSounds by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_PLAY_SOUNDS, true)) }
    var sendTypingIndicators by remember { mutableStateOf(prefs.getBoolean(BlinqAppState.KEY_SEND_TYPING_INDICATORS, true)) }
    var searchable by remember { mutableStateOf(prefs.getBoolean("searchable", true)) }
    var recoveryEmailDialog by remember { mutableStateOf(false) }
    var feedbackDialog by remember { mutableStateOf(false) }

    DisposableEffect(accountController) {
        onDispose { accountController.close() }
    }

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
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
                    Text("Settings", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Blinq Messenger Android", color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
    ) { innerPadding ->
        Surface(Modifier.fillMaxSize().padding(innerPadding), color = appThemeSoftColor(theme)) {
            LazyColumn(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    InfoCard("Account") {
                        Text("Protect your account by keeping a recovery email saved on the server.", color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !accountController.isBusy,
                            onClick = { recoveryEmailDialog = true }
                        ) {
                            Text("Change Recovery Email")
                        }
                        if (accountController.status.isNotBlank()) {
                            Text(accountController.status, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    InfoCard("Behavior") {
                        PreferenceSwitch(
                            title = "Show notifications",
                            subtitle = "Allow Blinq Messenger to show Android notifications.",
                            checked = showNotifications,
                            onCheckedChange = {
                                showNotifications = it
                                saveBoolean(BlinqAppState.KEY_SHOW_NOTIFICATIONS, it)
                            }
                        )
                        PreferenceSwitch(
                            title = "Direct message notifications",
                            subtitle = "Notify when a contact sends a message, image, drawing, or whistle.",
                            checked = directMessageNotifications,
                            onCheckedChange = {
                                directMessageNotifications = it
                                saveBoolean(BlinqAppState.KEY_DIRECT_MESSAGE_NOTIFICATIONS, it)
                            }
                        )
                        PreferenceSwitch(
                            title = "Open chat on message",
                            subtitle = "Jump to the chat when a new message arrives.",
                            checked = openChatOnMessage,
                            onCheckedChange = {
                                openChatOnMessage = it
                                saveBoolean(BlinqAppState.KEY_OPEN_CHAT_ON_MESSAGE, it)
                            }
                        )
                        PreferenceSwitch(
                            title = "Play sounds",
                            subtitle = "Play message bubble sounds and the whistle sound.",
                            checked = playSounds,
                            onCheckedChange = {
                                playSounds = it
                                saveBoolean(BlinqAppState.KEY_PLAY_SOUNDS, it)
                            }
                        )
                        PreferenceSwitch(
                            title = "Send typing indicators",
                            subtitle = "Let contacts see when you are typing.",
                            checked = sendTypingIndicators,
                            onCheckedChange = {
                                sendTypingIndicators = it
                                saveBoolean(BlinqAppState.KEY_SEND_TYPING_INDICATORS, it)
                            }
                        )
                        PreferenceSwitch(
                            title = "Allow search discovery",
                            subtitle = "Let people who are not contacts find this account in Internet search.",
                            checked = searchable,
                            onCheckedChange = {
                                searchable = it
                                saveBoolean("searchable", it)
                            }
                        )
                    }
                }
                item {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { context.startActivity(Intent(context, BlockedUsersActivity::class.java)) }
                    ) {
                        Text("Manage Blocked Users")
                    }
                }
                item {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !accountController.isBusy,
                        onClick = { feedbackDialog = true }
                    ) {
                        Text("Send Feedback")
                    }
                }
                item {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) }
                    ) {
                        Text("About Blinq Messenger")
                    }
                }
            }
        }
    }

    if (recoveryEmailDialog) {
        SettingsRecoveryEmailDialog(
            controller = accountController,
            onDismiss = { recoveryEmailDialog = false }
        )
    }
    if (feedbackDialog) {
        SettingsFeedbackDialog(
            controller = accountController,
            onDismiss = { feedbackDialog = false }
        )
    }
}

@Composable
private fun SettingsRecoveryEmailDialog(controller: SettingsAccountController, onDismiss: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf("Enter your current Blinq password to save a recovery email.") }
    var waitingForResponse by remember { mutableStateOf(false) }

    LaunchedEffect(controller.status, controller.isBusy) {
        if (waitingForResponse && !controller.isBusy && controller.status.isNotBlank()) {
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recovery email") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Email") },
                    placeholder = { Text("you@example.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Current password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Text(localStatus, color = Color(0xFF64748B))
            }
        },
        confirmButton = {
            Button(
                enabled = !controller.isBusy,
                onClick = {
                    when {
                        !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email.trim()) -> localStatus = "Enter a valid recovery email address."
                        password.isBlank() -> localStatus = "Enter your current password."
                        else -> {
                            waitingForResponse = true
                            localStatus = "Saving recovery email..."
                            controller.saveRecoveryEmail(email, password)
                        }
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SettingsFeedbackDialog(controller: SettingsAccountController, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val categories = listOf("Bug report", "Suggestion", "Other")
    var category by remember { mutableStateOf(categories.first()) }
    var message by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var includeDebug by remember { mutableStateOf(true) }
    var localStatus by remember { mutableStateOf("Tell us what happened or what you would like to see.") }
    var waitingForResponse by remember { mutableStateOf(false) }

    LaunchedEffect(controller.status, controller.isBusy) {
        if (waitingForResponse && !controller.isBusy) {
            if (controller.status == "Feedback sent. Thank you.") {
                onDismiss()
            } else if (controller.status.isNotBlank()) {
                localStatus = controller.status
                waitingForResponse = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send feedback") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { option ->
                        TextButton(onClick = { category = option }) {
                            Text(
                                option,
                                fontWeight = if (category == option) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it.take(4000) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5,
                    maxLines = 7,
                    label = { Text("Message") },
                    placeholder = { Text("Describe the issue or suggestion...") }
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Contact email") },
                    placeholder = { Text("Optional") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { includeDebug = !includeDebug },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = includeDebug, onCheckedChange = { includeDebug = it })
                    Text("Include basic debug info", color = Color(0xFF334155))
                }
                Text(localStatus, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !controller.isBusy,
                onClick = {
                    val trimmed = message.trim()
                    val trimmedEmail = email.trim()
                    when {
                        trimmed.length < 10 -> localStatus = "Please enter a little more detail."
                        trimmedEmail.isNotBlank() && !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(trimmedEmail) -> localStatus = "Enter a valid contact email address."
                        else -> {
                            waitingForResponse = true
                            localStatus = "Sending feedback..."
                            val debugInfo = if (includeDebug) {
                                listOf(
                                    "Application: Blinq Messenger Android",
                                    "Version: ${appVersionName(context)}",
                                    "Device: ${Build.MANUFACTURER} ${Build.MODEL}",
                                    "Android SDK: ${Build.VERSION.SDK_INT}"
                                ).joinToString("\n")
                            } else {
                                ""
                            }
                            controller.sendFeedback(category, trimmed, trimmedEmail, debugInfo)
                        }
                    }
                }
            ) {
                Text("Send")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
            Text(subtitle, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF0F2748))
            content()
        }
    }
}

private class SettingsAccountController(context: Context) : BlinqRelayClient.Listener {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val client = BlinqRelayClient(this)
    private var pendingEmail = ""
    private var pendingPassword = ""
    private var pendingAction = ""
    private var pendingFeedbackCategory = ""
    private var pendingFeedbackMessage = ""
    private var pendingFeedbackContactEmail = ""
    private var pendingFeedbackDebugInfo = ""

    var status by mutableStateOf("")
        private set
    var isBusy by mutableStateOf(false)
        private set

    fun saveRecoveryEmail(email: String, password: String) {
        val token = prefs.getString("token", "").orEmpty()
        if (token.isBlank()) {
            status = "Sign in before changing your recovery email."
            return
        }
        pendingEmail = email.trim()
        pendingPassword = password
        pendingAction = "recovery"
        status = ""
        isBusy = true
        client.connect("66.154.104.66", 45476)
    }

    fun sendFeedback(category: String, message: String, contactEmail: String, debugInfo: String) {
        val token = prefs.getString("token", "").orEmpty()
        if (token.isBlank()) {
            status = "Sign in before sending feedback."
            return
        }
        pendingFeedbackCategory = category.trim()
        pendingFeedbackMessage = message.trim()
        pendingFeedbackContactEmail = contactEmail.trim()
        pendingFeedbackDebugInfo = debugInfo.trim()
        pendingAction = "feedback"
        status = ""
        isBusy = true
        client.connect("66.154.104.66", 45476)
    }

    fun close() {
        client.disconnect()
    }

    private fun onMain(block: () -> Unit) {
        mainHandler.post(block)
    }

    override fun onConnecting() = onMain {
        status = "Connecting..."
    }

    override fun onConnected() = onMain {
        status = "Authenticating..."
        client.resume(prefs.getString("token", "").orEmpty())
    }

    override fun onAuthenticated(token: String, user: BlinqUser, contacts: List<BlinqUser>, requests: List<ContactRequest>) = onMain {
        prefs.edit().putString("token", token).apply()
        if (pendingAction == "feedback") {
            status = "Sending feedback..."
            client.sendFeedback(
                pendingFeedbackCategory,
                pendingFeedbackMessage,
                pendingFeedbackContactEmail,
                "Android",
                appVersionName(appContext),
                pendingFeedbackDebugInfo
            )
        } else {
            status = "Saving recovery email..."
            client.setRecoveryEmail(pendingEmail, pendingPassword)
        }
    }

    override fun onRecoveryEmailSet() = onMain {
        isBusy = false
        pendingAction = ""
        pendingEmail = ""
        pendingPassword = ""
        status = "Recovery email saved."
        client.disconnect()
    }

    override fun onFeedbackSent() = onMain {
        isBusy = false
        pendingAction = ""
        pendingFeedbackCategory = ""
        pendingFeedbackMessage = ""
        pendingFeedbackContactEmail = ""
        pendingFeedbackDebugInfo = ""
        status = "Feedback sent. Thank you."
        client.disconnect()
    }

    override fun onError(message: String) = onMain {
        isBusy = false
        status = message
        client.disconnect()
    }

    override fun onDisconnected(reason: String) = onMain {
        if (isBusy) {
            isBusy = false
            status = reason.ifBlank { "Disconnected." }
        }
    }

    override fun onContacts(contacts: List<BlinqUser>, requests: List<ContactRequest>) = Unit
    override fun onContactRequest(request: ContactRequest) = Unit
    override fun onPresence(user: BlinqUser) = Unit
    override fun onSearchResults(query: String, results: List<SearchResult>) = Unit
    override fun onMessage(peer: BlinqUser?, peerId: String, senderName: String, body: String, messageId: String, isHtml: Boolean) = Unit
    override fun onImage(peer: BlinqUser?, peerId: String, senderName: String, fileName: String, mimeType: String, dataBase64: String, messageId: String) = Unit
    override fun onMessageSent(peerId: String, messageId: String) = Unit
    override fun onReceipt(peerId: String, messageId: String, status: String) = Unit
    override fun onTyping(peerId: String, isTyping: Boolean) = Unit
    override fun onBuzz(peerId: String, senderName: String) = Unit
    override fun onPushTokenRegistered() = Unit
    override fun onPasswordChanged() = Unit
    override fun onPasswordResetRequested() = Unit
    override fun onPasswordReset() = Unit
    override fun onAccountDeleted() = Unit
}

private fun appVersionName(context: Context): String {
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")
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
