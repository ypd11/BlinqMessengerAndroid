package com.ei.blinqmessenger

data class BlinqUser(
    val id: String = "",
    val username: String = "",
    val blinqId: String = "",
    val displayName: String = "",
    val status: String = "Offline",
    val personalMessage: String = "",
    val avatar: String = "",
    val themeColor: String = "",
    val lastSeenAt: String = ""
) {
    val bestName: String
        get() = displayName.ifBlank { blinqId.ifBlank { username.ifBlank { "Blinq user" } } }
}

data class ContactRequest(
    val id: String,
    val fromUser: BlinqUser
)

data class ChatMessage(
    val id: String,
    val peerId: String,
    val senderName: String,
    val body: String,
    val mine: Boolean,
    val isHtml: Boolean = false,
    val isImage: Boolean = false,
    val imageBase64: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val status: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

data class BlinqTheme(
    val name: String,
    val color: String
)

data class SearchResult(
    val user: BlinqUser
)
