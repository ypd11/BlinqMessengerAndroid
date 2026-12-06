package com.ei.blinqmessenger

import android.net.wifi.WifiManager
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import android.util.Base64
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

private const val DISCOVERY_TAG = "BlinqDiscovery"
private fun shortDiscoveryId(value: String): String = value.take(8).ifBlank { "-" }

/**
 * Direct LAN transport compatible with the Windows Blinq Messenger discovery
 * and length-prefixed JSON protocol. No account server or cloud relay is used.
 */
class BlinqLanClient(
    private val listener: Listener,
    private val wifiManager: WifiManager?
) {
    interface Listener {
        fun onConnecting()
        fun onConnected()
        fun onDisconnected(reason: String)
        fun onPresence(user: BlinqUser)
        fun onSearchResults(query: String, results: List<SearchResult>)
        fun onMessage(peer: BlinqUser?, peerId: String, senderName: String, body: String, messageId: String, isHtml: Boolean)
        fun onImage(peer: BlinqUser?, peerId: String, senderName: String, fileName: String, mimeType: String, dataBase64: String, messageId: String)
        fun onMessageSent(peerId: String, messageId: String)
        fun onReceipt(peerId: String, messageId: String, status: String)
        fun onTyping(peerId: String, isTyping: Boolean)
        fun onBuzz(peerId: String, senderName: String)
        fun onError(message: String)
    }

    private data class Peer(val user: BlinqUser, val address: InetAddress, val port: Int, val protocolVersion: Int)

    private val peers = ConcurrentHashMap<String, Peer>()
    private data class IncomingTransfer(val senderId: String, val senderName: String, val fileName: String, val totalChunks: Int, val isImage: Boolean, val output: ByteArrayOutputStream = ByteArrayOutputStream(), var receivedChunks: Int = 0)
    private val incomingTransfers = ConcurrentHashMap<String, IncomingTransfer>()
    @Volatile private var running = false
    @Volatile private var generation = 0
    @Volatile private var localId = ""
    @Volatile private var localName = "Blinq User"
    @Volatile private var localStatus = "Available"
    @Volatile private var localIdle = false
    @Volatile private var localPersonalMessage = ""
    @Volatile private var localAvatar = ""
    @Volatile private var localTheme = "#1d9bf0"
    @Volatile private var tcpPort = 0
    private var udpSocket: DatagramSocket? = null
    private var tcpServer: ServerSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start(id: String, name: String, status: String, personalMessage: String, avatar: String, theme: String) {
        if (running) return
        localId = id.ifBlank { UUID.randomUUID().toString() }
        localName = name.ifBlank { "Blinq User" }
        localStatus = status.ifBlank { "Available" }
        localIdle = false
        localPersonalMessage = personalMessage
        localAvatar = avatar
        localTheme = theme.ifBlank { "#1d9bf0" }
        listener.onConnecting()
        generation += 1
        val runId = generation
        running = true

        try {
            multicastLock = wifiManager?.createMulticastLock("BlinqLanDiscovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }

        thread(name = "Blinq-LAN-TCP", isDaemon = true) {
            try {
                val server = ServerSocket()
                server.reuseAddress = true
                var bound = false
                for (port in 45455..45475) {
                    try {
                        server.bind(InetSocketAddress(port))
                        bound = true
                        break
                    } catch (_: Exception) {
                    }
                }
                if (!bound) server.bind(InetSocketAddress(0))
                tcpServer = server
                tcpPort = server.localPort
                Log.i(DISCOVERY_TAG, "TCP_LISTENING port=$tcpPort local=${server.inetAddress.hostAddress}")
                listener.onConnected()
                while (running && generation == runId) {
                    val socket = server.accept()
                    Log.i(DISCOVERY_TAG, "TCP_ACCEPT remote=${socket.inetAddress.hostAddress}:${socket.port}")
                    thread(name = "Blinq-LAN-Incoming", isDaemon = true) { readSocket(socket) }
                }
            } catch (e: Exception) {
                if (running && generation == runId) listener.onError("Could not start LAN listener: ${e.message ?: "unknown error"}")
            }
        }

        thread(name = "Blinq-LAN-UDP", isDaemon = true) {
            try {
                val socket = DatagramSocket(null)
                socket.reuseAddress = true
                socket.broadcast = true
                socket.bind(InetSocketAddress(45454))
                udpSocket = socket
                Log.i(DISCOVERY_TAG, "UDP_BOUND local=${socket.localAddress.hostAddress}:${socket.localPort} broadcast=${socket.broadcast} reuse=${socket.reuseAddress}")
                val buffer = ByteArray(65507)
                while (running && generation == runId) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val json = runCatching { JSONObject(String(packet.data, packet.offset, packet.length, Charsets.UTF_8)) }.getOrNull()
                    if (json == null) {
                        Log.w(DISCOVERY_TAG, "UDP_INVALID_JSON from=${packet.address.hostAddress} bytes=${packet.length}")
                        continue
                    }
                    Log.i(DISCOVERY_TAG, "UDP_RECEIVED from=${packet.address.hostAddress} bytes=${packet.length} type=${json.optString("type")} id=${shortDiscoveryId(json.optString("id"))} port=${json.optInt("port", -1)}")
                    handlePresence(json, packet.address)
                }
            } catch (e: Exception) {
                Log.e(DISCOVERY_TAG, "UDP_LISTENER_FAILED", e)
                if (running && generation == runId) listener.onError("LAN discovery unavailable: ${e.message ?: "UDP error"}")
            }
        }

        thread(name = "Blinq-LAN-Presence", isDaemon = true) {
            var directPresenceTicks = 0
            while (running && generation == runId) {
                if (tcpPort > 0 && localStatus != "Invisible") {
                    broadcastPresence("hello")
                    if (++directPresenceTicks >= 5) {
                        directPresenceTicks = 0
                        sendDirectPresenceUpdate()
                    }
                }
                val now = System.currentTimeMillis()
                val expired = peers.values.filter { now - (it.user.lastSeenAt.toLongOrNull() ?: 0L) > 45_000L }
                expired.forEach {
                    if (peers.remove(it.user.id, it)) listener.onPresence(it.user.copy(status = "Offline"))
                }
                try { Thread.sleep(2000) } catch (_: InterruptedException) { break }
            }
        }
    }

    fun disconnect() {
        if (!running) return

        // Tell every known peer directly before closing sockets. UDP is sent
        // as well for devices that have not completed discovery yet.
        val offline = JSONObject()
            .put("type", "presenceBye")
            .put("id", localId)
        peers.values.toList().forEach { peer ->
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(peer.address, peer.port), 500)
                    writeFrame(socket, offline)
                }
            }
        }
        broadcastPresence("bye")
        running = false
        generation += 1
        tcpPort = 0
        runCatching { udpSocket?.close() }
        runCatching { tcpServer?.close() }
        udpSocket = null
        tcpServer = null
        peers.clear()
        runCatching { multicastLock?.release() }
        multicastLock = null
        listener.onDisconnected("LAN disconnected.")
    }

    fun setPresence(status: String, personalMessage: String, displayName: String, avatarBase64: String, themeColor: String) {
        localStatus = status.ifBlank { "Available" }
        localPersonalMessage = personalMessage
        localName = displayName.ifBlank { localName }
        localAvatar = avatarBase64
        localTheme = themeColor.ifBlank { localTheme }
        if (localStatus == "Invisible") {
            broadcastPresence("bye")
            sendDirect(JSONObject().put("type", "presenceBye").put("id", localId))
        } else {
            broadcastPresence("hello")
            sendDirect(JSONObject()
                .put("type", "presenceUpdate")
                .put("id", localId)
                .put("name", localName)
                .put("status", effectiveLocalStatus())
                .put("personalMessage", localPersonalMessage)
                .put("themeColor", localTheme)
            // Full avatar data is exchanged over TCP, not UDP discovery.
                    .put("port", tcpPort)
                .put("protocolVersion", 3))
        }
    }

    fun setIdle(idle: Boolean) {
        if (localStatus != "Available" || localIdle == idle) return
        localIdle = idle
        broadcastPresence("hello")
        sendDirectPresenceUpdate()
    }

    private fun effectiveLocalStatus(): String =
        if (localIdle && localStatus == "Available") "Idle" else localStatus

    fun searchUsers(query: String) {
        val needle = query.trim()
        val matches = peers.values.map { SearchResult(it.user) }
            .filter { needle.isBlank() || it.user.bestName.contains(needle, true) || it.user.id.contains(needle, true) || it.user.blinqId.contains(needle, true) }
        listener.onSearchResults(query, matches)
    }

    fun addContact(peerId: String) {
        peers[peerId]?.let { listener.onPresence(it.user) }
    }


    fun sendMessage(peer: BlinqUser, body: String, isHtml: Boolean = false): String {
        val id = UUID.randomUUID().toString()
        sendTo(peer.id, JSONObject()
            .put("type", "chat")
            .put("fromId", localId)
            .put("fromName", localName)
            .put("presenceStatus", effectiveLocalStatus())
            .put("messageId", id)
            .put("message", body.trim())
            .put("isHtml", isHtml))
        return id
    }

    fun sendImage(peer: BlinqUser, fileName: String, mimeType: String, dataBase64: String): String {
        val id = UUID.randomUUID().toString()
        sendTo(peer.id, JSONObject()
            .put("type", "file")
            .put("fromId", localId)
            .put("fromName", localName)
            .put("presenceStatus", effectiveLocalStatus())
            .put("fileName", fileName)
            .put("isImage", true)
            .put("data", dataBase64)
            .put("messageId", id))
        return id
    }

    fun sendTyping(peer: BlinqUser, isTyping: Boolean) {
        sendTo(peer.id, JSONObject().put("type", "typing").put("fromId", localId).put("fromName", localName).put("isTyping", isTyping))
    }

    fun sendReceipt(peer: BlinqUser, messageId: String, status: String) {
        sendTo(peer.id, JSONObject().put("type", "receipt").put("fromId", localId).put("messageId", messageId).put("status", status))
    }

    fun buzz(peer: BlinqUser) {
        sendTo(peer.id, JSONObject().put("type", "buzz").put("fromId", localId).put("fromName", localName))
    }

    private fun handlePresence(json: JSONObject, address: InetAddress) {
        val type = json.optString("type")
        if (type == "bye") {
            val id = json.optString("id")
            val departed = peers.remove(id)
            if (departed != null) listener.onPresence(departed.user.copy(status = "Offline"))
            return
        }
        if (type != "hello" && type != "presenceUpdate" && type != "manualHello") {
            Log.d(DISCOVERY_TAG, "PRESENCE_IGNORED reason=unsupported_type type=$type from=${address.hostAddress}")
            return
        }
        val id = json.optString("id")
        if (id.isBlank() || id == localId) {
            Log.d(DISCOVERY_TAG, "PRESENCE_IGNORED reason=${if (id.isBlank()) "blank_id" else "self"} from=${address.hostAddress}")
            return
        }
        val announcedStatus = json.optString("status").ifBlank { "Available" }
        if (announcedStatus == "Invisible") {
            Log.i(DISCOVERY_TAG, "PRESENCE_INVISIBLE id=${shortDiscoveryId(id)} from=${address.hostAddress}")
            val departed = peers.remove(id)
            if (departed != null) listener.onPresence(departed.user.copy(status = "Offline"))
            return
        }
        val port = json.optInt("port")
        if (port !in 1..65535) {
            Log.w(DISCOVERY_TAG, "PRESENCE_REJECTED reason=invalid_port id=${shortDiscoveryId(id)} port=$port from=${address.hostAddress}")
            return
        }
        val previousUser = peers[id]?.user
        val peerName = json.optString("name").ifBlank { previousUser?.bestName ?: "Blinq User" }
        val user = BlinqUser(
            id = id,
            username = peerName,
            blinqId = address.hostAddress ?: previousUser?.blinqId ?: "LAN device",
            displayName = peerName,
            status = announcedStatus,
            personalMessage = json.optString("personalMessage").ifBlank { previousUser?.personalMessage.orEmpty() },
            avatar = json.optString("avatar").ifBlank { previousUser?.avatar.orEmpty() },
            themeColor = json.optString("themeColor").ifBlank { previousUser?.themeColor.orEmpty() },
            lastSeenAt = System.currentTimeMillis().toString()
        )
        val peer = Peer(user, address, port, json.optInt("protocolVersion", 1))
        val isNewPeer = peers.put(id, peer) == null
        Log.i(DISCOVERY_TAG, "PRESENCE_ACCEPTED new=$isNewPeer type=$type id=${shortDiscoveryId(id)} name=${peerName.take(32)} from=${address.hostAddress} tcpPort=$port protocol=${peer.protocolVersion}")
        listener.onPresence(user)

        // Reply directly to a newly discovered hello. This makes discovery
        // bidirectional even when the LAN drops one side's UDP broadcast.
        if (type == "hello" && isNewPeer) {
            sendTo(id, JSONObject()
                .put("type", "presenceUpdate")
                .put("id", localId)
                .put("name", localName)
                .put("status", effectiveLocalStatus())
                .put("personalMessage", localPersonalMessage)
                .put("themeColor", localTheme)
                .put("avatar", localAvatar)
                .put("port", tcpPort)
                .put("protocolVersion", 3))
        }
    }

    private fun broadcastPresence(type: String) {
        if (!running || tcpPort <= 0) return
        val payload = JSONObject()
            .put("type", type)
            .put("id", localId)
            .put("name", localName)
            .put("status", effectiveLocalStatus())
            .put("personalMessage", localPersonalMessage)
            .put("themeColor", localTheme)
            // Full avatar data is exchanged over TCP, not UDP discovery.
            .put("port", tcpPort)
            .put("publicChatOpen", false)
            .put("protocolVersion", 3)
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        val destinations = linkedSetOf<InetAddress>()
        runCatching { destinations.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.interfaceAddresses
                val detail = addresses.joinToString(";") { entry -> "${entry.address.hostAddress}->${entry.broadcast?.hostAddress ?: "no-broadcast"}" }
                Log.i(DISCOVERY_TAG, "UDP_INTERFACE name=${networkInterface.name} up=${networkInterface.isUp} loopback=${networkInterface.isLoopback} addresses=$detail")
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                for (entry in addresses) entry.broadcast?.let { destinations.add(it) }
            }
        }
        val socket = udpSocket
        if (socket == null) {
            Log.w(DISCOVERY_TAG, "UDP_SEND_SKIPPED reason=socket_not_bound type=$type bytes=${bytes.size} tcpPort=$tcpPort")
            return
        }
        Log.i(DISCOVERY_TAG, "UDP_BROADCAST type=$type bytes=${bytes.size} destinations=${destinations.joinToString(",") { it.hostAddress }}")
        for (destination in destinations) {
            runCatching {
                socket.send(DatagramPacket(bytes, bytes.size, destination, 45454))
                Log.d(DISCOVERY_TAG, "UDP_SENT type=$type destination=${destination.hostAddress}:45454 bytes=${bytes.size}")
            }.onFailure {
                Log.e(DISCOVERY_TAG, "UDP_SEND_FAILED type=$type destination=${destination.hostAddress}:45454 bytes=${bytes.size} error=${it.message}", it)
            }
        }
    }

    private fun sendDirectPresenceUpdate() {
        val payload = JSONObject()
            .put("type", "presenceUpdate")
            .put("id", localId)
            .put("name", localName)
            .put("status", effectiveLocalStatus())
            .put("personalMessage", localPersonalMessage)
            .put("themeColor", localTheme)
            .put("avatar", localAvatar)
            .put("port", tcpPort)
            .put("protocolVersion", 3)
        sendDirect(payload)
    }

    private fun sendDirect(payload: JSONObject) {
        peers.values.forEach { sendTo(it.user.id, payload) }
    }

    private fun sendTo(peerId: String, payload: JSONObject) {
        val peer = peers[peerId] ?: run {
            listener.onError("That device is no longer available on this LAN.")
            return
        }
        thread(name = "Blinq-LAN-Send", isDaemon = true) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(peer.address, peer.port), 4000)
                    writeFrame(socket, payload)
                }
                val messageId = payload.optString("messageId")
                if (messageId.isNotBlank()) listener.onMessageSent(peerId, messageId)
            }.onFailure {
                // Presence and control packets are best-effort. A stale LAN
                // endpoint or a brief Wi-Fi transition must not surface as a
                // dismissible user-facing error. Keep errors for actual
                // message/file delivery attempts.
                val type = payload.optString("type")
                if (type == "chat" || type == "file" || type == "fileChunk") {
                    listener.onError("Could not send to ${peer.user.bestName}: ${it.message ?: "connection failed"}")
                }
            }
        }
    }

    private fun readSocket(socket: Socket) {
        socket.use { client ->
            try {
                val input = BufferedInputStream(client.getInputStream())
                while (running) {
                    val header = ByteArray(4)
                    readFully(input, header) ?: break
                    val size = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN).getInt()
                    if (size <= 0 || size > 12 * 1024 * 1024) break
                    val data = ByteArray(size)
                    if (readFully(input, data) == null) break
                    val json = runCatching { JSONObject(String(data, Charsets.UTF_8)) }.getOrNull() ?: continue
                    Log.i(DISCOVERY_TAG, "TCP_FRAME_RECEIVED from=${client.inetAddress.hostAddress}:${client.port} bytes=$size type=${json.optString("type")} id=${shortDiscoveryId(json.optString("id"))}")
                    handlePayload(json, client.inetAddress)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handlePayload(json: JSONObject, address: InetAddress) {
        when (json.optString("type")) {
            "manualHello", "hello", "presenceUpdate" -> handlePresence(json, address)
            "presenceBye" -> {
                val id = json.optString("id")
                val departed = peers.remove(id)
                if (departed != null) listener.onPresence(departed.user.copy(status = "Offline"))
            }
            "chat" -> {
                val id = json.optString("fromId")
                val peer = peers[id]
                listener.onMessage(peer?.user, id, json.optString("fromName", peer?.user?.bestName ?: "Blinq User"),
                    json.optString("message"), json.optString("messageId"), json.optBoolean("isHtml"))
            }
            "typing" -> listener.onTyping(json.optString("fromId"), json.optBoolean("isTyping"))
            "receipt" -> listener.onReceipt(json.optString("fromId"), json.optString("messageId"), json.optString("status"))
            "buzz" -> listener.onBuzz(json.optString("fromId"), json.optString("fromName", "Blinq User"))
            "file" -> {
                val id = json.optString("fromId")
                val peer = peers[id]
                val name = json.optString("fromName", peer?.user?.bestName ?: "Blinq User")
                val fileName = json.optString("fileName", "image.png")
                val data = json.optString("data")
                if (data.isNotBlank()) listener.onImage(peer?.user, id, name, fileName, "image/*", data, json.optString("messageId", UUID.randomUUID().toString()))
            }
            "fileChunk" -> handleFileChunk(json)
        }
    }

    private fun handleFileChunk(json: JSONObject) {
        val fileId = json.optString("fileId")
        val senderId = json.optString("fromId")
        val chunkIndex = json.optInt("chunkIndex", -1)
        val totalChunks = json.optInt("totalChunks")
        if (fileId.isBlank() || senderId.isBlank() || totalChunks <= 0 || chunkIndex < 0 || chunkIndex >= totalChunks) return
        val peer = peers[senderId]
        val senderName = json.optString("fromName", peer?.user?.bestName ?: "Blinq User")
        val transfer = if (chunkIndex == 0) {
            IncomingTransfer(
                senderId = senderId,
                senderName = senderName,
                fileName = json.optString("fileName", "image.png"),
                totalChunks = totalChunks,
                isImage = json.optBoolean("isImage")
            ).also { incomingTransfers[fileId] = it }
        } else {
            incomingTransfers[fileId] ?: return
        }
        if (transfer.receivedChunks != chunkIndex) return
        val chunk = runCatching { Base64.decode(json.optString("data"), Base64.DEFAULT) }.getOrNull() ?: return
        transfer.output.write(chunk)
        transfer.receivedChunks++
        if (transfer.receivedChunks >= transfer.totalChunks) {
            incomingTransfers.remove(fileId)
            if (transfer.isImage) {
                val mime = when (transfer.fileName.substringAfterLast('.', "").lowercase()) {
                    "jpg", "jpeg" -> "image/jpeg"
                    "gif" -> "image/gif"
                    "webp" -> "image/webp"
                    "bmp" -> "image/bmp"
                    else -> "image/png"
                }
                val encoded = Base64.encodeToString(transfer.output.toByteArray(), Base64.NO_WRAP)
                listener.onImage(peer?.user, senderId, transfer.senderName, transfer.fileName, mime, encoded, fileId)
            }
        }
    }

    private fun writeFrame(socket: Socket, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(bytes.size).array()
        val output = BufferedOutputStream(socket.getOutputStream())
        output.write(header)
        output.write(bytes)
        output.flush()
    }

    private fun readFully(input: BufferedInputStream, buffer: ByteArray): ByteArray? {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count < 0) return null
            offset += count
        }
        return buffer
    }
}
