package com.ei.blinqmessenger

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import android.net.wifi.WifiManager

class BlinqAppState(context: Context) : BlinqLanClient.Listener {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("blinq_android", Context.MODE_PRIVATE)
    private val chatHistoryFile = File(appContext.filesDir, "blinq_chat_history.json")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val client = BlinqLanClient(this, appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
    private val soundPool = SoundPool.Builder().setMaxStreams(3).build()
    private val whistleSoundId = soundPool.load(appContext, R.raw.whistle, 1)
    private val chatSentSoundId = soundPool.load(appContext, R.raw.chat_sent, 1)
    private val chatReceivedSoundId = soundPool.load(appContext, R.raw.chat_received, 1)
    private val notificationManager = NotificationManagerCompat.from(appContext)
    private var shouldReconnect = false
    private var reconnectAttempts = 0
    private val reconnectRunnable = Runnable {
        if (shouldReconnect) start()
    }

    var connectionText by mutableStateOf("Disconnected")
        private set
    var isConnecting by mutableStateOf(false)
        private set
    var isSocketReady by mutableStateOf(false)
        private set
    var authToken by mutableStateOf("")
        private set
    var hasSeenWelcome by mutableStateOf(prefs.getBoolean(KEY_HAS_SEEN_WELCOME, authToken.isNotBlank()))
        private set
    var isRestoringSession by mutableStateOf(false)
        private set
    var self by mutableStateOf(BlinqUser())
        private set
    var selectedPeerId by mutableStateOf<String?>(null)
    var errorText by mutableStateOf("")
        private set
    var searchQuery by mutableStateOf("")
    var currentScreen by mutableStateOf("contacts")
    var localAvatarBase64 by mutableStateOf(prefs.getString("avatar", "").orEmpty())
        private set
    var localThemeColor by mutableStateOf(prefs.getString("theme", "#1d9bf0").orEmpty())
        private set
    var searchable by mutableStateOf(prefs.getBoolean("searchable", true))
        private set
    var showNotifications by mutableStateOf(prefs.getBoolean(KEY_SHOW_NOTIFICATIONS, true))
        private set
    var directMessageNotifications by mutableStateOf(prefs.getBoolean(KEY_DIRECT_MESSAGE_NOTIFICATIONS, true))
        private set
    var openChatOnMessage by mutableStateOf(prefs.getBoolean(KEY_OPEN_CHAT_ON_MESSAGE, false))
        private set
    var playSounds by mutableStateOf(prefs.getBoolean(KEY_PLAY_SOUNDS, true))
        private set
    var sendTypingIndicators by mutableStateOf(prefs.getBoolean(KEY_SEND_TYPING_INDICATORS, true))
        private set
    private var pendingPeerToOpen: String? = null

    val contacts = mutableStateListOf<BlinqUser>()
    val contactRequests = mutableStateListOf<ContactRequest>()
    val searchResults = mutableStateListOf<SearchResult>()
    val messagesByPeer = mutableStateMapOf<String, MutableList<ChatMessage>>()
    val typingPeers = mutableStateMapOf<String, Boolean>()
    val unreadCounts = mutableStateMapOf<String, Int>()
    val blockedPeerIds = mutableStateListOf<String>()
    private val pendingReadReceipts = mutableMapOf<String, MutableSet<String>>()

    val isAuthenticated: Boolean
        get() = self.id.isNotBlank()

    val visibleContacts: List<BlinqUser>
        get() = contacts.filterNot { isBlocked(it.id) }

    val selectedPeer: BlinqUser?
        get() = selectedPeerId?.let { id -> visibleContacts.firstOrNull { it.id == id } }

    fun start() {
        shouldReconnect = false
        reloadBehaviorSettings()
        reloadBlockedPeers()
        loadLocalMessages()
        val savedId = prefs.getString("localId", "").orEmpty()
        val savedName = prefs.getString("localName", "").orEmpty()
        if (savedId.isNotBlank() && savedName.isNotBlank()) {
            self = BlinqUser(
                id = savedId,
                username = savedName,
                displayName = savedName,
                status = prefs.getString("status", "Available").orEmpty(),
                personalMessage = prefs.getString("personalMessage", "").orEmpty(),
                avatar = localAvatarBase64,
                themeColor = localThemeColor
            )
            client.start(savedId, savedName, self.status, self.personalMessage, localAvatarBase64, localThemeColor)
        }
        isRestoringSession = false
    }

    fun stop() {
        shouldReconnect = false
        mainHandler.removeCallbacks(reconnectRunnable)
        client.disconnect()
        soundPool.release()
    }

    fun createLocalProfile(displayName: String) {
        val cleaned = displayName.trim().take(60)
        if (cleaned.isBlank()) {
            errorText = "Enter a display name."
            return
        }
        val id = prefs.getString("localId", "").orEmpty().ifBlank { UUID.randomUUID().toString() }
        prefs.edit().putString("localId", id).putString("localName", cleaned).apply()
        self = BlinqUser(
            id = id,
            username = cleaned,
            displayName = cleaned,
            status = "Available",
            personalMessage = "Hi, let's chat!",
            avatar = localAvatarBase64,
            themeColor = localThemeColor
        )
        errorText = ""
        client.start(id, cleaned, self.status, self.personalMessage, localAvatarBase64, localThemeColor)
    }

    fun login(username: String, password: String) = createLocalProfile(username)

    fun signUp(username: String, password: String, displayName: String, email: String) = createLocalProfile(displayName.ifBlank { username })

    fun signOut() {
        shouldReconnect = false
        mainHandler.removeCallbacks(reconnectRunnable)
        prefs.edit().remove("localId").remove("localName").apply()
        isRestoringSession = false
        isSocketReady = false
        connectionText = "Disconnected"
        self = BlinqUser()
        contacts.clear()
        contactRequests.clear()
        searchResults.clear()
        messagesByPeer.clear()
        unreadCounts.clear()
        typingPeers.clear()
        pendingReadReceipts.clear()
        selectedPeerId = null
        client.disconnect()
    }

    fun reloadBehaviorSettings() {
        reloadBlockedPeers()
        val nextSearchable = prefs.getBoolean("searchable", true)
        val searchableChanged = nextSearchable != searchable
        searchable = nextSearchable
        showNotifications = prefs.getBoolean(KEY_SHOW_NOTIFICATIONS, true)
        directMessageNotifications = prefs.getBoolean(KEY_DIRECT_MESSAGE_NOTIFICATIONS, true)
        openChatOnMessage = prefs.getBoolean(KEY_OPEN_CHAT_ON_MESSAGE, false)
        playSounds = prefs.getBoolean(KEY_PLAY_SOUNDS, true)
        sendTypingIndicators = prefs.getBoolean(KEY_SEND_TYPING_INDICATORS, true)
        if (isAuthenticated && searchableChanged) {
            setPresence(self.status.ifBlank { "Available" }, self.personalMessage, searchable)
        }
    }

    fun setPresence(status: String, personalMessage: String, searchable: Boolean = this.searchable) {
        this.searchable = searchable
        prefs.edit().putBoolean("searchable", searchable).apply()
        self = self.copy(status = status, personalMessage = personalMessage, avatar = localAvatarBase64, themeColor = localThemeColor)
        prefs.edit().putString("status", status).putString("personalMessage", personalMessage).apply()
        client.setPresence(status, personalMessage, self.displayName, localAvatarBase64, localThemeColor, searchable)
    }

    fun setDisplayName(displayName: String) {
        val cleaned = displayName.trim().take(60)
        if (cleaned.isNotEmpty()) {
            self = self.copy(displayName = cleaned, username = cleaned)
            prefs.edit().putString("localName", cleaned).apply()
            client.setPresence(self.status.ifBlank { "Available" }, self.personalMessage, cleaned, localAvatarBase64, localThemeColor, searchable)
        }
    }

    fun setTheme(themeColor: String) {
        localThemeColor = themeColor
        prefs.edit().putString("theme", themeColor).apply()
        setPresence(self.status.ifBlank { "Available" }, self.personalMessage, searchable)
    }

    fun setAvatar(uri: Uri) {
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
        if (bytes.size > 220_000) {
            errorText = "Avatar image is too large."
            return
        }
        localAvatarBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        prefs.edit().putString("avatar", localAvatarBase64).apply()
        setPresence(self.status.ifBlank { "Available" }, self.personalMessage, searchable)
    }

    fun search(query: String) {
        searchQuery = query
        if (query.trim().length < 2) {
            searchResults.clear()
            return
        }
        client.searchUsers(query)
    }

    fun setSearchQueryDraft(query: String) {
        searchQuery = query
        if (query.trim().length < 2) {
            searchResults.clear()
        }
    }

    fun completeWelcome() {
        hasSeenWelcome = true
        prefs.edit().putBoolean(KEY_HAS_SEEN_WELCOME, true).apply()
    }

    fun addContact(blinqId: String) {
        clearError()
        client.addContact(blinqId)
    }

    fun accept(request: ContactRequest) {
        client.acceptContact(request.id)
        contactRequests.removeAll { it.id == request.id }
    }

    fun reject(request: ContactRequest) {
        client.rejectContact(request.id)
        contactRequests.removeAll { it.id == request.id }
    }

    fun openChat(peer: BlinqUser) {
        selectedPeerId = peer.id
        currentScreen = "contacts"
        clearUnreadForPeer(peer.id)
        typingPeers[peer.id] = false
        sendPendingReadReceipts(peer)
    }

    fun clearUnreadForPeer(peerId: String) {
        if (peerId.isNotBlank()) {
            unreadCounts.remove(peerId)
        }
    }

    fun openChatByPeerId(peerId: String) {
        val peer = contacts.firstOrNull { it.id == peerId }
        if (peer != null) {
            openChat(peer)
        } else {
            pendingPeerToOpen = peerId
        }
    }

    fun closeChat() {
        selectedPeerId = null
    }

    fun clearChatHistory(peer: BlinqUser) {
        messagesByPeer.remove(peer.id)
        unreadCounts.remove(peer.id)
        saveLocalMessages()
        errorText = "Chat deleted."
    }

    fun deleteContact(peer: BlinqUser) {
        clearError()
        ensureConnection()
        client.removeContact(peer)
        contacts.removeAll { it.id == peer.id }
        searchResults.removeAll { it.user.id == peer.id }
        messagesByPeer.remove(peer.id)
        unreadCounts.remove(peer.id)
        typingPeers.remove(peer.id)
        pendingReadReceipts.remove(peer.id)
        if (selectedPeerId == peer.id) selectedPeerId = null
        saveLocalMessages()
        errorText = "Contact deleted."
    }

    fun dismissSystemMessage() {
        errorText = ""
    }

    fun setTyping(peer: BlinqUser, isTyping: Boolean) {
        if (!sendTypingIndicators) return
        client.sendTyping(peer, isTyping)
    }

    fun sendMessage(peer: BlinqUser, body: String) {
        if (!canSendTo(peer)) return
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        val messageId = client.sendMessage(peer, trimmed)
        appendMessage(
            ChatMessage(
                id = messageId,
                peerId = peer.id,
                senderName = "Me",
                body = trimmed,
                mine = true,
                status = "Sending"
            )
        )
        playMessageSent()
    }

    fun sendRichMessage(peer: BlinqUser, html: String) {
        if (!canSendTo(peer)) return
        val trimmed = html.trim()
        if (trimmed.isEmpty()) return
        val messageId = client.sendMessage(peer, trimmed, isHtml = true)
        appendMessage(ChatMessage(messageId, peer.id, "Me", trimmed, mine = true, isHtml = true, status = "Sending"))
        playMessageSent()
    }

    fun sendImage(peer: BlinqUser, uri: Uri) {
        if (!canSendTo(peer)) return
        val resolver = appContext.contentResolver
        val mime = resolver.getType(uri) ?: "image/png"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return
        if (bytes.size > 5_000_000) {
            errorText = "Images must be 5 MB or smaller."
            return
        }
        val fileName = displayNameFor(uri).ifBlank { "image.png" }
        sendImageBytes(peer, fileName, mime, bytes)
    }

    fun sendDrawing(peer: BlinqUser, pngBytes: ByteArray) {
        sendImageBytes(peer, "drawing.png", "image/png", pngBytes)
    }

    private fun sendImageBytes(peer: BlinqUser, fileName: String, mime: String, bytes: ByteArray) {
        if (!canSendTo(peer)) return
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val messageId = client.sendImage(peer, fileName, mime, base64)
        appendMessage(
            ChatMessage(
                id = messageId,
                peerId = peer.id,
                senderName = "Me",
                body = fileName,
                mine = true,
                isImage = true,
                imageBase64 = base64,
                fileName = fileName,
                mimeType = mime,
                status = "Sending"
            )
        )
        playMessageSent()
    }

    fun buzz(peer: BlinqUser) {
        if (!canSendTo(peer)) return
        client.buzz(peer)
        playWhistle()
    }

    fun isBlocked(peerId: String): Boolean = blockedPeerIds.contains(peerId)

    fun toggleBlocked(peer: BlinqUser) {
        if (isBlocked(peer.id)) {
            blockedPeerIds.remove(peer.id)
            saveBlockedPeerInfo(peer.id, "", "")
            errorText = "${peer.bestName} unblocked."
        } else {
            blockedPeerIds.add(peer.id)
            unreadCounts.remove(peer.id)
            typingPeers[peer.id] = false
            pendingReadReceipts.remove(peer.id)
            saveBlockedPeerInfo(peer.id, peer.bestName, blockedPeerBlinqId(peer))
            if (selectedPeerId == peer.id) selectedPeerId = null
            errorText = "${peer.bestName} blocked."
        }
        saveBlockedPeers()
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        client.changePassword(currentPassword, newPassword)
    }

    fun setRecoveryEmail(email: String, password: String) {
        clearError()
        client.setRecoveryEmail(email, password)
    }

    fun requestPasswordReset(identifier: String) {
        clearError()
        ensureConnection()
        client.requestPasswordReset(identifier)
    }

    fun resetPassword(identifier: String, code: String, newPassword: String) {
        clearError()
        ensureConnection()
        client.resetPassword(identifier, code, newPassword)
    }

    fun deleteAccount(password: String) {
        client.deleteAccount(password)
    }

    private fun clearError() {
        errorText = ""
    }

    private fun ensureConnection() {
        if (!isConnecting && !isSocketReady) {
            start()
        }
    }

    private fun replaceContacts(next: List<BlinqUser>) {
        contacts.clear()
        contacts.addAll(next.sortedWith(compareByDescending<BlinqUser> { it.status == "Available" }.thenBy { it.bestName.lowercase() }))
        if (selectedPeerId != null && (isBlocked(selectedPeerId.orEmpty()) || visibleContacts.none { it.id == selectedPeerId })) {
            selectedPeerId = null
        }
        pendingPeerToOpen?.let { peerId ->
            visibleContacts.firstOrNull { it.id == peerId }?.let {
                pendingPeerToOpen = null
                openChat(it)
            }
        }
    }

    private fun mergeContacts(next: List<BlinqUser>) {
        if (next.isEmpty()) return
        val byId = contacts.associateBy { it.id }.toMutableMap()
        next.forEach { byId[it.id] = it }
        replaceContacts(byId.values.toList())
    }

    private fun replaceRequests(next: List<ContactRequest>) {
        contactRequests.clear()
        contactRequests.addAll(next)
    }

    private fun mergeRequests(next: List<ContactRequest>) {
        if (next.isEmpty()) return
        val byId = contactRequests.associateBy { it.id }.toMutableMap()
        next.forEach { byId[it.id] = it }
        replaceRequests(byId.values.toList())
    }

    private fun appendMessage(message: ChatMessage) {
        val list = messagesByPeer.getOrPut(message.peerId) { mutableStateListOf() }
        list.add(message)
        saveLocalMessages()
    }

    private fun loadLocalMessages() {
        if (!chatHistoryFile.exists()) return
        runCatching {
            val root = JSONArray(chatHistoryFile.readText(Charsets.UTF_8))
            messagesByPeer.clear()
            for (index in 0 until root.length()) {
                val item = root.optJSONObject(index) ?: continue
                val message = ChatMessage(
                    id = item.optString("id"),
                    peerId = item.optString("peerId"),
                    senderName = item.optString("senderName"),
                    body = item.optString("body"),
                    mine = item.optBoolean("mine", false),
                    isHtml = item.optBoolean("isHtml", false),
                    isImage = item.optBoolean("isImage", false),
                    imageBase64 = item.optString("imageBase64"),
                    fileName = item.optString("fileName"),
                    mimeType = item.optString("mimeType"),
                    status = item.optString("status"),
                    timestampMillis = item.optLong("timestampMillis", System.currentTimeMillis())
                )
                if (message.peerId.isNotBlank()) {
                    messagesByPeer.getOrPut(message.peerId) { mutableStateListOf() }.add(message)
                }
            }
        }
    }

    private fun saveLocalMessages() {
        runCatching {
            val root = JSONArray()
            messagesByPeer.values.flatten()
                .sortedBy { it.timestampMillis }
                .forEach { message ->
                    root.put(
                        JSONObject()
                            .put("id", message.id)
                            .put("peerId", message.peerId)
                            .put("senderName", message.senderName)
                            .put("body", message.body)
                            .put("mine", message.mine)
                            .put("isHtml", message.isHtml)
                            .put("isImage", message.isImage)
                            .put("imageBase64", message.imageBase64)
                            .put("fileName", message.fileName)
                            .put("mimeType", message.mimeType)
                            .put("status", message.status)
                            .put("timestampMillis", message.timestampMillis)
                    )
                }
            chatHistoryFile.writeText(root.toString(), Charsets.UTF_8)
        }
    }

    private fun displayNameFor(uri: Uri): String {
        return appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
        }.orEmpty()
    }

    private fun playWhistle() {
        if (!playSounds) return
        soundPool.play(whistleSoundId, 1f, 1f, 1, 0, 1f)
    }

    private fun playMessageSent() {
        if (!playSounds) return
        soundPool.play(chatSentSoundId, 1f, 1f, 1, 0, 1f)
    }

    private fun playMessageReceived() {
        if (!playSounds) return
        soundPool.play(chatReceivedSoundId, 1f, 1f, 1, 0, 1f)
    }

    private fun refreshPushToken() = Unit

    private fun registerPushTokenIfReady() = Unit

    private fun canSendTo(peer: BlinqUser): Boolean {
        if (!isBlocked(peer.id)) return true
        errorText = "Unblock ${peer.bestName} before sending."
        return false
    }

    fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Blinq Messenger",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Messages and whistles"
        }
        appContext.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun showInteractionNotification(peerId: String, title: String, body: String, notificationId: Int) {
        if (selectedPeerId == peerId) return
        if (!showNotifications || !directMessageNotifications || isBlocked(peerId)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_PEER_ID, peerId)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(notificationId, notification)
    }

    private fun onMain(block: () -> Unit) {
        mainHandler.post(block)
    }

    private fun reloadBlockedPeers() {
        blockedPeerIds.clear()
        blockedPeerIds.addAll(prefs.getStringSet(KEY_BLOCKED_PEERS, emptySet()).orEmpty())
        if (selectedPeerId != null && isBlocked(selectedPeerId.orEmpty())) {
            selectedPeerId = null
        }
    }

    private fun saveBlockedPeers() {
        prefs.edit().putStringSet(KEY_BLOCKED_PEERS, blockedPeerIds.toSet()).apply()
    }

    private fun blockedPeerBlinqId(peer: BlinqUser): String {
        return peer.blinqId
            .ifBlank { peer.username.takeIf { it.contains("@") } ?: "" }
            .ifBlank { peer.username.takeIf { it.isNotBlank() }?.let { "$it@blinqm.net" } ?: "" }
            .ifBlank { peer.id }
    }

    private fun saveBlockedPeerInfo(peerId: String, name: String, blinqId: String) {
        if (peerId.isBlank()) return
        saveBlockedPeerValue(KEY_BLOCKED_PEER_NAMES, peerId, name)
        saveBlockedPeerValue(KEY_BLOCKED_PEER_BLINQ_IDS, peerId, blinqId)
    }

    private fun saveBlockedPeerValue(key: String, peerId: String, value: String) {
        val values = prefs.getStringSet(key, emptySet()).orEmpty()
            .mapNotNull { entry ->
                val parts = entry.split('\t', limit = 2)
                if (parts.firstOrNull() == peerId) null else entry
            }
            .toMutableSet()
        if (value.isNotBlank()) {
            values.add("$peerId\t$value")
        }
        prefs.edit().putStringSet(key, values).apply()
    }

    private fun registerIncoming(peerId: String) {
        if (openChatOnMessage && selectedPeerId != peerId) {
            openChatByPeerId(peerId)
            return
        }
        if (selectedPeerId != peerId) {
            unreadCounts[peerId] = (unreadCounts[peerId] ?: 0) + 1
        }
    }

    private fun acknowledgeIncoming(peer: BlinqUser?, peerId: String, messageId: String) {
        if (messageId.isBlank()) return
        val target = peer?.takeIf { it.id.isNotBlank() } ?: contacts.firstOrNull { it.id == peerId } ?: return
        if (selectedPeerId == peerId) {
            client.sendReceipt(target, messageId, "Read")
        } else {
            client.sendReceipt(target, messageId, "Delivered")
            pendingReadReceipts.getOrPut(peerId) { mutableSetOf() }.add(messageId)
        }
    }

    private fun sendPendingReadReceipts(peer: BlinqUser) {
        val receipts = pendingReadReceipts.remove(peer.id).orEmpty()
        receipts.forEach { messageId ->
            client.sendReceipt(peer, messageId, "Read")
        }
    }

    override fun onConnecting() = onMain {
        isConnecting = true
        isSocketReady = false
        connectionText = "Connecting..."
    }

    override fun onConnected() = onMain {
        isConnecting = false
        isSocketReady = true
        isRestoringSession = false
        connectionText = "LAN ready"
        client.setPresence(self.status.ifBlank { "Available" }, self.personalMessage, self.displayName, localAvatarBase64, localThemeColor, searchable)
    }

    override fun onDisconnected(reason: String) = onMain {
        isConnecting = false
        isSocketReady = false
        isRestoringSession = false
        connectionText = "LAN disconnected"
    }

    private fun scheduleReconnect() {
        mainHandler.removeCallbacks(reconnectRunnable)
        val delayMs = (2000L * (1 shl reconnectAttempts.coerceAtMost(4))).coerceAtMost(30000L)
        reconnectAttempts += 1
        mainHandler.postDelayed(reconnectRunnable, delayMs)
    }

    override fun onAuthenticated(token: String, user: BlinqUser, contacts: List<BlinqUser>, requests: List<ContactRequest>) = onMain {
        isRestoringSession = false
        authToken = token
        prefs.edit().putString("token", token).apply()
        self = user
        loadLocalMessages()
        replaceContacts(contacts)
        replaceRequests(requests)
        connectionText = "Authenticated"
        client.setPresence(user.status.ifBlank { "Available" }, user.personalMessage, user.displayName, localAvatarBase64, localThemeColor, searchable)
        registerPushTokenIfReady()
    }

    override fun onContacts(contacts: List<BlinqUser>, requests: List<ContactRequest>) = onMain {
        replaceContacts(contacts)
        replaceRequests(requests)
    }

    override fun onContactRequest(request: ContactRequest) = onMain {
        mergeRequests(listOf(request))
    }

    override fun onPresence(user: BlinqUser) = onMain {
        if (user.id == self.id) {
            self = user
        } else {
            mergeContacts(listOf(user))
        }
    }

    override fun onSearchResults(query: String, results: List<SearchResult>) = onMain {
        if (query == searchQuery) {
            searchResults.clear()
            searchResults.addAll(results)
        }
    }

    override fun onMessage(peer: BlinqUser?, peerId: String, senderName: String, body: String, messageId: String, isHtml: Boolean) = onMain {
        peer?.takeIf { it.id.isNotBlank() }?.let { mergeContacts(listOf(it)) }
        val resolvedPeerId = peer?.id?.takeIf { it.isNotBlank() } ?: peerId
        if (isBlocked(resolvedPeerId)) return@onMain
        appendMessage(
            ChatMessage(
                id = messageId,
                peerId = resolvedPeerId,
                senderName = senderName,
                body = body,
                mine = false,
                isHtml = isHtml
            )
        )
        registerIncoming(resolvedPeerId)
        playMessageReceived()
        showInteractionNotification(
            resolvedPeerId,
            senderName,
            if (isHtml) "$senderName sent a rich message" else body,
            messageId.hashCode()
        )
        acknowledgeIncoming(peer, resolvedPeerId, messageId)
    }

    override fun onImage(peer: BlinqUser?, peerId: String, senderName: String, fileName: String, mimeType: String, dataBase64: String, messageId: String) = onMain {
        peer?.takeIf { it.id.isNotBlank() }?.let { mergeContacts(listOf(it)) }
        val resolvedPeerId = peer?.id?.takeIf { it.isNotBlank() } ?: peerId
        if (isBlocked(resolvedPeerId)) return@onMain
        appendMessage(
            ChatMessage(
                id = messageId,
                peerId = resolvedPeerId,
                senderName = senderName,
                body = fileName,
                mine = false,
                isImage = true,
                imageBase64 = dataBase64,
                fileName = fileName,
                mimeType = mimeType
            )
        )
        registerIncoming(resolvedPeerId)
        playMessageReceived()
        showInteractionNotification(resolvedPeerId, senderName, "$senderName sent an image", messageId.hashCode())
        acknowledgeIncoming(peer, resolvedPeerId, messageId)
    }

    override fun onMessageSent(peerId: String, messageId: String) = onMain {
        messagesByPeer.values.flatten().firstOrNull { it.id == messageId }?.let { sent ->
            val list = messagesByPeer[sent.peerId] ?: return@let
            val index = list.indexOf(sent)
            if (index >= 0) {
                list[index] = sent.copy(status = "Sent")
                saveLocalMessages()
            }
        }
    }

    override fun onReceipt(peerId: String, messageId: String, status: String) = onMain {
        messagesByPeer.values.flatten().firstOrNull { it.id == messageId }?.let { sent ->
            val list = messagesByPeer[sent.peerId] ?: return@let
            val index = list.indexOf(sent)
            if (index >= 0) {
                list[index] = sent.copy(status = status)
                saveLocalMessages()
            }
        }
    }

    override fun onTyping(peerId: String, isTyping: Boolean) = onMain {
        if (isBlocked(peerId)) return@onMain
        typingPeers[peerId] = isTyping
    }

    override fun onBuzz(peerId: String, senderName: String) = onMain {
        if (isBlocked(peerId)) return@onMain
        playWhistle()
        showInteractionNotification(peerId, senderName, "$senderName whistled at you.", senderName.hashCode())
    }

    override fun onPushTokenRegistered() = onMain {
        prefs.edit().putBoolean(KEY_PUSH_TOKEN_DIRTY, false).apply()
    }

    override fun onPasswordChanged() = onMain {
        errorText = "Password changed."
    }

    override fun onRecoveryEmailSet() = onMain {
        errorText = "Recovery email saved."
    }

    override fun onPasswordResetRequested() = onMain {
        errorText = "If that account has a recovery email, a reset code was sent."
    }

    override fun onPasswordReset() = onMain {
        errorText = "Password reset. Sign in with the new password."
    }

    override fun onFeedbackSent() = onMain {
        errorText = "Feedback sent. Thank you."
    }

    override fun onAccountDeleted() = onMain {
        signOut()
        errorText = "Account deleted."
    }

    override fun onError(message: String) = onMain {
        isRestoringSession = false
        errorText = message
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "blinq_messages"
        const val PREFS_NAME = "blinq_android"
        const val KEY_PUSH_TOKEN = "pushToken"
        const val KEY_PUSH_TOKEN_DIRTY = "pushTokenDirty"
        const val KEY_SHOW_NOTIFICATIONS = "showNotifications"
        const val KEY_DIRECT_MESSAGE_NOTIFICATIONS = "directMessageNotifications"
        const val KEY_OPEN_CHAT_ON_MESSAGE = "openChatOnMessage"
        const val KEY_PLAY_SOUNDS = "playSounds"
        const val KEY_SEND_TYPING_INDICATORS = "sendTypingIndicators"
        const val KEY_BLOCKED_PEERS = "blockedPeers"
        const val KEY_BLOCKED_PEER_NAMES = "blockedPeerNames"
        const val KEY_BLOCKED_PEER_BLINQ_IDS = "blockedPeerBlinqIds"
        const val KEY_HAS_SEEN_WELCOME = "hasSeenWelcome"
    }
}
