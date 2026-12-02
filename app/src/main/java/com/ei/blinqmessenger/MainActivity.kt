package com.ei.blinqmessenger

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.Html
import android.text.Spannable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.Base64
import android.view.Gravity
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ei.blinqmessenger.ui.theme.BlinqMessengerTheme
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var requestedPeerState: MutableState<String?>
    private lateinit var appState: BlinqAppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = remember { BlinqAppState(applicationContext) }
            appState = state
            val requestedPeer = remember { mutableStateOf(intent.getStringExtra(EXTRA_OPEN_PEER_ID)) }
            requestedPeerState = requestedPeer
            val notificationPermission = rememberLauncherForActivityResult(RequestPermission()) {}
            DisposableEffect(state) {
                state.ensureNotificationChannel()
                state.start()
                onDispose { state.stop() }
            }
            LaunchedEffect(Unit) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            LaunchedEffect(requestedPeer.value, state.visibleContacts.size) {
                requestedPeer.value?.let {
                    state.openChatByPeerId(it)
                    requestedPeer.value = null
                }
            }

            BlinqMessengerTheme(themeColor = state.localThemeColor) {
                BlinqApp(state)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appState.isInitialized) appState.reloadBehaviorSettings()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedPeerState.value = intent.getStringExtra(EXTRA_OPEN_PEER_ID)
    }

    companion object {
        const val EXTRA_OPEN_PEER_ID = "open_peer_id"
    }
}

@Composable
private fun BlinqApp(appState: BlinqAppState) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (appState.hasSeenWelcome) {
                AppHeader(appState)
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = themeSoftColor(appState.localThemeColor)
        ) {
            when {
                !appState.hasSeenWelcome -> WelcomeScreen(appState)
                appState.isRestoringSession -> LoadingScreen(appState)
                appState.isAuthenticated -> HomeScreen(appState)
                else -> AuthScreen(appState)
            }
        }
    }
}

@Composable
private fun WelcomeScreen(appState: BlinqAppState) {
    var page by remember { mutableStateOf(0) }
    val pages = remember {
        listOf(
            "Welcome to Blinq Messenger" to "Chat with your contacts from your phone using Internet Mode, with presence, personal messages, and theme colors that update live.",
            "Stay in touch" to "Send messages, rich text, drawings, images, whistles, and see when your messages are delivered and read.",
            "Make it yours" to "Choose your avatar, status, personal message, and theme color before finding people by their Blinq ID."
        )
    }
    val isLastPage = page == pages.lastIndex
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White,
                        softColorFromColor(themeColor(appState.localThemeColor)),
                        themeColor(appState.localThemeColor).copy(alpha = 0.20f)
                    )
                )
            )
            .statusBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(86.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.app),
                contentDescription = "Blinq Messenger",
                modifier = Modifier.size(86.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text("Blinq Messenger", color = Color(0xFF0F172A), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, themeColor(appState.localThemeColor).copy(alpha = 0.28f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(pages[page].first, color = Color(0xFF0F172A), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(pages[page].second, color = Color(0xFF475569), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            pages.indices.forEach { index ->
                Box(
                    modifier = Modifier
                        .size(if (index == page) 10.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (index == page) themeColor(appState.localThemeColor) else Color(0xFFCBD5E1))
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (isLastPage) {
                    appState.completeWelcome()
                } else {
                    page += 1
                }
            }
        ) {
            Text(if (isLastPage) "Get Started" else "Next")
        }
    }
}

@Composable
private fun LoadingScreen(appState: BlinqAppState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Opening Blinq Messenger", color = Color(0xFF0F2748), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(appState.connectionText, color = Color(0xFF64748B), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AppHeader(appState: BlinqAppState) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var statusDialog by remember { mutableStateOf(false) }
    var customStatusDialog by remember { mutableStateOf(false) }
    var personalDialog by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    var signOutDialog by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(themeColor(appState.localThemeColor))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Blinq Messenger", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(appState.connectionText, color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall)
            }
            if (appState.isAuthenticated) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            painter = painterResource(R.drawable.baseline_more_vert_24),
                            contentDescription = "Menu",
                            tint = Color.White
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Chats") }, onClick = {
                            appState.currentScreen = "contacts"
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Find People") }, onClick = {
                            appState.currentScreen = "search"
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Change Status") }, onClick = {
                            statusDialog = true
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Personal Message") }, onClick = {
                            personalDialog = true
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Theme") }, onClick = {
                            themeDialog = true
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = {
                            context.startActivity(Intent(context, SettingsActivity::class.java))
                            menuOpen = false
                        })
                        DropdownMenuItem(text = { Text("Sign Out") }, onClick = {
                            signOutDialog = true
                            menuOpen = false
                        })
                    }
                }
            }
        }
    }
    if (statusDialog) {
        StatusMenuDialog(
            onDismiss = { statusDialog = false },
            onCustom = {
                statusDialog = false
                customStatusDialog = true
            },
            onStatus = {
                appState.setPresence(it, appState.self.personalMessage)
                statusDialog = false
            }
        )
    }
    if (customStatusDialog) {
        TextEditDialog(
            title = "Custom Status",
            label = "Status",
            initial = appState.self.status,
            onDismiss = { customStatusDialog = false },
            onSave = {
                appState.setPresence(it, appState.self.personalMessage)
                customStatusDialog = false
            }
        )
    }
    if (personalDialog) {
        TextEditDialog(
            title = "Personal Message",
            label = "Message",
            initial = appState.self.personalMessage,
            onDismiss = { personalDialog = false },
            onSave = {
                appState.setPresence(appState.self.status.ifBlank { "Available" }, it)
                personalDialog = false
            }
        )
    }
    if (themeDialog) {
        ThemeDialog(appState, onDismiss = { themeDialog = false })
    }
    if (signOutDialog) {
        AlertDialog(
            onDismissRequest = { signOutDialog = false },
            title = { Text("Sign out?") },
            text = { Text("You will return to the sign-in screen on this phone.") },
            confirmButton = {
                Button(onClick = {
                    appState.signOut()
                    signOutDialog = false
                }) {
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { signOutDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AuthScreen(appState: BlinqAppState) {
    var createAccount by remember { mutableStateOf(false) }
    var resetDialog by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(if (createAccount) "Create your Blinq account" else "Sign in to Internet Mode", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color(0xFF0F2748))
            Text("Android uses Internet Mode only.", color = Color(0xFF475569))
        }
        item { OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Blinq ID") }, placeholder = { Text("username") }) }
        if (createAccount) {
            item { OutlinedTextField(displayName, { displayName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Display name") }) }
            item {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Recovery email") },
                    placeholder = { Text("you@example.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
            }
        }
        item {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
        }
        item {
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                if (createAccount) appState.signUp(username, password, displayName.ifBlank { username }, email) else appState.login(username, password)
            }) { Text(if (createAccount) "Create Account" else "Sign In") }
        }
        item { TextButton(onClick = { createAccount = !createAccount }) { Text(if (createAccount) "I already have an account" else "Create a new account") } }
        if (!createAccount) {
            item { TextButton(onClick = { resetDialog = true }) { Text("Forgot password?") } }
        }
        if (appState.errorText.isNotBlank()) item { StatusCard(appState.errorText, appState.localThemeColor, onDismiss = appState::dismissSystemMessage) }
    }

    if (resetDialog) {
        PasswordResetDialog(
            appState = appState,
            initialIdentifier = username,
            onDismiss = { resetDialog = false }
        )
    }
}

@Composable
private fun PasswordResetDialog(appState: BlinqAppState, initialIdentifier: String, onDismiss: () -> Unit) {
    var identifier by remember { mutableStateOf(initialIdentifier) }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf("Code expires in 5 minutes.") }
    var waitingForCode by remember { mutableStateOf(false) }
    var waitingForReset by remember { mutableStateOf(false) }

    LaunchedEffect(appState.errorText, waitingForCode, waitingForReset) {
        if (appState.errorText.isBlank()) return@LaunchedEffect
        when {
            waitingForCode -> {
                localStatus = appState.errorText
                waitingForCode = false
            }
            waitingForReset -> {
                waitingForReset = false
                if (appState.errorText.startsWith("Password reset")) {
                    onDismiss()
                } else {
                    localStatus = appState.errorText
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter your Blinq ID or recovery email. If the account has a recovery email, Blinq will send a 6-digit code.", color = Color(0xFF475569))
                OutlinedTextField(
                    value = identifier,
                    onValueChange = { identifier = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Account") },
                    placeholder = { Text("username@blinqm.net or email") }
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Code") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("New password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Confirm") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Text(localStatus, color = Color(0xFF64748B))
            }
        },
        confirmButton = {
            Button(onClick = {
                when {
                    identifier.trim().length < 3 -> localStatus = "Enter your Blinq ID or recovery email."
                    code.length != 6 -> localStatus = "Enter the 6-digit code."
                    newPassword.length < 8 -> localStatus = "New password must be at least 8 characters."
                    newPassword != confirmPassword -> localStatus = "New passwords do not match."
                    else -> {
                        waitingForReset = true
                        waitingForCode = false
                        localStatus = "Resetting password..."
                        appState.resetPassword(identifier, code, newPassword)
                    }
                }
            }) {
                Text("Reset")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    if (identifier.trim().length < 3) {
                        localStatus = "Enter your Blinq ID or recovery email."
                    } else {
                        waitingForCode = true
                        waitingForReset = false
                        localStatus = "Requesting reset code..."
                        appState.requestPasswordReset(identifier)
                    }
                }) {
                    Text("Send Code")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun RecoveryEmailDialog(appState: BlinqAppState, onDismiss: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf("Use an email you can access if you forget your password.") }
    var waitingForResponse by remember { mutableStateOf(false) }

    LaunchedEffect(appState.errorText, waitingForResponse) {
        if (waitingForResponse && appState.errorText.isNotBlank()) {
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
            Button(onClick = {
                when {
                    !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email.trim()) -> localStatus = "Enter a valid recovery email address."
                    password.isBlank() -> localStatus = "Enter your current password."
                    else -> {
                        waitingForResponse = true
                        localStatus = "Saving recovery email..."
                        appState.setRecoveryEmail(email, password)
                    }
                }
            }) {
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
private fun HomeScreen(appState: BlinqAppState) {
    val selectedPeer = appState.selectedPeer
    BackHandler(enabled = selectedPeer != null || appState.currentScreen != "contacts") {
        if (selectedPeer != null) {
            appState.closeChat()
        } else {
            appState.currentScreen = "contacts"
        }
    }
    if (selectedPeer != null) {
        ChatScreen(appState, selectedPeer)
        return
    }
    Column(Modifier.fillMaxSize()) {
        ProfilePanel(appState)
        when (appState.currentScreen) {
            "search" -> SearchScreen(appState)
            else -> ContactsScreen(appState)
        }
    }
}

@Composable
private fun ProfilePanel(appState: BlinqAppState) {
    var displayNameDialog by remember { mutableStateOf(false) }
    var personalDialog by remember { mutableStateOf(false) }
    var statusDialog by remember { mutableStateOf(false) }
    var customStatusDialog by remember { mutableStateOf(false) }
    val currentStatus = appState.self.status.ifBlank { "Available" }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) appState.setAvatar(uri)
    }

    Card(
        Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, themeColor(appState.localThemeColor).copy(alpha = 0.42f))
    ) {
        Row(
            Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.White,
                            softColorFromColor(themeColor(appState.localThemeColor)),
                            themeColor(appState.localThemeColor).copy(alpha = 0.20f)
                        )
                    )
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarFrame(
                avatarBase64 = appState.localAvatarBase64.ifBlank { appState.self.avatar },
                name = appState.self.bestName,
                theme = appState.localThemeColor,
                status = currentStatus,
                modifier = Modifier.size(66.dp).clickable { avatarPicker.launch("image/*") }
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(appState.self.bestName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = Color(0xFF0F172A))
                Text(
                    appState.self.personalMessage.ifBlank { "Hi, let's chat!" },
                    modifier = Modifier.clickable { personalDialog = true },
                    color = Color(0xFF334155),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.clickable { statusDialog = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(currentStatus, color = statusColor(currentStatus), style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(onClick = { displayNameDialog = true }) {
                Icon(
                    painter = painterResource(R.drawable.baseline_edit_24),
                    contentDescription = "Change display name",
                    tint = themeColor(appState.localThemeColor)
                )
            }
        }
    }
    if (displayNameDialog) {
        TextEditDialog(
            title = "Display Name",
            label = "Name",
            initial = appState.self.displayName,
            onDismiss = { displayNameDialog = false },
            onSave = {
                appState.setDisplayName(it)
                displayNameDialog = false
            }
        )
    }
    if (personalDialog) {
        TextEditDialog(
            title = "Personal Message",
            label = "Message",
            initial = appState.self.personalMessage,
            onDismiss = { personalDialog = false },
            onSave = {
                appState.setPresence(currentStatus, it)
                personalDialog = false
            }
        )
    }
    if (statusDialog) {
        StatusMenuDialog(
            onDismiss = { statusDialog = false },
            onCustom = {
                statusDialog = false
                customStatusDialog = true
            },
            onStatus = {
                appState.setPresence(it, appState.self.personalMessage)
                statusDialog = false
            }
        )
    }
    if (customStatusDialog) {
        TextEditDialog(
            title = "Custom Status",
            label = "Status",
            initial = currentStatus,
            onDismiss = { customStatusDialog = false },
            onSave = {
                appState.setPresence(it, appState.self.personalMessage)
                customStatusDialog = false
            }
        )
    }
}

@Composable
private fun ContactsScreen(appState: BlinqAppState) {
    var contactInfoPeer by remember { mutableStateOf<BlinqUser?>(null) }
    var imageTargetPeer by remember { mutableStateOf<BlinqUser?>(null) }
    var clearHistoryPeer by remember { mutableStateOf<BlinqUser?>(null) }
    var deleteContactPeer by remember { mutableStateOf<BlinqUser?>(null) }
    var blockPeer by remember { mutableStateOf<BlinqUser?>(null) }
    var collapsedGroups by remember { mutableStateOf(setOf<String>()) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val peer = imageTargetPeer
        if (uri != null && peer != null) appState.sendImage(peer, uri)
        imageTargetPeer = null
    }
    val contactGroups = groupedContacts(appState.visibleContacts)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (appState.errorText.isNotBlank()) item { StatusCard(appState.errorText, appState.localThemeColor, onDismiss = appState::dismissSystemMessage) }
        if (appState.contactRequests.isNotEmpty()) {
            item { Text("Contact Requests", fontWeight = FontWeight.Bold) }
            items(appState.contactRequests, key = { it.id }) { request -> ContactRequestRow(request, appState::accept, appState::reject) }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Contacts", fontWeight = FontWeight.Bold, color = Color(0xFF0F172A), modifier = Modifier.weight(1f))
                Text("${appState.visibleContacts.size} total", color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, themeColor(appState.localThemeColor).copy(alpha = 0.28f))
            ) {
                Column(Modifier.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (appState.visibleContacts.isEmpty()) {
                        Text(
                            "No contacts yet. Use Menu > Find People to search for people who are not already in your contacts.",
                            color = Color(0xFF64748B),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    for (group in contactGroups) {
                        ContactGroupHeader(
                            title = "${group.title} (${group.contacts.size})",
                            collapsed = collapsedGroups.contains(group.key),
                            theme = appState.localThemeColor,
                            onClick = {
                                collapsedGroups = if (collapsedGroups.contains(group.key)) {
                                    collapsedGroups - group.key
                                } else {
                                    collapsedGroups + group.key
                                }
                            }
                        )
                        if (!collapsedGroups.contains(group.key)) {
                            group.contacts.forEach { contact ->
                                ContactRow(
                                    contact = contact,
                                    unreadCount = appState.unreadCounts[contact.id] ?: 0,
                                    isTyping = appState.typingPeers[contact.id] == true,
                                    isBlocked = appState.isBlocked(contact.id),
                                    onOpen = { appState.openChat(contact) },
                                    onViewInfo = { contactInfoPeer = contact },
                                    onSendImage = {
                                        imageTargetPeer = contact
                                        imagePicker.launch("image/*")
                                    },
                                    onWhistle = { appState.buzz(contact) },
                                    onClearHistory = { clearHistoryPeer = contact },
                                    onDeleteContact = { deleteContactPeer = contact },
                                    onToggleBlock = { blockPeer = contact }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    contactInfoPeer?.let { peer ->
        ContactInfoDialog(
            peer = peer,
            isBlocked = appState.isBlocked(peer.id),
            onDismiss = { contactInfoPeer = null }
        )
    }
    clearHistoryPeer?.let { peer ->
        AlertDialog(
            onDismissRequest = { clearHistoryPeer = null },
            title = { Text("Delete chat?") },
            text = { Text("Delete your chat with ${peer.bestName}?") },
            confirmButton = {
                Button(onClick = {
                    appState.clearChatHistory(peer)
                    clearHistoryPeer = null
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { clearHistoryPeer = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    deleteContactPeer?.let { peer ->
        AlertDialog(
            onDismissRequest = { deleteContactPeer = null },
            title = { Text("Delete contact?") },
            text = { Text("Delete ${peer.bestName} and your chat with them?") },
            confirmButton = {
                Button(onClick = {
                    appState.deleteContact(peer)
                    deleteContactPeer = null
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteContactPeer = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    blockPeer?.let { peer ->
        val isBlocked = appState.isBlocked(peer.id)
        AlertDialog(
            onDismissRequest = { blockPeer = null },
            title = { Text(if (isBlocked) "Unblock user?" else "Block user?") },
            text = {
                Text(
                    if (isBlocked) {
                        "${peer.bestName} will appear in your contacts again."
                    } else {
                        "${peer.bestName} will be hidden from your contacts. You can manage blocked users from Settings."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    appState.toggleBlocked(peer)
                    blockPeer = null
                }) {
                    Text(if (isBlocked) "Unblock" else "Block")
                }
            },
            dismissButton = {
                TextButton(onClick = { blockPeer = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ContactGroupHeader(title: String, collapsed: Boolean, theme: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(themeSoftColor(theme))
            .border(1.dp, themeColor(theme).copy(alpha = 0.28f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (collapsed) ">" else "v", color = themeColor(theme), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(title, color = Color(0xFF0F172A), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SearchScreen(appState: BlinqAppState) {
    var manualId by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    fun submitSearch() {
        appState.search(appState.searchQuery)
        focusManager.clearFocus()
    }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = appState.searchQuery,
                onValueChange = appState::setSearchQueryDraft,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search users") },
                supportingText = { Text("Results show people who are not already in your contacts.") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() })
            )
        }
        items(appState.searchResults, key = { it.user.id }) { result -> SearchResultRow(result.user) { appState.addContact(result.user.blinqId) } }
        item {
            Text("Add by Blinq ID", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(manualId, { manualId = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("username@blinqm.net") })
                Spacer(Modifier.width(8.dp))
                Button(onClick = { appState.addContact(manualId) }) { Text("Add") }
            }
        }
        if (appState.errorText.isNotBlank()) item { StatusCard(appState.errorText, appState.localThemeColor, onDismiss = appState::dismissSystemMessage) }
    }
}

@Composable
private fun ChatScreen(appState: BlinqAppState, peer: BlinqUser) {
    var draft by remember(peer.id) { mutableStateOf("") }
    var drawingOpen by remember { mutableStateOf(false) }
    var richOpen by remember { mutableStateOf(false) }
    var searchOpen by remember(peer.id) { mutableStateOf(false) }
    var searchQuery by remember(peer.id) { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) appState.sendImage(peer, uri)
    }
    val messages = appState.messagesByPeer[peer.id].orEmpty()
    val messageListState = rememberLazyListState()
    var previousMessageCount by remember(peer.id) { mutableStateOf(messages.size) }
    var newMessageMarkerCount by remember(peer.id) { mutableStateOf(0) }
    val visibleMessages = if (searchQuery.isBlank()) {
        messages
    } else {
        messages.filter { message ->
            message.body.contains(searchQuery, ignoreCase = true) ||
                message.senderName.contains(searchQuery, ignoreCase = true) ||
                message.fileName.contains(searchQuery, ignoreCase = true)
        }
    }
    val isAtBottom by remember(messageListState, visibleMessages.size) {
        derivedStateOf {
            val lastVisibleIndex = messageListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            visibleMessages.isNotEmpty() && lastVisibleIndex >= visibleMessages.lastIndex
        }
    }
    LaunchedEffect(peer.id) {
        appState.clearUnreadForPeer(peer.id)
        if (messages.isNotEmpty()) {
            messageListState.scrollToItem(messages.lastIndex)
        }
    }
    LaunchedEffect(peer.id, messages.size) {
        when {
            messages.size < previousMessageCount -> {
                previousMessageCount = messages.size
                newMessageMarkerCount = 0
            }
            messages.size > previousMessageCount -> {
                val newMessages = messages.drop(previousMessageCount)
                val hasOutgoing = newMessages.any { it.mine }
                val incomingCount = newMessages.count { !it.mine }
                previousMessageCount = messages.size
                if (hasOutgoing && messages.isNotEmpty()) {
                    newMessageMarkerCount = 0
                    messageListState.animateScrollToItem(messages.lastIndex)
                } else if (incomingCount > 0 && searchQuery.isBlank() && !isAtBottom) {
                    newMessageMarkerCount += incomingCount
                }
            }
        }
    }
    LaunchedEffect(isAtBottom, searchQuery) {
        if (isAtBottom || searchQuery.isNotBlank()) {
            newMessageMarkerCount = 0
        }
    }
    Column(Modifier.fillMaxSize().padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = appState::closeChat) {
                Icon(painterResource(R.drawable.baseline_arrow_back_24), contentDescription = "Back", tint = themeColor(peer.themeColor))
            }
            AvatarFrame(peer.avatar, peer.bestName, peer.themeColor, peer.status, Modifier.size(48.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(peer.bestName, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                Text(peer.status, color = statusColor(peer.status), style = MaterialTheme.typography.bodySmall)
                Text(lastSeenText(peer), color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { appState.buzz(peer) }) { Text("Whistle") }
        }
        if (searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                singleLine = true,
                label = { Text("Search this chat") }
            )
        }
        Card(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFFCBD5E1))
        ) {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = messageListState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleMessages, key = { it.id.ifBlank { it.hashCode().toString() } }) { message -> MessageTranscriptItem(message, themeColor(peer.themeColor)) }
                    if (searchQuery.isNotBlank() && visibleMessages.isEmpty()) {
                        item {
                            Text("No matching messages.", color = Color(0xFF64748B), modifier = Modifier.padding(12.dp))
                        }
                    }
                }
                if (newMessageMarkerCount > 0 && searchQuery.isBlank()) {
                    OutlinedButton(
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
                        shape = RoundedCornerShape(999.dp),
                        onClick = {
                            coroutineScope.launch {
                                if (messages.isNotEmpty()) {
                                    messageListState.animateScrollToItem(messages.lastIndex)
                                }
                                newMessageMarkerCount = 0
                            }
                        }
                    ) {
                        Text(
                            "↓ $newMessageMarkerCount new message(s)",
                            color = themeColor(peer.themeColor),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        if (appState.typingPeers[peer.id] == true) Text("${peer.bestName} is typing...", color = themeColor(peer.themeColor), style = MaterialTheme.typography.bodySmall)
        ChatComposer(
            draft = draft,
            accent = themeColor(peer.themeColor),
            searchOpen = searchOpen,
            onDraftChange = {
                draft = it
                appState.setTyping(peer, it.isNotBlank())
            },
            onAttach = { imagePicker.launch("image/*") },
            onRich = { richOpen = true },
            onDraw = { drawingOpen = true },
            onSearch = {
                searchOpen = !searchOpen
                if (!searchOpen) searchQuery = ""
            },
            onSend = { if (draft.isNotBlank()) { appState.setTyping(peer, false); appState.sendMessage(peer, draft); draft = "" } }
        )
    }
    if (drawingOpen) {
        DrawingPadDialog(onDismiss = { drawingOpen = false }, onSend = { bytes ->
            appState.sendDrawing(peer, bytes)
            drawingOpen = false
        })
    }
    if (richOpen) {
        RichMessageDialog(
            initialText = draft,
            accent = themeColor(peer.themeColor),
            onDismiss = { richOpen = false },
            onSend = { html ->
                appState.setTyping(peer, false)
                appState.sendRichMessage(peer, html)
                draft = ""
                richOpen = false
            }
        )
    }
}

@Composable
private fun ChatComposer(
    draft: String,
    accent: Color,
    searchOpen: Boolean,
    onDraftChange: (String) -> Unit,
    onAttach: () -> Unit,
    onRich: () -> Unit,
    onDraw: () -> Unit,
    onSearch: () -> Unit,
    onSend: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFFCBD5E1))
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(34.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ComposerToolButton(R.drawable.baseline_attach_file_24, "Attach image", accent, onClick = onAttach)
                ComposerToolButton(R.drawable.baseline_code_24, "Rich message", accent, onClick = onRich)
                ComposerToolButton(R.drawable.baseline_draw_24, "Drawing", accent, onClick = onDraw)
                ComposerToolButton(R.drawable.baseline_search_24, "Search chat", accent, highlighted = searchOpen, onClick = onSearch)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE2E8F0)))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    textStyle = TextStyle(color = Color(0xFF0F172A), fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                    maxLines = 4,
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (draft.isBlank()) {
                                Text("Message", color = Color(0xFF64748B))
                            }
                            innerTextField()
                        }
                    }
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onSend),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.baseline_send_24),
                        contentDescription = "Send",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerToolButton(
    iconRes: Int,
    contentDescription: String,
    accent: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (highlighted) softColorFromColor(accent) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (highlighted) accent else Color(0xFF111827),
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactRow(
    contact: BlinqUser,
    unreadCount: Int,
    isTyping: Boolean,
    isBlocked: Boolean,
    onOpen: () -> Unit,
    onViewInfo: () -> Unit,
    onSendImage: () -> Unit,
    onWhistle: () -> Unit,
    onClearHistory: () -> Unit,
    onDeleteContact: () -> Unit,
    onToggleBlock: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuOpen = true }
            )
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AvatarFrame(contact.avatar, contact.bestName, contact.themeColor, contact.status, Modifier.size(52.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(contact.bestName, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(contact.status, color = statusColor(contact.status), maxLines = 1)
                    if (!isOfflineStatus(contact.status) && contact.personalMessage.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(compactPersonalMessage(contact.personalMessage), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFF334155))
                    }
                }
                when {
                    isBlocked -> Text("Blocked", color = Color(0xFFB91C1C), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    isTyping -> Text("${contact.bestName} is typing...", color = themeColor(contact.themeColor), style = MaterialTheme.typography.bodySmall)
                    else -> Text(lastSeenText(contact), color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .background(Color(0xFFDC2626), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(4.dp))
            }
            Box(Modifier.size(1.dp)) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Open Chat") }, onClick = {
                        menuOpen = false
                        onOpen()
                    })
                    DropdownMenuItem(text = { Text("View Contact Info") }, onClick = {
                        menuOpen = false
                        onViewInfo()
                    })
                    DropdownMenuItem(text = { Text("Send Image") }, onClick = {
                        menuOpen = false
                        onSendImage()
                    })
                    DropdownMenuItem(text = { Text("Whistle") }, onClick = {
                        menuOpen = false
                        onWhistle()
                    })
                    DropdownMenuItem(text = { Text("Delete Chat") }, onClick = {
                        menuOpen = false
                        onClearHistory()
                    })
                    DropdownMenuItem(text = { Text("Delete Contact") }, onClick = {
                        menuOpen = false
                        onDeleteContact()
                    })
                    DropdownMenuItem(text = { Text(if (isBlocked) "Unblock User" else "Block User") }, onClick = {
                        menuOpen = false
                        onToggleBlock()
                    })
                }
            }
        }
    }
}

@Composable
private fun ContactInfoDialog(peer: BlinqUser, isBlocked: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(peer.bestName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Blinq ID: ${peer.blinqId.ifBlank { peer.username }}", color = Color(0xFF334155))
                Text("Status: ${peer.status}", color = statusColor(peer.status), fontWeight = FontWeight.SemiBold)
                if (!isOfflineStatus(peer.status) && peer.personalMessage.isNotBlank()) {
                    Text("Personal message: ${peer.personalMessage}", color = Color(0xFF334155))
                }
                Text(lastSeenText(peer), color = Color(0xFF64748B))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).background(themeColor(peer.themeColor), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text("Theme color", color = Color(0xFF334155))
                }
                if (isBlocked) Text("This user is blocked on this device.", color = Color(0xFFB91C1C), fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun SearchResultRow(user: BlinqUser, onAdd: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AvatarFrame(user.avatar, user.bestName, user.themeColor, user.status, Modifier.size(46.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(user.bestName, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                Text(user.status, color = statusColor(user.status))
            }
            Button(onClick = onAdd) { Text("Add") }
        }
    }
}

@Composable
private fun ContactRequestRow(request: ContactRequest, onAccept: (ContactRequest) -> Unit, onReject: (ContactRequest) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)), shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("${request.fromUser.bestName} wants to add you.", fontWeight = FontWeight.Bold)
            Text(request.fromUser.status, color = statusColor(request.fromUser.status))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAccept(request) }) { Text("Accept") }
                OutlinedButton(onClick = { onReject(request) }) { Text("Reject") }
            }
        }
    }
}

@Composable
private fun MessageTranscriptItem(message: ChatMessage, accent: Color) {
    val horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.92f),
            horizontalAlignment = horizontalAlignment
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message.senderName, style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(messageDateTimeText(message), style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                if (message.mine && message.status.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(receiptText(message.status), style = MaterialTheme.typography.labelMedium, color = receiptColor(message.status), fontWeight = FontWeight.Bold)
                }
            }
            Row(
                modifier = Modifier.widthIn(min = 36.dp).padding(top = 2.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (!message.mine) MessageAccentBar(accent)
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalAlignment = horizontalAlignment
                ) {
                    when {
                        message.isImage -> ImageMessage(message)
                        message.isHtml -> HtmlMessage(message.body, message.mine)
                        else -> Text(
                            message.body,
                            color = Color(0xFF0F172A),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = if (message.mine) TextAlign.End else TextAlign.Start
                        )
                    }
                }
                if (message.mine) MessageAccentBar(accent)
            }
            if (!message.mine && message.status.isNotBlank()) {
                Text(message.status, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
            }
        }
    }
}

@Composable
private fun MessageAccentBar(accent: Color) {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .width(3.dp)
            .height(26.dp)
            .background(accent)
    )
}

@Composable
private fun ImageMessage(message: ChatMessage) {
    val context = LocalContext.current
    var previewOpen by remember(message.id) { mutableStateOf(false) }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(message.mimeType.ifBlank { "image/png" })
    ) { uri: Uri? ->
        if (uri != null) {
            val saved = saveImageToUri(context, message, uri)
            Toast.makeText(
                context,
                if (saved) "Image saved." else "Could not save image.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val bitmap = remember(message.imageBase64) {
        runCatching {
            val data = Base64.decode(message.imageBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(data, 0, data.size)
        }.getOrNull()
    }
    if (bitmap != null) {
        val ratio = (bitmap.width.toFloat() / bitmap.height.toFloat()).takeIf { it.isFinite() && it > 0f } ?: 1f
        Column(horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
            Image(
                bitmap.asImageBitmap(),
                contentDescription = message.fileName,
                modifier = Modifier
                    .width(260.dp)
                    .height((260f / ratio).coerceIn(120f, 320f).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { previewOpen = true },
                contentScale = ContentScale.Fit,
                alignment = if (message.mine) Alignment.CenterEnd else Alignment.CenterStart
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { previewOpen = true }) {
                    Text("Open")
                }
                TextButton(onClick = { saveLauncher.launch(message.fileName.ifBlank { "image.png" }) }) {
                    Text("Save as...")
                }
            }
        }
        if (previewOpen) {
            AlertDialog(
                onDismissRequest = { previewOpen = false },
                title = { Text(message.fileName.ifBlank { "Image" }) },
                text = {
                    Image(
                        bitmap.asImageBitmap(),
                        contentDescription = message.fileName,
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                        contentScale = ContentScale.Fit
                    )
                },
                confirmButton = { Button(onClick = { previewOpen = false }) { Text("Close") } }
            )
        }
    } else {
        Text(message.fileName.ifBlank { "Image" })
    }
}

@Composable
private fun HtmlMessage(html: String, alignEnd: Boolean) {
    AndroidView(
        factory = { context ->
            TextView(context).apply {
                setTextColor(AndroidColor.rgb(15, 23, 42))
                setBackgroundColor(AndroidColor.TRANSPARENT)
                textSize = 18f
                includeFontPadding = false
            }
        },
        update = { view ->
            view.gravity = if (alignEnd) Gravity.END else Gravity.START
            view.text = Html.fromHtml(sanitizeHtmlForAndroid(html), Html.FROM_HTML_MODE_COMPACT)
        }
    )
}

@Composable
private fun RichMessageDialog(
    initialText: String,
    accent: Color,
    onDismiss: () -> Unit,
    onSend: (String) -> Unit
) {
    var fontMenuOpen by remember { mutableStateOf(false) }
    var sizeMenuOpen by remember { mutableStateOf(false) }
    var selectedColor by remember(accent) { mutableStateOf(colorToHex(accent)) }
    var selectedFont by remember { mutableStateOf("Default" to "") }
    var selectedSize by remember { mutableStateOf(18) }
    var editor by remember { mutableStateOf<EditText?>(null) }
    var previewHtml by remember(initialText) { mutableStateOf(richEditorInitialHtml(initialText)) }
    var hasText by remember(initialText) { mutableStateOf(initialText.trim().isNotEmpty()) }
    val fonts = remember {
        listOf(
            "Default" to "",
            "Sans" to "sans-serif",
            "Serif" to "serif",
            "Monospace" to "monospace",
            "Casual" to "casual",
            "Cursive" to "cursive"
        )
    }
    val sizes = remember { listOf(14, 16, 18, 22, 26, 32) }
    val colors = remember(accent) {
        listOf(
            "Theme" to colorToHex(accent),
            "Black" to "#0f172a",
            "Red" to "#dc2626",
            "Orange" to "#ea580c",
            "Green" to "#16a34a",
            "Blue" to "#2563eb",
            "Purple" to "#7c3aed"
        )
    }
    fun refreshPreview() {
        val text = editor?.text
        hasText = text?.toString()?.trim()?.isNotEmpty() == true
        previewHtml = text?.let(::spannedToHtml).orEmpty()
    }
    fun applyEditorSpan(spanFactory: () -> Any) {
        editor?.let { edit ->
            applySpanToSelectedText(edit, spanFactory())
            refreshPreview()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rich Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Select words or letters, then apply formatting.", color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                        .padding(2.dp),
                    factory = { context ->
                        EditText(context).apply {
                            setText(initialText)
                            setTextColor(AndroidColor.rgb(15, 23, 42))
                            textSize = 18f
                            minLines = 4
                            gravity = Gravity.TOP or Gravity.START
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                                    hasText = s?.toString()?.trim()?.isNotEmpty() == true
                                    previewHtml = spannedToHtml(text)
                                }
                                override fun afterTextChanged(s: Editable?) = Unit
                            })
                            editor = this
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormatToggle("B", false, accent) { applyEditorSpan { StyleSpan(Typeface.BOLD) } }
                    FormatToggle("I", false, accent) { applyEditorSpan { StyleSpan(Typeface.ITALIC) } }
                    FormatToggle("U", false, accent) { applyEditorSpan { UnderlineSpan() } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(onClick = { fontMenuOpen = true }) {
                            Text(selectedFont.first)
                        }
                        DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                            fonts.forEach { font ->
                                DropdownMenuItem(
                                    text = { Text(font.first) },
                                    onClick = {
                                        selectedFont = font
                                        fontMenuOpen = false
                                        font.second.takeIf { it.isNotBlank() }?.let { face ->
                                            applyEditorSpan { TypefaceSpan(face) }
                                        }
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { sizeMenuOpen = true }) {
                            Text("${selectedSize}sp")
                        }
                        DropdownMenu(expanded = sizeMenuOpen, onDismissRequest = { sizeMenuOpen = false }) {
                            sizes.forEach { size ->
                                DropdownMenuItem(
                                    text = { Text("${size}sp") },
                                    onClick = {
                                        selectedSize = size
                                        sizeMenuOpen = false
                                        applyEditorSpan { AbsoluteSizeSpan(size, true) }
                                    }
                                )
                            }
                        }
                    }
                }
                Text("Text color", color = Color(0xFF334155), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    colors.forEach { (_, value) ->
                        val swatchColor = themeColor(value)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (selectedColor == value) 3.dp else 1.dp,
                                    color = if (selectedColor == value) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedColor = value
                                    applyEditorSpan { ForegroundColorSpan(AndroidColor.parseColor(value)) }
                                }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editor?.let { edit ->
                            val start = minOf(edit.selectionStart, edit.selectionEnd).coerceAtLeast(0)
                            val end = maxOf(edit.selectionStart, edit.selectionEnd).coerceAtMost(edit.text.length)
                            if (end > start) {
                                edit.text.removeSpanRange(start, end)
                            } else {
                                edit.text.clearFormatting()
                            }
                            refreshPreview()
                        }
                    }) {
                        Text("Clear format")
                    }
                    OutlinedButton(onClick = {
                        editor?.let { edit -> edit.setSelection(0, edit.text.length) }
                    }) {
                        Text("Select all")
                    }
                }
                Text("Preview", color = Color(0xFF334155), style = MaterialTheme.typography.labelMedium)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Box(Modifier.fillMaxWidth().padding(10.dp)) {
                        HtmlMessage(previewHtml, false)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = hasText,
                onClick = { onSend(editor?.text?.let(::spannedToHtml).orEmpty()) }
            ) {
                Text("Send")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FormatToggle(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) softColorFromColor(accent) else Color.White)
            .border(1.dp, if (selected) accent else Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) accent else Color(0xFF0F172A), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DrawingPadDialog(onDismiss: () -> Unit, onSend: (ByteArray) -> Unit) {
    val strokes = remember { mutableStateListOf<DrawingStroke>() }
    val redoStrokes = remember { mutableStateListOf<DrawingStroke>() }
    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var selectedColor by remember { mutableStateOf(Color(0xFF0F172A)) }
    var eraserMode by remember { mutableStateOf(false) }
    var strokeWidth by remember { mutableStateOf(7f) }
    val palette = remember {
        listOf(
            Color(0xFF0F172A),
            Color(0xFFEF4444),
            Color(0xFFF97316),
            Color(0xFF22C55E),
            Color(0xFF1D9BF0),
            Color(0xFF7C3AED)
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Drawing Pad") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Draw something and send it as an image.", color = Color(0xFF334155), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    palette.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (!eraserMode && selectedColor == color) 3.dp else 1.dp,
                                    color = if (!eraserMode && selectedColor == color) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedColor = color
                                    eraserMode = false
                                }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { eraserMode = false }) { Text("Pen") }
                    OutlinedButton(onClick = { eraserMode = true }) { Text("Eraser") }
                    Text("Size", color = Color(0xFF334155))
                    Slider(
                        value = strokeWidth,
                        onValueChange = { strokeWidth = it },
                        valueRange = 3f..28f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = {
                            redoStrokes.add(strokes.removeAt(strokes.lastIndex))
                        }
                    ) { Text("Undo") }
                    OutlinedButton(
                        enabled = redoStrokes.isNotEmpty(),
                        onClick = {
                            strokes.add(redoStrokes.removeAt(redoStrokes.lastIndex))
                        }
                    ) { Text("Redo") }
                    OutlinedButton(onClick = {
                        strokes.clear()
                        redoStrokes.clear()
                    }) { Text("Clear") }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(Color.White)
                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                        .pointerInput(selectedColor, eraserMode, strokeWidth) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeStroke = DrawingStroke(listOf(offset), selectedColor, strokeWidth, eraserMode)
                                },
                                onDrag = { change, _ ->
                                    activeStroke = activeStroke?.let { it.copy(points = it.points + change.position) }
                                },
                                onDragEnd = {
                                    activeStroke?.takeIf { it.points.size > 1 }?.let {
                                        strokes.add(it)
                                        redoStrokes.clear()
                                    }
                                    activeStroke = null
                                }
                            )
                        }
                ) {
                    fun drawPadStroke(stroke: DrawingStroke) {
                        if (stroke.points.size < 2) return
                        val path = Path().apply {
                            moveTo(stroke.points.first().x, stroke.points.first().y)
                            stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(
                            path,
                            if (stroke.eraser) Color.White else stroke.color,
                            style = Stroke(width = stroke.width)
                        )
                    }
                    strokes.forEach(::drawPadStroke)
                    activeStroke?.let(::drawPadStroke)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSend(renderDrawing(strokes)) }) { Text("Send Drawing") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StatusMenuDialog(onDismiss: () -> Unit, onCustom: () -> Unit, onStatus: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Status") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Available", "Busy", "Away", "Do Not Disturb", "Invisible").forEach { status ->
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { onStatus(status) }) {
                        Text(status)
                    }
                }
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onCustom) {
                    Text("Custom...")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun TextEditDialog(title: String, label: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(label) },
                singleLine = true
            )
        },
        confirmButton = { Button(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ThemeDialog(appState: BlinqAppState, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blinqThemes.forEach { theme ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                appState.setTheme(theme.color)
                                onDismiss()
                            }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(28.dp).background(themeColor(theme.color), CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(theme.name, color = Color(0xFF0F172A), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private data class DrawingStroke(
    val points: List<Offset>,
    val color: Color,
    val width: Float,
    val eraser: Boolean
)

private fun renderDrawing(strokes: List<DrawingStroke>): ByteArray {
    val bitmap = Bitmap.createBitmap(720, 420, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(AndroidColor.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (stroke in strokes) {
        paint.color = if (stroke.eraser) AndroidColor.WHITE else stroke.color.toAndroidColorInt()
        paint.strokeWidth = stroke.width * 2f
        for (index in 1 until stroke.points.size) {
            val a = stroke.points[index - 1]
            val b = stroke.points[index]
            canvas.drawLine(a.x * 2f, a.y * 1.5f, b.x * 2f, b.y * 1.5f, paint)
        }
    }
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }
}

@Composable
private fun AvatarFrame(avatarBase64: String, name: String, theme: String, status: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(themeColor(theme).copy(alpha = 0.22f), RoundedCornerShape(10.dp))
            .border(2.dp, themeColor(theme), RoundedCornerShape(10.dp))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Avatar(avatarBase64, name, theme, Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(16.dp)
                .background(Color.White, CircleShape)
                .padding(2.dp)
                .background(statusColor(status), CircleShape)
        )
    }
}

@Composable
private fun Avatar(base64: String, name: String, theme: String, modifier: Modifier = Modifier) {
    val bitmap = remember(base64) {
        runCatching {
            if (base64.isBlank()) null else {
                val data = Base64.decode(base64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(data, 0, data.size)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = name,
            modifier = modifier
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(7.dp))
                .background(themeSoftColor(theme)),
            contentAlignment = Alignment.Center
        ) {
            Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = themeColor(theme))
        }
    }
}

@Composable
private fun StatusCard(text: String, theme: String = "#1d9bf0", onDismiss: (() -> Unit)? = null) {
    var visible by remember(text) { mutableStateOf(true) }
    if (!visible) return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = themeSoftColor(theme)), shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = Color(0xFF0F2748))
            TextButton(onClick = {
                visible = false
                onDismiss?.invoke()
            }) {
                Text("Dismiss")
            }
        }
    }
}

private fun statusColor(status: String): Color = when (status) {
    "Available" -> Color(0xFF16A34A)
    "Busy", "Do Not Disturb" -> Color(0xFFDC2626)
    "Away", "Idle" -> Color(0xFFD97706)
    else -> Color(0xFF94A3B8)
}

private fun isOfflineStatus(status: String): Boolean {
    return status.equals("Offline", ignoreCase = true)
}

private fun themeColor(value: String): Color = runCatching { Color(AndroidColor.parseColor(value.ifBlank { "#1d9bf0" })) }.getOrDefault(Color(0xFF1D9BF0))

private fun themeSoftColor(value: String): Color = softColorFromColor(themeColor(value))

private fun softColorFromColor(color: Color): Color {
    return Color(
        red = color.red * 0.08f + 0.92f,
        green = color.green * 0.08f + 0.92f,
        blue = color.blue * 0.08f + 0.92f,
        alpha = 1f
    )
}

private fun compactPersonalMessage(message: String): String {
    return message.replace(Regex("^\\s*Now\\s+Playing\\s*:", RegexOption.IGNORE_CASE), "Playing:")
}

private data class ContactGroup(val key: String, val title: String, val contacts: List<BlinqUser>)

private fun groupedContacts(contacts: List<BlinqUser>): List<ContactGroup> {
    val grouped = contacts.groupBy(::contactGroupKey)
    return listOf(
        ContactGroup("online", "Online", sortedContacts(grouped["online"].orEmpty())),
        ContactGroup("away", "Away / Idle", sortedContacts(grouped["away"].orEmpty())),
        ContactGroup("busy", "Busy", sortedContacts(grouped["busy"].orEmpty())),
        ContactGroup("offline", "Offline", sortedContacts(grouped["offline"].orEmpty()))
    ).filter { it.contacts.isNotEmpty() }
}

private fun contactGroupKey(user: BlinqUser): String {
    return when (user.status) {
        "Offline", "Invisible" -> "offline"
        "Busy", "Do Not Disturb" -> "busy"
        "Away", "Idle" -> "away"
        else -> "online"
    }
}

private fun sortedContacts(contacts: List<BlinqUser>): List<BlinqUser> {
    return contacts.sortedBy { it.bestName.lowercase() }
}

private fun lastSeenText(user: BlinqUser): String {
    if (user.status != "Offline" && user.status != "Invisible") return "Last seen now"
    val localTime = runCatching {
        Instant.parse(user.lastSeenAt)
            .atZone(ZoneId.systemDefault())
            .format(lastSeenFormatter)
    }.getOrNull()
    return if (localTime.isNullOrBlank()) "Last seen recently" else "Last seen $localTime"
}

private fun messageDateTimeText(message: ChatMessage): String {
    return Instant.ofEpochMilli(message.timestampMillis)
        .atZone(ZoneId.systemDefault())
        .format(messageDateTimeFormatter)
}

private fun receiptText(status: String): String = when (status.lowercase()) {
    "sending" -> "..."
    "sent" -> "✓"
    "delivered" -> "✓✓"
    "read" -> "✓✓"
    else -> status
}

private fun receiptColor(status: String): Color = when (status.lowercase()) {
    "read" -> Color(0xFF0284C7)
    else -> Color(0xFF64748B)
}

private fun richEditorInitialHtml(text: String): String {
    return if (text.isBlank()) "" else spannedToHtml(Spannable.Factory.getInstance().newSpannable(text))
}

private fun spannedToHtml(text: Spanned): String {
    return Html.toHtml(text, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE)
}

private fun applySpanToSelectedText(editText: EditText, span: Any) {
    val editable = editText.text
    if (editable.isEmpty()) return
    val start = minOf(editText.selectionStart, editText.selectionEnd).coerceAtLeast(0)
    val end = maxOf(editText.selectionStart, editText.selectionEnd).coerceAtMost(editable.length)
    val targetStart = if (end > start) start else 0
    val targetEnd = if (end > start) end else editable.length
    editable.setSpan(span, targetStart, targetEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    editText.setSelection(targetStart, targetEnd)
}

private fun Editable.removeSpanRange(start: Int, end: Int) {
    getSpans(start, end, Any::class.java)
        .filterNot { it is android.text.style.ParagraphStyle }
        .forEach { removeSpan(it) }
}

private fun Editable.clearFormatting() {
    removeSpanRange(0, length)
}

private fun Color.toAndroidColorInt(): Int {
    fun channel(value: Float): Int = (value * 255f + 0.5f).toInt().coerceIn(0, 255)
    return AndroidColor.argb(channel(alpha), channel(red), channel(green), channel(blue))
}

private fun saveImageToUri(context: Context, message: ChatMessage, uri: Uri): Boolean {
    val bytes = runCatching { Base64.decode(message.imageBase64, Base64.DEFAULT) }.getOrNull() ?: return false
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out -> out.write(bytes) } ?: return false
        true
    }.getOrDefault(false)
}

private fun richHtmlFor(text: String, bold: Boolean, italic: Boolean, underline: Boolean, color: String, fontFace: String): String {
    var content = escapeHtml(text.trim()).replace("\n", "<br>")
    if (bold) content = "<b>$content</b>"
    if (italic) content = "<i>$content</i>"
    if (underline) content = "<u>$content</u>"
    val faceAttribute = fontFace.takeIf { it.isNotBlank() }?.let { " face=\"$it\"" }.orEmpty()
    return "<p><font color=\"$color\"$faceAttribute>$content</font></p>"
}

private fun sanitizeHtmlForAndroid(html: String): String {
    return html
        .replace(Regex("(?is)<style[^>]*>.*?</style>"), "")
        .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
        .replace(Regex("(?is)<head[^>]*>.*?</head>"), "")
        .replace(Regex("(?is)<!doctype[^>]*>"), "")
        .replace(Regex("(?is)</?(html|body)[^>]*>"), "")
        .trim()
}

private fun colorToHex(color: Color): String {
    fun channel(value: Float): Int = (value * 255f + 0.5f).toInt().coerceIn(0, 255)
    return "#%02x%02x%02x".format(channel(color.red), channel(color.green), channel(color.blue))
}

private fun escapeHtml(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private val blinqThemes = listOf(
    BlinqTheme("Sky", "#1d9bf0"),
    BlinqTheme("Aqua", "#0891b2"),
    BlinqTheme("Mint", "#16a34a"),
    BlinqTheme("Rose", "#e11d48"),
    BlinqTheme("Sunset", "#ea580c"),
    BlinqTheme("Violet", "#7c3aed"),
    BlinqTheme("Graphite", "#334155")
)

private val lastSeenFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a")
private val messageDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a")
