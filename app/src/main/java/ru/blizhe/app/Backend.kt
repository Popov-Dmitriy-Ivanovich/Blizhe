package ru.blizhe.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Сетевой слой приложения. Реализация — [RemoteBackend] (REST API сервера). */
interface Backend {
    /** Начинает регистрацию; состояние «ожидает кода» хранит сервер. */
    fun register(email: String, password: String)
    fun confirmRegistration(email: String, password: String, code: String): AuthResult
    fun login(email: String, password: String): AuthResult
    fun logout()
    fun me(): Person
    fun updateMe(name: String, age: Int, bio: String): Person
    fun setAvatarPreset(id: String): Person
    fun uploadAvatar(bytes: ByteArray): Person
    /** Страница людей рядом (курсорная пагинация); клиент заменяет/дополняет локальный список. */
    fun feed(lat: Double, lon: Double, cursor: Int = 0): FeedPage
    fun updateLocation(lat: Double, lon: Double)
    fun user(id: String): Person
    fun chats(): List<ChatPreview>
    /** Создаёт или находит чат; возвращает его id и свежие списки чатов. */
    fun openChat(targetUserId: String): OpenedChat
    /** Страница сообщений чата (самые свежие); beforeId подгружает более старые. */
    fun messages(chatId: String, beforeId: Int? = null): MessagePage
    /** Отправляет сообщение; возвращает его и свежие списки чатов. */
    fun send(chatId: String, text: String): SentMessage
    fun poll(chatId: String, afterId: Int): List<Message>
    fun report(userId: String, reason: String, comment: String)
    /** Блокировка; сервер возвращает обновлённые списки чатов и ленты. */
    fun block(userId: String): BlockResult
    fun unblock(userId: String): BlockResult
    fun blocked(): List<Person>
}

/** Результат создания/поиска чата: id чата и свежий список чатов от сервера. */
data class OpenedChat(val chatId: String, val chats: List<ChatPreview>)

/** Результат отправки сообщения: само сообщение и свежий список чатов от сервера. */
data class SentMessage(val message: Message, val chats: List<ChatPreview>)

private fun clock(epochMs: Long = System.currentTimeMillis()): String {
    return Instant.ofEpochMilli(epochMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
}

/** Клиент сервера Blizhe. Тонкий клиент: сервер — источник истины, клиент только отображает ответы. */
class RemoteBackend(private val baseUrl: String, initialToken: String? = null) : Backend {
    var token: String? = initialToken
        private set

    private fun execute(
        method: String,
        path: String,
        contentType: String = "application/json; charset=utf-8",
        body: ByteArray? = null,
        auth: Boolean = true,
    ): Pair<Int, String> {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = method
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.setRequestProperty("Content-Type", contentType)
            if (auth && token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to text
        } catch (error: Exception) {
            val reason = error.message?.take(80) ?: error.javaClass.simpleName
            throw ApiException("Нет связи с $baseUrl ($reason)")
        } finally {
            connection.disconnect()
        }
    }

    private fun request(method: String, path: String, body: JSONObject? = null, auth: Boolean = true): JSONObject {
        val (code, text) = execute(method, path, body = body?.toString()?.toByteArray(Charsets.UTF_8), auth = auth)
        val json = if (text.isBlank()) JSONObject() else JSONObject(text)
        if (code !in 200..299) throw ApiException(json.optString("detail", "Ошибка сервера"), code)
        return json
    }

    private fun person(json: JSONObject): Person {
        val userId = json.getString("user_id")
        val preset = json.optString("avatar_preset").ifBlank { null }
        val look = AvatarCatalog.byId(preset)?.look ?: AvatarCatalog.fallback(userId)
        val photo = if (json.optBoolean("has_photo")) {
            val path = json.optString("avatar_url").ifBlank { "/assets/avatar/$userId" }
            "$baseUrl$path?v=${json.optInt("avatar_rev")}"
        } else {
            null
        }
        return Person(
            userId = userId,
            name = json.optString("name"),
            age = json.optInt("age"),
            bio = json.optString("bio"),
            avatar = look,
            photoUrl = photo,
            distanceKm = if (json.has("distance_km") && !json.isNull("distance_km")) json.getDouble("distance_km") else null,
            online = json.optBoolean("is_online"),
        )
    }

    private fun people(array: org.json.JSONArray): List<Person> =
        buildList { for (i in 0 until array.length()) add(person(array.getJSONObject(i))) }

    private fun chatPreviews(array: org.json.JSONArray): List<ChatPreview> = buildList {
        for (i in 0 until array.length()) {
            val chat = array.getJSONObject(i)
            val last = chat.optJSONObject("last_message")
            add(
                ChatPreview(
                    chatId = chat.getString("chat_id"),
                    peer = person(chat.getJSONObject("peer")),
                    lastText = last?.optString("text") ?: "Диалог пуст",
                    unread = chat.optInt("unread_count"),
                ),
            )
        }
    }

    private fun message(json: JSONObject): Message {
        val sentAt = runCatching { Instant.parse(json.optString("timestamp")).toEpochMilli() }
            .getOrDefault(System.currentTimeMillis())
        return Message(
            id = json.getInt("message_id"),
            senderId = json.getString("sender_id"),
            text = json.optString("text"),
            time = clock(sentAt),
            sentAt = sentAt,
        )
    }

    private fun messages(json: JSONObject): List<Message> {
        val array = json.getJSONArray("messages")
        return buildList { for (i in 0 until array.length()) add(message(array.getJSONObject(i))) }
    }

    override fun register(email: String, password: String) {
        request("POST", "/api/v1/register", JSONObject().put("email", email).put("password", password), auth = false)
    }

    override fun confirmRegistration(email: String, password: String, code: String): AuthResult {
        val json = request(
            "POST",
            "/api/v1/register/confirm",
            JSONObject().put("email", email).put("password", password).put("code", code),
            auth = false,
        )
        token = json.getString("token")
        return AuthResult(token!!, json.getString("user_id"))
    }

    override fun login(email: String, password: String): AuthResult {
        val json = request("POST", "/api/v1/login", JSONObject().put("email", email).put("password", password), auth = false)
        token = json.getString("token")
        return AuthResult(token!!, json.getString("user_id"))
    }

    override fun me() = person(request("GET", "/api/v1/users/me"))

    override fun updateMe(name: String, age: Int, bio: String): Person {
        val body = JSONObject().put("name", name).put("age", age).put("bio", bio)
        return person(request("PATCH", "/api/v1/users/me", body))
    }

    override fun setAvatarPreset(id: String): Person {
        return person(request("PUT", "/api/v1/users/me/avatar", JSONObject().put("preset", id)))
    }

    override fun uploadAvatar(bytes: ByteArray): Person {
        val (code, text) = execute("POST", "/api/v1/users/me/avatar", contentType = "image/jpeg", body = bytes)
        val json = if (text.isBlank()) JSONObject() else JSONObject(text)
        if (code !in 200..299) throw ApiException(json.optString("detail", "Не удалось загрузить фото"), code)
        return person(json)
    }

    override fun feed(lat: Double, lon: Double, cursor: Int): FeedPage {
        val json = request("GET", "/api/v1/users/feed?lat=$lat&lon=$lon&cursor=$cursor&limit=20")
        val next = if (json.isNull("next_cursor")) null else json.optInt("next_cursor")
        return FeedPage(people(json.getJSONArray("users")), next)
    }

    override fun updateLocation(lat: Double, lon: Double) {
        request("POST", "/api/v1/users/me/location", JSONObject().put("lat", lat).put("lon", lon))
    }

    override fun user(id: String) = person(request("GET", "/api/v1/users/$id"))

    override fun chats(): List<ChatPreview> = chatPreviews(request("GET", "/api/v1/chats").getJSONArray("chats"))

    override fun openChat(targetUserId: String): OpenedChat {
        val json = request("POST", "/api/v1/chats", JSONObject().put("target_user_id", targetUserId))
        return OpenedChat(json.getString("chat_id"), chatPreviews(json.getJSONArray("updated_chats")))
    }

    override fun messages(chatId: String, beforeId: Int?): MessagePage {
        val cursorParam = if (beforeId != null) "&before_id=$beforeId" else ""
        val json = request("GET", "/api/v1/chats/$chatId/messages?limit=20$cursorParam")
        val next = if (json.isNull("next_cursor")) null else json.optInt("next_cursor")
        return MessagePage(messages(json), next)
    }

    override fun send(chatId: String, text: String): SentMessage {
        val json = request("POST", "/api/v1/chats/$chatId/messages", JSONObject().put("text", text))
        return SentMessage(message(json.getJSONObject("message")), chatPreviews(json.getJSONArray("updated_chats")))
    }

    override fun poll(chatId: String, afterId: Int): List<Message> =
        messages(request("GET", "/api/v1/chats/$chatId/poll?after_id=$afterId"))

    override fun report(userId: String, reason: String, comment: String) {
        request("POST", "/api/v1/users/$userId/reports", JSONObject().put("reason", reason).put("comment", comment))
    }

    override fun block(userId: String): BlockResult {
        val json = request("POST", "/api/v1/users/$userId/block", JSONObject())
        return BlockResult(chatPreviews(json.getJSONArray("updated_chats")), people(json.getJSONArray("updated_feed")))
    }

    override fun unblock(userId: String): BlockResult {
        val json = request("DELETE", "/api/v1/users/$userId/block")
        return BlockResult(chatPreviews(json.getJSONArray("updated_chats")), people(json.getJSONArray("updated_feed")))
    }

    override fun blocked(): List<Person> = people(request("GET", "/api/v1/users/blocked").getJSONArray("users"))

    override fun logout() {
        try {
            if (token != null) request("POST", "/api/v1/logout", JSONObject())
        } finally {
            token = null
        }
    }

    fun forget() {
        token = null
    }

    fun setToken(value: String) {
        token = value
    }
}