package ru.blizhe.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.util.ArrayDeque
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Тонкий клиент: сервер — источник истины. ViewModel только отображает ответы backend
 * и заменяет локальные списки целиком («replace-on-change»), без фильтрации и слияния.
 */
class AppViewModel(
    app: Application,
    private val backend: Backend = RemoteBackend(ApiConfig.baseUrl),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AndroidViewModel(app) {
    /** Конструктор по умолчанию для фабрики ViewModel из Compose. */
    constructor(app: Application) : this(app, RemoteBackend(ApiConfig.baseUrl), Dispatchers.IO)

    private val session = SessionStore(app)
    private val stack = ArrayDeque<Screen>()
    private var feedLat: Double? = null
    private var feedLon: Double? = null

    var screen by mutableStateOf(Screen.Auth)
        private set
    var me by mutableStateOf<Person?>(null)
        private set
    var feed by mutableStateOf<List<Person>>(emptyList())
        private set
    /** Курсор следующей страницы ленты; null — весь список уже загружен. */
    var feedCursor by mutableStateOf<Int?>(null)
        private set
    var profile by mutableStateOf<Person?>(null)
        private set
    var chats by mutableStateOf<List<ChatPreview>>(emptyList())
        private set
    var chatId by mutableStateOf<String?>(null)
        private set
    var messages by mutableStateOf<List<Message>>(emptyList())
        private set
    /** Курсор для загрузки более старых сообщений; null — это самое начало диалога. */
    var msgCursor by mutableStateOf<Int?>(null)
        private set
    var sheet by mutableStateOf<Sheet?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var blocked by mutableStateOf<List<Person>>(emptyList())
        private set
    var restoring by mutableStateOf(false)
        private set

    init {
        val token = session.token
        if (token != null) {
            (backend as? RemoteBackend)?.let { it.setToken(token) }
            restore()
        }
    }

    val showBack: Boolean
        get() = screen == Screen.Feed || screen == Screen.Profile || screen == Screen.Chat || screen == Screen.Blocked

    fun notify(text: String) {
        notice = text
    }

    fun consumeNotice() {
        notice = null
    }

    private fun go(next: Screen) {
        stack.addLast(screen)
        screen = next
        sheet = null
    }

    fun back() {
        sheet = null
        screen = if (stack.isEmpty()) Screen.Home else stack.removeLast()
        refresh()
    }

    private fun root(next: Screen) {
        if (me == null) {
            notify("Сначала войдите")
            return
        }
        stack.clear()
        sheet = null
        screen = next
        refresh()
    }

    fun tabSearch() = root(Screen.Home)
    fun tabChats() = root(Screen.Chats)
    fun tabMe() = root(Screen.Me)

    fun openBlocked() {
        go(Screen.Blocked)
        refresh()
    }

    fun closeSheet() {
        sheet = null
    }

    fun login(email: String, password: String) = auth { backend.login(email, password) }

    /** Сервер хранит состояние регистрации; клиент лишь передаёт введённые данные и код. */
    fun register(email: String, password: String) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                withContext(io) { backend.register(email, password) }
                notify("Введите код подтверждения")
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось начать регистрацию")
            } finally {
                busy = false
            }
        }
    }

    fun confirmCode(email: String, password: String, code: String) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                val person = withContext(io) {
                    val result = backend.confirmRegistration(email, password, code.trim())
                    session.token = result.token
                    backend.me()
                }
                me = person
                stack.clear()
                screen = Screen.Home
            } catch (error: ApiException) {
                notify(error.message ?: "Неверный код")
            } finally {
                busy = false
            }
        }
    }

    private fun restore() {
        restoring = true
        viewModelScope.launch {
            try {
                me = withContext(io) { backend.me() }
                screen = Screen.Home
            } catch (error: ApiException) {
                if (error.code == 401) {
                    session.clear()
                    (backend as? RemoteBackend)?.forget()
                } else {
                    notify(error.message ?: "Не удалось восстановить вход")
                }
            } finally {
                restoring = false
            }
        }
    }

    private fun auth(call: () -> AuthResult) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                val person = withContext(io) {
                    val result = call()
                    session.token = result.token
                    backend.me()
                }
                me = person
                stack.clear()
                screen = Screen.Home
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось войти")
            } finally {
                busy = false
            }
        }
    }

    fun find(lat: Double, lon: Double) {
        if (screen != Screen.Home || busy) return
        busy = true
        viewModelScope.launch {
            try {
                val page = withContext(io) { backend.feed(lat, lon) }
                feedLat = lat
                feedLon = lon
                feed = page.users
                feedCursor = page.nextCursor
                go(Screen.Feed)
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось загрузить ленту")
            } finally {
                busy = false
            }
        }
    }

    /** Загружает следующую страницу ленты и дополняет ей список. */
    fun loadMoreFeed() {
        val lat = feedLat ?: return
        val lon = feedLon ?: return
        val cursor = feedCursor ?: return
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                val page = withContext(io) { backend.feed(lat, lon, cursor) }
                feed = feed + page.users
                feedCursor = page.nextCursor
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось загрузить ещё")
            } finally {
                busy = false
            }
        }
    }

    fun updateLocation(lat: Double, lon: Double) {
        if (me == null) return
        viewModelScope.launch {
            try {
                withContext(io) { backend.updateLocation(lat, lon) }
            } catch (_: ApiException) {
            }
        }
    }

    fun openProfile(userId: String) {
        if (screen != Screen.Feed) return
        viewModelScope.launch {
            try {
                profile = withContext(io) { backend.user(userId) }
                go(Screen.Profile)
            } catch (error: ApiException) {
                notify(error.message ?: "Профиль недоступен")
            }
        }
    }

    fun startChat() {
        val person = profile ?: return
        if (screen != Screen.Profile) return
        viewModelScope.launch {
            try {
                val opened = withContext(io) {
                    val result = backend.openChat(person.userId)
                    result to backend.messages(result.chatId)
                }
                chatId = opened.first.chatId
                chats = opened.first.chats
                messages = opened.second.messages
                msgCursor = opened.second.nextCursor
                go(Screen.Chat)
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось открыть чат")
            }
        }
    }

    fun openDialog(id: String) {
        val chat = chats.firstOrNull { it.chatId == id } ?: return
        viewModelScope.launch {
            try {
                val page = withContext(io) { backend.messages(id) }
                chatId = id
                profile = chat.peer
                messages = page.messages
                msgCursor = page.nextCursor
                go(Screen.Chat)
            } catch (error: ApiException) {
                notify(error.message ?: "Диалог недоступен")
            }
        }
    }

    /** Загружает более старые сообщения текущего диалога и дополняет ими начало списка. */
    fun loadOlderMessages() {
        val id = chatId ?: return
        val cursor = msgCursor ?: return
        if (screen != Screen.Chat || busy) return
        busy = true
        viewModelScope.launch {
            try {
                val page = withContext(io) { backend.messages(id, cursor) }
                if (screen != Screen.Chat || chatId != id) return@launch
                messages = page.messages + messages
                msgCursor = page.nextCursor
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось загрузить старые сообщения")
            } finally {
                busy = false
            }
        }
    }

    fun send(text: String) {
        val id = chatId ?: return
        viewModelScope.launch {
            try {
                val sent = withContext(io) { backend.send(id, text) }
                if (messages.none { it.id == sent.message.id }) messages = messages + sent.message
                chats = sent.chats
            } catch (error: ApiException) {
                notify(error.message ?: "Сообщение не отправлено")
            }
        }
    }

    fun refreshChat() {
        val id = chatId ?: return
        if (screen != Screen.Chat) return
        val after = messages.lastOrNull()?.id ?: 0
        viewModelScope.launch {
            try {
                val fresh = withContext(io) { backend.poll(id, after) }
                if (screen != Screen.Chat || chatId != id || fresh.isEmpty()) return@launch
                val known = messages.map { it.id }.toSet()
                val extra = fresh.filter { it.id !in known }
                if (extra.isNotEmpty()) messages = messages + extra
            } catch (_: ApiException) {
            }
        }
    }

    fun refreshChats() {
        if (screen != Screen.Chats || me == null) return
        viewModelScope.launch {
            try {
                chats = withContext(io) { backend.chats() }
            } catch (_: ApiException) {
            }
        }
    }

    fun saveMe(name: String, age: Int, bio: String) {
        viewModelScope.launch {
            try {
                me = withContext(io) { backend.updateMe(name, age, bio) }
                notify("Сохранено")
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось сохранить")
            }
        }
    }

    fun setAvatarPreset(id: String) {
        viewModelScope.launch {
            try {
                me = withContext(io) { backend.setAvatarPreset(id) }
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось сменить аватар")
            }
        }
    }

    fun uploadPhoto(bytes: ByteArray) {
        viewModelScope.launch {
            try {
                me = withContext(io) { backend.uploadAvatar(bytes) }
                notify("Фото сохранено")
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось загрузить фото")
            }
        }
    }

    fun openSafety(userId: String, name: String) {
        sheet = Sheet.Menu(userId, name)
    }

    fun showReport() {
        val menu = sheet as? Sheet.Menu ?: return
        sheet = Sheet.Report(menu.userId, menu.name)
    }

    fun selectReason(reason: String) {
        val report = sheet as? Sheet.Report ?: return
        sheet = report.copy(reason = reason)
    }

    fun askBlock() {
        val menu = sheet as? Sheet.Menu ?: return
        sheet = Sheet.ConfirmBlock(menu.userId, menu.name)
    }

    fun sendReport(comment: String) {
        val report = sheet as? Sheet.Report ?: return
        viewModelScope.launch {
            try {
                withContext(io) { backend.report(report.userId, report.reason, comment) }
                sheet = null
                notify("Жалоба отправлена")
            } catch (error: ApiException) {
                notify(error.message ?: "Жалоба не отправилась")
            }
        }
    }

    /** Блокировка: сервер сам возвращает обновлённые списки — клиент их просто заменяет. */
    fun confirmBlock() {
        val confirm = sheet as? Sheet.ConfirmBlock ?: return
        viewModelScope.launch {
            try {
                val result = withContext(io) { backend.block(confirm.userId) }
                sheet = null
                notify("Пользователь заблокирован")
                chats = result.chats
                feed = result.feed
                feedCursor = null
                if (screen == Screen.Chat && profile?.userId == confirm.userId) {
                    stack.clear()
                    screen = Screen.Chats
                } else if (screen == Screen.Profile && profile?.userId == confirm.userId) {
                    screen = if (stack.isEmpty()) Screen.Home else stack.removeLast()
                }
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось заблокировать")
            }
        }
    }

    fun unblock(userId: String) {
        viewModelScope.launch {
            try {
                val result = withContext(io) {
                    backend.unblock(userId) to backend.blocked()
                }
                notify("Блокировка снята")
                chats = result.first.chats
                feed = result.first.feed
                feedCursor = null
                blocked = result.second
            } catch (error: ApiException) {
                notify(error.message ?: "Не удалось снять блокировку")
            }
        }
    }

    fun logout() {
        feed = emptyList()
        feedCursor = null
        feedLat = null
        feedLon = null
        chats = emptyList()
        messages = emptyList()
        msgCursor = null
        profile = null
        session.clear()
        me = null
        stack.clear()
        sheet = null
        screen = Screen.Auth
        viewModelScope.launch {
            try {
                withContext(io) { backend.logout() }
            } catch (_: ApiException) {
            }
            notify("Вы вышли")
        }
    }

    private fun refresh() {
        val target = screen
        val id = chatId
        viewModelScope.launch {
            try {
                when (target) {
                    Screen.Chats -> chats = withContext(io) { backend.chats() }
                    Screen.Me -> me = withContext(io) { backend.me() }
                    Screen.Blocked -> blocked = withContext(io) { backend.blocked() }
                    Screen.Chat -> if (id != null) {
                        val page = withContext(io) { backend.messages(id) }
                        messages = page.messages
                        msgCursor = page.nextCursor
                    }
                    else -> Unit
                }
            } catch (error: ApiException) {
                notify(error.message ?: "Ошибка")
            }
        }
    }
}