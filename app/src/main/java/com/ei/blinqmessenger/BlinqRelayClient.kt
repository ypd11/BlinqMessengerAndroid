package com.ei.blinqmessenger

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class BlinqRelayClient(
    private val listener: Listener
) {
    interface Listener {
        fun onConnecting()
        fun onConnected()
        fun onDisconnected(reason: String)
        fun onAuthenticated(token: String, user: BlinqUser, contacts: List<BlinqUser>, requests: List<ContactRequest>)
        fun onContacts(contacts: List<BlinqUser>, requests: List<ContactRequest>)
        fun onContactRequest(request: ContactRequest)
        fun onPresence(user: BlinqUser)
        fun onSearchResults(query: String, results: List<SearchResult>)
        fun onMessage(peer: BlinqUser?, peerId: String, senderName: String, body: String, messageId: String, isHtml: Boolean)
        fun onImage(peer: BlinqUser?, peerId: String, senderName: String, fileName: String, mimeType: String, dataBase64: String, messageId: String)
        fun onMessageSent(peerId: String, messageId: String)
        fun onReceipt(peerId: String, messageId: String, status: String)
        fun onTyping(peerId: String, isTyping: Boolean)
        fun onBuzz(peerId: String, senderName: String)
        fun onPushTokenRegistered()
        fun onPasswordChanged()
        fun onRecoveryEmailSet()
        fun onPasswordResetRequested()
        fun onPasswordReset()
        fun onFeedbackSent()
        fun onAccountDeleted()
        fun onError(message: String)
    }

    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val pendingWrites = mutableListOf<JSONObject>()
    private val writeExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var running = false

    fun connect(host: String, port: Int) {
        disconnect()
        running = true
        listener.onConnecting()
        thread(name = "BlinqRelayClient", isDaemon = true) {
            try {
                val nextSocket = Socket(host, port)
                val nextWriter = BufferedWriter(OutputStreamWriter(nextSocket.getOutputStream(), Charsets.UTF_8))
                socket = nextSocket
                writer = nextWriter
                listener.onConnected()
                flushPendingWrites()

                BufferedReader(InputStreamReader(nextSocket.getInputStream(), Charsets.UTF_8)).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) handle(JSONObject(line))
                    }
                }
                listener.onDisconnected("Disconnected.")
            } catch (e: Exception) {
                listener.onDisconnected(e.message ?: "Could not connect to Blinq server.")
            } finally {
                running = false
                writer = null
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
                socket = null
            }
        }
    }

    fun disconnect() {
        running = false
        synchronized(this) {
            pendingWrites.clear()
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        writer = null
    }

    fun signUp(username: String, password: String, displayName: String, email: String) {
        send(JSONObject().put("type", "signup").put("username", username.trim()).put("password", password).put("displayName", displayName.trim()).put("email", email.trim()))
    }

    fun login(username: String, password: String) {
        send(JSONObject().put("type", "login").put("username", username.trim()).put("password", password))
    }

    fun resume(token: String) {
        send(JSONObject().put("type", "resume").put("token", token.trim()))
    }

    fun setPresence(status: String, personalMessage: String, displayName: String, avatarBase64: String, themeColor: String, searchable: Boolean) {
        send(
            JSONObject()
                .put("type", "setPresence")
                .put("status", status)
                .put("personalMessage", personalMessage)
                .put("displayName", displayName)
                .put("avatar", avatarBase64)
                .put("themeColor", themeColor)
                .put("searchable", searchable)
        )
    }

    fun registerPushToken(token: String) {
        send(JSONObject().put("type", "registerPushToken").put("platform", "android").put("token", token.trim()))
    }

    fun searchUsers(query: String) {
        send(JSONObject().put("type", "searchUsers").put("query", query.trim()))
    }

    fun addContact(blinqId: String) {
        send(JSONObject().put("type", "addContact").put("to", normalizeBlinqId(blinqId)))
    }

    fun removeContact(peer: BlinqUser) {
        send(JSONObject().put("type", "removeContact").put("to", peer.blinqId))
    }

    fun acceptContact(requestId: String) {
        send(JSONObject().put("type", "acceptContact").put("requestId", requestId))
    }

    fun rejectContact(requestId: String) {
        send(JSONObject().put("type", "rejectContact").put("requestId", requestId))
    }

    fun sendMessage(peer: BlinqUser, body: String, isHtml: Boolean = false): String {
        val messageId = UUID.randomUUID().toString()
        send(
            JSONObject()
                .put("type", "message")
                .put("to", peer.blinqId)
                .put("body", body.trim())
                .put("isHtml", isHtml)
                .put("clientMessageId", messageId)
        )
        return messageId
    }

    fun sendImage(peer: BlinqUser, fileName: String, mimeType: String, dataBase64: String): String {
        val messageId = UUID.randomUUID().toString()
        send(
            JSONObject()
                .put("type", "imageMessage")
                .put("to", peer.blinqId)
                .put("fileName", fileName)
                .put("mimeType", mimeType)
                .put("data", dataBase64)
                .put("clientMessageId", messageId)
        )
        return messageId
    }

    fun sendTyping(peer: BlinqUser, isTyping: Boolean) {
        send(JSONObject().put("type", "typing").put("to", peer.blinqId).put("isTyping", isTyping))
    }

    fun sendReceipt(peer: BlinqUser, messageId: String, status: String) {
        send(JSONObject().put("type", "receipt").put("to", peer.blinqId).put("messageId", messageId).put("status", status))
    }

    fun buzz(peer: BlinqUser) {
        send(JSONObject().put("type", "buzz").put("to", peer.blinqId))
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        send(JSONObject().put("type", "changePassword").put("currentPassword", currentPassword).put("newPassword", newPassword))
    }

    fun setRecoveryEmail(email: String, password: String) {
        send(JSONObject().put("type", "setRecoveryEmail").put("email", email.trim()).put("password", password))
    }

    fun requestPasswordReset(identifier: String) {
        send(JSONObject().put("type", "requestPasswordReset").put("identifier", identifier.trim()))
    }

    fun resetPassword(identifier: String, code: String, newPassword: String) {
        send(JSONObject().put("type", "resetPassword").put("identifier", identifier.trim()).put("code", code.trim()).put("newPassword", newPassword))
    }

    fun sendFeedback(category: String, message: String, contactEmail: String, platform: String, appVersion: String, debugInfo: String) {
        send(
            JSONObject()
                .put("type", "sendFeedback")
                .put("category", category.trim())
                .put("message", message.trim())
                .put("contactEmail", contactEmail.trim())
                .put("platform", platform.trim())
                .put("appVersion", appVersion.trim())
                .put("debugInfo", debugInfo.trim())
        )
    }

    fun deleteAccount(password: String) {
        send(JSONObject().put("type", "deleteAccount").put("password", password))
    }

    private fun send(objectValue: JSONObject) {
        val activeWriter = writer
        if (activeWriter == null) {
            synchronized(this) {
                if (running) {
                    pendingWrites.add(objectValue)
                    return
                }
            }
            listener.onError("Not connected to the Blinq server yet.")
            return
        }
        writeExecutor.execute {
            try {
                write(activeWriter, objectValue)
            } catch (e: Exception) {
                listener.onError(e.message?.takeIf { it.isNotBlank() } ?: "Could not send request. Check the connection and try again.")
            }
        }
    }

    private fun flushPendingWrites() {
        val activeWriter = writer ?: return
        val writes = synchronized(this) {
            val copy = pendingWrites.toList()
            pendingWrites.clear()
            copy
        }
        writeExecutor.execute {
            for (objectValue in writes) {
                try {
                    write(activeWriter, objectValue)
                } catch (e: Exception) {
                    listener.onError(e.message?.takeIf { it.isNotBlank() } ?: "Could not send queued request.")
                    break
                }
            }
        }
    }

    private fun write(activeWriter: BufferedWriter, objectValue: JSONObject) {
        val line = objectValue.toString()
        synchronized(this) {
            if (writer !== activeWriter) {
                pendingWrites.add(objectValue)
                return
            }
            activeWriter.write(line)
            activeWriter.newLine()
            activeWriter.flush()
        }
    }

    private fun handle(objectValue: JSONObject) {
        when (val type = objectValue.optString("type")) {
            "authenticated" -> listener.onAuthenticated(
                objectValue.optString("token"),
                objectValue.optJSONObject("user").toUser(),
                objectValue.optJSONArray("contacts").toUsers(),
                objectValue.optJSONArray("contactRequests").toRequests()
            )
            "contacts" -> listener.onContacts(
                objectValue.optJSONArray("contacts").toUsers(),
                objectValue.optJSONArray("contactRequests").toRequests()
            )
            "presence", "presenceSet" -> listener.onPresence(objectValue.optJSONObject("user").toUser())
            "userSearchResults" -> listener.onSearchResults(
                objectValue.optString("query"),
                objectValue.optJSONArray("users").toSearchResults()
            )
            "contactRequest" -> {
                val request = objectValue.optJSONObject("request").toRequest()
                if (request != null) listener.onContactRequest(request)
            }
            "contactRemoved" -> Unit
            "message" -> {
                val message = objectValue.optJSONObject("message") ?: JSONObject()
                val from = objectValue.optJSONObject("fromUser").toUser()
                val peerId = from.id.ifBlank { message.optString("from") }
                listener.onMessage(
                    from,
                    peerId,
                    from.bestName,
                    message.optString("body"),
                    message.optString("id"),
                    message.optBoolean("isHtml", false)
                )
            }
            "imageMessage" -> {
                val message = objectValue.optJSONObject("message") ?: JSONObject()
                val from = objectValue.optJSONObject("fromUser").toUser()
                val peerId = from.id.ifBlank { message.optString("from") }
                listener.onImage(
                    from,
                    peerId,
                    from.bestName,
                    message.optString("fileName", "image"),
                    message.optString("mimeType", "image/png"),
                    message.optString("data"),
                    message.optString("id")
                )
            }
            "messageSent" -> {
                val message = objectValue.optJSONObject("message") ?: JSONObject()
                listener.onMessageSent(message.optString("to"), message.optString("id"))
            }
            "typing" -> listener.onTyping(objectValue.optJSONObject("fromUser").toUser().id, objectValue.optBoolean("isTyping"))
            "receipt" -> listener.onReceipt(
                objectValue.optJSONObject("fromUser").toUser().id,
                objectValue.optString("messageId"),
                objectValue.optString("status")
            )
            "buzz" -> {
                val from = objectValue.optJSONObject("fromUser").toUser()
                listener.onBuzz(from.id, from.bestName)
            }
            "pushTokenRegistered" -> listener.onPushTokenRegistered()
            "passwordChanged" -> listener.onPasswordChanged()
            "recoveryEmailSet" -> listener.onRecoveryEmailSet()
            "passwordResetRequested" -> listener.onPasswordResetRequested()
            "passwordReset" -> listener.onPasswordReset()
            "feedbackSent" -> listener.onFeedbackSent()
            "accountDeleted" -> listener.onAccountDeleted()
            "ping" -> send(JSONObject().put("type", "pong"))
            "error" -> listener.onError(objectValue.optString("message", "Server error."))
            else -> if (type.isNotBlank()) listener.onError("Unsupported server message: $type")
        }
    }

    private fun normalizeBlinqId(value: String): String {
        val trimmed = value.trim().lowercase()
        return if (trimmed.contains("@")) trimmed else "$trimmed@blinqm.net"
    }
}

private fun JSONObject?.toUser(): BlinqUser {
    if (this == null) return BlinqUser()
    return BlinqUser(
        id = optString("id"),
        username = optString("username"),
        blinqId = optString("blinqId"),
        displayName = optString("displayName"),
        status = optString("status", "Offline"),
        personalMessage = optString("personalMessage"),
        avatar = optString("avatar"),
        themeColor = optString("themeColor"),
        lastSeenAt = optString("lastSeenAt")
    )
}

private fun JSONArray?.toUsers(): List<BlinqUser> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) add(optJSONObject(index).toUser())
    }.filter { it.id.isNotBlank() }
}

private fun JSONArray?.toSearchResults(): List<SearchResult> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) add(SearchResult(optJSONObject(index).toUser()))
    }.filter { it.user.id.isNotBlank() }
}

private fun JSONObject?.toRequest(): ContactRequest? {
    if (this == null) return null
    val requestId = optString("id")
    val fromUser = optJSONObject("fromUser").toUser()
    return if (requestId.isBlank() || fromUser.id.isBlank()) null else ContactRequest(requestId, fromUser)
}

private fun JSONArray?.toRequests(): List<ContactRequest> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) optJSONObject(index).toRequest()?.let(::add)
    }
}
