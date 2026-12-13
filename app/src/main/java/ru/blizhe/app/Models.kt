package ru.blizhe.app

enum class Screen {
    Auth, Home, Feed, Profile, Chats, Chat, Me, Blocked
}

data class Look(
    val bg: Long,
    val hair: Long,
    val shirt: Long,
    val skin: Long,
    val female: Boolean = true,
)

data class Person(
    val userId: String,
    val name: String,
    val age: Int,
    val bio: String,
    val avatar: Look,
    val photoUrl: String? = null,
    val distanceKm: Double? = null,
    val online: Boolean = false,
)

data class ChatPreview(
    val chatId: String,
    val peer: Person,
    val lastText: String,
    val unread: Int,
)

data class Message(
    val id: Int,
    val senderId: String,
    val text: String,
    val time: String,
    val sentAt: Long,
)

data class AuthResult(
    val token: String,
    val userId: String,
)

class ApiException(message: String, val code: Int = 0) : Exception(message)

/** Ответ сервера на блокировку/разблокировку: свежие списки чатов и ленты. */
data class BlockResult(
    val chats: List<ChatPreview>,
    val feed: List<Person>,
)

/** Страница ленты: люди и курсор следующей страницы (null — больше нет). */
data class FeedPage(
    val users: List<Person>,
    val nextCursor: Int?,
)

/** Страница сообщений: сообщения и курсор для загрузки более старых (null — это самое начало). */
data class MessagePage(
    val messages: List<Message>,
    val nextCursor: Int?,
)

/** Адрес сервера на этом компьютере. Телефоны должны быть в той же Wi-Fi сети. */
object ApiConfig {
    const val baseUrl = "http://77.233.215.46:8765"
}

sealed class Sheet {
    data class Menu(val userId: String, val name: String) : Sheet()
    data class Report(val userId: String, val name: String, val reason: String = "spam") : Sheet()
    data class ConfirmBlock(val userId: String, val name: String) : Sheet()
}