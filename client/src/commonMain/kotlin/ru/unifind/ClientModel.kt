package ru.unifind

import androidx.compose.runtime.*
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.*
import kotlinx.datetime.*
import kotlinx.serialization.SerializationException

enum class Screen(
    val title: String,
) {
    Login("Вход"),
    Register("Регистрация"),
    Feed("Объявления"),
    Mine("Мои вещи"),
    Claims("Мои заявки"),
    Profile("Профиль"),
    Detail("Объявление"),
    Create("Новое объявление"),
    Edit("Редактирование"),
    Apply("Новая заявка"),
}

val Screen.refreshable get() = this == Screen.Feed || this == Screen.Mine || this == Screen.Detail || this == Screen.Claims || this == Screen.Profile

enum class RefreshState { Idle, Updating, Updated }

data class Confirm(
    val title: String,
    val text: String,
    val label: String,
    val path: String,
    val success: String,
)

internal val campusChoices = listOf("Кронва", "Ломо", "Вязьма").associateWith { it }

val categories =
    mapOf(
        "ELECTRONICS" to "Электроника",
        "KEYS" to "Ключи",
        "DOCUMENTS" to "Документы",
        "BAGS" to "Сумки",
        "CLOTHING" to "Одежда",
        "OTHER" to "Другое",
    )

@OptIn(kotlin.time.ExperimentalTime::class)
fun today() =
    kotlin.time.Clock.System
        .now()
        .toLocalDateTime(TimeZone.UTC)
        .date
        .toString()

fun dateError(value: String): String? =
    when {
        !Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value) ||
            runCatching { LocalDate.parse(value) }.isFailure -> "Введите дату в формате ГГГГ-ММ-ДД"
        value < "2000-01-01" || value > today() -> "Укажите дату с 01.01.2000 по сегодня"
        else -> null
    }

private val limits =
    mapOf(
        "name" to 2..80,
        "title" to 3..120,
        "description" to 10..3000,
        "campus" to 1..80,
        "location" to 1..160,
        "contact" to 3..200,
        "evidence" to 10..2000,
    )

fun validate(
    key: String,
    raw: String,
): String? {
    val value = raw.trim()
    val range = limits[key]
    val length = (if (key == "password") raw else value).count { !it.isLowSurrogate() }
    return when {
        key == "campus" && value.isEmpty() -> "Выберите корпус"
        key == "meetingCampus" && value !in campusChoices -> "Выберите корпус из списка"
        value.isEmpty() -> "Заполните поле"
        raw.contains('\u0000') -> "Удалите нулевой символ"
        range != null && length !in range -> "Нужно от ${range.first} до ${range.last} символов"
        key == "email" && (value.length > 254 || !Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""").matches(value)) ->
            "Введите почту, например student@uni.ru"
        key == "password" && length !in 10..128 -> "Пароль должен содержать от 10 до 128 символов"
        key == "eventDate" -> dateError(value)
        else -> null
    }
}

class ClientModel(
    private val loginStore: LoginStore? = null,
) {
    private val api = Api()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val read = mutableStateOf<Job?>(null)
    private val history = mutableStateListOf(Screen.Login)
    private val session = mutableStateOf<Session?>(null)
    private val token get() = session.value?.token.orEmpty()
    val user get() = session.value?.user
    val screen get() = history.last()
    val rootScreen get() = history.first()
    val canBack get() = history.size > 1
    val fields = mutableStateMapOf<String, String>()
    val errors = mutableStateMapOf<String, String>()
    val filters = mutableStateMapOf<String, String>()
    val showFilters = mutableStateOf(false)
    val draftFilters = mutableStateMapOf<String, String>()

    fun openFilters() {
        draftFilters.clear()
        draftFilters.putAll(filters)
        showFilters.value = true
    }

    val query = mutableStateOf("")
    val mineStatus = mutableStateOf("ACTIVE")
    val posts = mutableStateOf(emptyList<Post>())
    val detail = mutableStateOf<Post?>(null)
    val detailClaims = mutableStateOf(emptyList<Claim>())
    val claims = mutableStateOf(emptyList<Claim>())
    val claimPosts = mutableStateOf(emptyMap<String, Post>())
    val hasResults = mutableStateOf(false)

    private data class PostList(
        val params: Map<String, String>,
        val items: List<Post>,
    )

    private val lastPosts = mutableMapOf<Screen, PostList>()
    private val lastClaims = mutableStateOf<List<Claim>?>(null)

    private fun invalidateLists() {
        lastPosts.clear()
        lastClaims.value = null
    }

    val owner get() = detail.value?.authorId == user?.id
    val loading = mutableStateOf(false)
    val refreshState = mutableStateOf(RefreshState.Idle)
    val operation = mutableStateOf("")
    val writing get() = operation.value.isNotEmpty()
    val error = mutableStateOf("")
    val notice = mutableStateOf("")
    val confirm = mutableStateOf<Confirm?>(null)
    val readFailed = mutableStateOf(false)
    private val loginWarning = mutableStateOf(false)
    val restoring = mutableStateOf(false)
    val canRetryLogin = mutableStateOf(false)

    init {
        restoreLogin()
    }

    fun restoreLogin() {
        val store = loginStore ?: return
        if (restoring.value || writing || user != null || screen != Screen.Login) return
        restoring.value = true
        canRetryLogin.value = false
        error.value = ""
        scope.launch {
            try {
                val saved =
                    try {
                        store.load() ?: return@launch
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        error.value = "Не удалось прочитать сохранённый вход. Войдите вручную."
                        return@launch
                    }
                fields["email"] = saved.email
                val active =
                    saved.token?.let { token ->
                        try {
                            Session(token, api.account(token))
                        } catch (e: ApiFailure) {
                            if (e.status != 401) throw e
                            null
                        }
                    }
                if (active != null) {
                    session.value = active
                } else {
                    signIn(false, mapOf("email" to saved.email, "password" to saved.password))
                }
                go(Screen.Feed)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (e is ApiFailure && e.status == 401) {
                    runCatching { store.clear() }
                } else {
                    canRetryLogin.value = true
                }
                fail(e)
            } finally {
                restoring.value = false
            }
        }
    }

    private suspend fun signIn(
        register: Boolean,
        data: Map<String, String>,
    ) {
        val result = api.signIn(register, data)
        loginStore?.let { store ->
            try {
                store.save(SavedLogin(result.user.email, data.getValue("password"), result.token))
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                runCatching { store.clear() }
                loginWarning.value = true
            }
        }
        session.value = result
    }

    fun close() {
        scope.cancel()
        api.close()
    }

    private fun reset() {
        session.value = null
        refreshState.value = RefreshState.Idle
        history.clear()
        history.add(Screen.Login)
        fields.clear()
        errors.clear()
        filters.clear()
        draftFilters.clear()
        showFilters.value = false
        query.value = ""
        posts.value = emptyList()
        detail.value = null
        detailClaims.value = emptyList()
        claims.value = emptyList()
        invalidateLists()
        claimPosts.value = emptyMap()
        hasResults.value = false
        mineStatus.value = "ACTIVE"
        notice.value = ""
        readFailed.value = false
    }

    fun go(
        page: Screen,
        postId: String? = null,
    ) {
        if (writing) return
        canRetryLogin.value = false
        if (page in listOf(Screen.Mine, Screen.Feed, Screen.Claims, Screen.Profile)) history.clear()
        history.add(page)
        if (page == Screen.Detail) {
            selected.value = requireNotNull(postId)
            detail.value = if (rootScreen == Screen.Claims) claimPosts.value[postId] else posts.value.firstOrNull { it.id == postId }
            detailClaims.value = emptyList()
        }
        prepare()
    }

    fun back() {
        if (showFilters.value) {
            showFilters.value = false
            return
        }
        if (writing || !canBack) return
        history.removeAt(history.lastIndex)
        prepare()
    }

    private fun prepare() {
        showFilters.value = false
        fields.clear()
        errors.clear()
        notice.value = ""
        when (screen) {
            Screen.Create -> fields.putAll(mapOf("type" to "LOST", "category" to "ELECTRONICS", "eventDate" to today()))
            Screen.Edit ->
                detail.value!!.run {
                    fields.putAll(
                        mapOf(
                            "title" to title,
                            "description" to description,
                            "location" to location,
                            "category" to category,
                            "campus" to campus,
                            "eventDate" to eventDate,
                            "type" to type,
                        ),
                    )
                }
            else -> Unit
        }
        refresh()
        if (loginWarning.value) {
            notice.value = "Не удалось сохранить вход на этом устройстве."
            loginWarning.value = false
        }
    }

    private val selected = mutableStateOf("")

    private suspend fun <T> all(fetch: suspend (Int) -> List<T>): List<T> {
        val result = mutableListOf<T>()
        do {
            val page = fetch(result.size)
            result.addAll(page)
        } while (page.size == 100)
        return result
    }

    private suspend fun loadPosts(
        page: Screen,
        params: Map<String, String>,
    ): List<Post> {
        if (page == Screen.Mine && params["status"] == "RETURNED") return all { api.returns(token, it) }
        val auth = if (page == Screen.Mine) token else null
        return all { offset ->
            api.posts(auth, params + mapOf("limit" to "100", "offset" to "$offset"))
        }
    }

    fun requestRefresh() {
        if (loading.value || writing || !screen.refreshable) return
        refresh(manual = true)
    }

    fun refresh(manual: Boolean = false) {
        if (writing) return
        read.value?.cancel()
        error.value = ""
        readFailed.value = false
        refreshState.value = if (manual) RefreshState.Updating else RefreshState.Idle
        loading.value = screen.refreshable
        hasResults.value = false
        if (!loading.value) return
        val page = screen
        val params = if (page == Screen.Mine) mapOf("status" to mineStatus.value) else filters.toMap()
        when (page) {
            Screen.Feed, Screen.Mine -> {
                val cached = lastPosts[page]?.takeIf { it.params == params }
                posts.value = cached?.items.orEmpty()
                hasResults.value = cached != null
            }
            Screen.Profile -> hasResults.value = true
            Screen.Detail -> hasResults.value = detail.value?.id == selected.value
            Screen.Claims -> {
                claims.value = lastClaims.value.orEmpty()
                hasResults.value = lastClaims.value != null
            }
            else -> Unit
        }
        read.value =
            scope.launch {
                try {
                    when (page) {
                        Screen.Feed, Screen.Mine -> {
                            val list = loadPosts(page, params)
                            ensureActive()
                            lastPosts[page] = PostList(params, list)
                            posts.value = list
                        }
                        Screen.Claims -> {
                            val list = all { api.claims(token, null, it) }
                            val related = relatedPosts(list, { all { api.returns(token, it) } }, api::post)
                            ensureActive()
                            claimPosts.value = related
                            lastClaims.value = list
                            claims.value = list
                        }
                        Screen.Profile -> {
                            val account = api.account(token)
                            ensureActive()
                            session.value = session.value?.copy(user = account)
                        }
                        Screen.Detail -> {
                            val post = api.post(selected.value)
                            val incoming = post.authorId == user?.id
                            val list = all { api.claims(token, if (incoming) post.id else null, it) }
                            val relevant = list.filter { it.postId == post.id }
                            val participant = incoming || relevant.any { it.status == "COMPLETED" }
                            val result =
                                if (post.status == "RETURNED" && participant) {
                                    api.returns(token, 0, post.id).singleOrNull() ?: post
                                } else {
                                    post
                                }
                            ensureActive()
                            detailClaims.value = relevant
                            detail.value = result
                        }
                        else -> Unit
                    }
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    readFailed.value = true
                    fail(e)
                } finally {
                    if (isActive) {
                        loading.value = false
                        refreshState.value = if (manual && !readFailed.value && user != null) RefreshState.Updated else RefreshState.Idle
                    }
                }
            }
    }

    private fun fail(e: Exception) {
        if (e is ApiFailure && e.status == 401 && user != null) reset()
        val message =
            when (e) {
                is ApiFailure -> e.message
                is HttpRequestTimeoutException -> "Сервер долго не отвечает. Проверьте соединение."
                is SerializationException -> "Не удалось прочитать ответ сервера."
                else -> "Нет связи с сервером. Проверьте подключение."
            }
        val uncertain = writing && user != null && (e !is ApiFailure || e.status >= 500)
        error.value = if (uncertain) "$message Перед повтором обновите список и проверьте результат." else message
    }

    private fun write(
        label: String,
        action: suspend () -> Unit,
        done: () -> Unit,
    ) {
        if (writing || loading.value) return
        operation.value = label
        notice.value = ""
        error.value = ""
        scope.launch {
            try {
                action()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                invalidateLists()
                fail(e)
                return@launch
            } finally {
                operation.value = ""
            }
            invalidateLists()
            done()
        }
    }

    fun submit() {
        val page = screen
        val keys =
            when (page) {
                Screen.Login -> listOf("email", "password")
                Screen.Register -> listOf("name", "email", "password")
                Screen.Apply -> listOfNotNull("evidence", "contact", "meetingCampus".takeIf { it in fields })
                Screen.Create, Screen.Edit -> listOf("type", "category", "title", "description", "campus", "location", "eventDate")
                else -> return
            }
        errors.clear()
        val data =
            keys.associateWith { key ->
                val raw = fields[key].orEmpty()
                validate(key, raw)?.let { errors[key] = it }
                if (key == "password") raw else raw.trim()
            }
        if (errors.isNotEmpty()) return
        when (page) {
            Screen.Login, Screen.Register ->
                write("Входим…", {
                    signIn(page == Screen.Register, data)
                }) { go(Screen.Feed) }
            Screen.Apply ->
                write("Отправляем заявку…", {
                    api.change(token, "posts/${selected.value}/claims", data)
                }) {
                    back()
                    notice.value = "Заявка отправлена"
                }
            else ->
                write("Сохраняем объявление…", {
                    val id = if (page == Screen.Edit) selected.value else null
                    val saved = api.save(token, id, data)
                    selected.value = saved.id
                    detail.value = saved
                    if (id == null) detailClaims.value = emptyList()
                }) {
                    history.removeAt(history.lastIndex)
                    if (page == Screen.Create) {
                        mineStatus.value = "ACTIVE"
                        history.add(Screen.Detail)
                    }
                    prepare()
                    notice.value = if (page == Screen.Create) "Объявление опубликовано" else "Изменения сохранены"
                }
        }
    }

    fun perform() {
        val request = confirm.value ?: return
        confirm.value = null
        write("${request.label}…", {
            if (request.path == "auth/logout") loginStore?.clear()
            api.change(token, request.path)
        }) {
            if (request.path == "auth/logout") reset() else refresh()
            notice.value = request.success
        }
    }
}
