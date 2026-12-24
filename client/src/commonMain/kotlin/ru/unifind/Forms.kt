package ru.unifind

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*

@Composable
fun Input(
    m: ClientModel,
    key: String,
    label: String,
    lines: Int = 1,
) {
    val password = key == "password"
    val visible = remember { mutableStateOf(false) }
    val error = m.errors[key]
    OutlinedTextField(
        m.fields[key].orEmpty(),
        { value ->
            m.fields[key] = value
            if (m.errors.containsKey(key)) m.errors[key] = validate(key, value).orEmpty()
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        shape = RoundedCornerShape(13.dp),
        minLines = lines,
        singleLine = lines == 1,
        isError = !error.isNullOrEmpty(),
        supportingText =
            if (error.isNullOrEmpty()) {
                null
            } else {
                { Text(error) }
            },
        visualTransformation = if (password && !visible.value) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType =
                    when (key) {
                        "email" -> KeyboardType.Email
                        "password" -> KeyboardType.Password
                        else -> KeyboardType.Text
                    },
            ),
        trailingIcon =
            if (!password) {
                null
            } else {
                {
                    IconButton({ visible.value = !visible.value }) {
                        Icon(
                            if (visible.value) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            if (visible.value) "Скрыть пароль" else "Показать пароль",
                        )
                    }
                }
            },
    )
}

@Composable
fun Submit(
    m: ClientModel,
    label: String,
) {
    val focus = LocalFocusManager.current
    Message(m)
    Action(label, modifier = Modifier.fillMaxWidth()) {
        focus.clearFocus()
        m.submit()
    }
}

@Composable
fun Auth(m: ClientModel) {
    val login = m.screen == Screen.Login
    val compact = Compact.current
    Box(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (compact) 16.dp else 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .widthIn(max = 1000.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(White)
                .border(1.dp, Edge, RoundedCornerShape(28.dp))
                .padding(if (compact) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Box(Modifier.weight(1f).height(if (login) 540.dp else 615.dp)) {
                    Winter(Modifier.fillMaxSize())
                    Column(Modifier.padding(34.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        Brand()
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Бюро находок\nуниверситета",
                            fontSize = 35.sp,
                            lineHeight = 41.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp,
                        )
                        Text("Ищите потерянные вещи и помогайте\nим вернуться к владельцам.", lineHeight = 23.sp)
                    }
                }
            }
            Column(
                Modifier.weight(1f).padding(if (compact) 20.dp else 34.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (compact) {
                    Brand()
                    Winter(Modifier.fillMaxWidth().height(116.dp))
                }
                Text(
                    if (login) "С возвращением!" else "Регистрация",
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    lineHeight = 31.sp,
                    letterSpacing = (-.6).sp,
                )
                Hint(if (login) "Войдите в бюро находок UniFind" else "Создайте аккаунт в UniFind")
                if (login && m.canRetryLogin.value) {
                    TextButton(m::restoreLogin) { Text("Повторить автоматический вход") }
                }
                if (!login) Input(m, "name", "Ваше имя")
                Input(m, "email", "Электронная почта")
                Input(m, "password", if (login) "Пароль" else "Пароль от 10 символов")
                Submit(m, if (login) "Войти" else "Создать аккаунт")
                TextButton(onClick = { if (login) m.go(Screen.Register) else m.back() }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (login) "Зарегистрироваться" else "Уже есть аккаунт? Войти")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(
    options: Map<String, String>,
    value: String,
    change: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        options.forEach { (key, label) ->
            val selected = value == key
            FilterChip(
                selected,
                { change(key) },
                { Text(label, fontWeight = FontWeight.Medium) },
                shape = RoundedCornerShape(12.dp),
                colors =
                    FilterChipDefaults.filterChipColors(
                        containerColor = White,
                        selectedContainerColor = Purple,
                        selectedLabelColor = White,
                        labelColor = Sub,
                    ),
                border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = Edge),
            )
        }
    }
}

@Composable
fun Editor(m: ClientModel) {
    Panel {
        if (m.screen == Screen.Apply) {
            Heading(m.detail.value!!.title)
            Hint("Текст заявки и контакт увидите только вы и автор объявления.")
            Input(m, "evidence", if (m.detail.value!!.type == "FOUND") "Отличительные признаки" else "Что вы нашли", 4)
            CampusField(m, meeting = true)
            Input(m, "contact", "Как с вами связаться")
            Submit(m, "Отправить заявку")
        } else {
            if (m.screen == Screen.Create) {
                Heading("Что случилось?")
                Choices(mapOf("LOST" to "Я потерял", "FOUND" to "Я нашёл"), m.fields.getValue("type")) { m.fields["type"] = it }
            } else {
                Kind(m.detail.value!!)
            }
            Input(m, "title", "Название вещи")
            Hint("Категория")
            Choices(categories, m.fields.getValue("category")) { m.fields["category"] = it }
            Input(m, "description", "Описание от 10 символов", 3)
            if (m.fields["type"] == "FOUND") Hint("Оставьте одну примету в секрете, чтобы проверить владельца.")
            CampusField(m)
            Input(m, "location", "Место, например аудитория 204")
            Input(m, "eventDate", "Дата события (ГГГГ-ММ-ДД)")
            Submit(m, if (m.screen == Screen.Create) "Опубликовать" else "Сохранить изменения")
        }
    }
}

@Composable
fun Profile(m: ClientModel) {
    Panel {
        Winter(Modifier.fillMaxWidth().height(154.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(m)
            Column {
                Heading(m.user!!.name)
                Hint(m.user!!.email)
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Lilac, RoundedCornerShape(16.dp)).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(46.dp).background(White, RoundedCornerShape(15.dp)), Alignment.Center) {
                Icon(Icons.Rounded.Star, null, Modifier.size(30.dp), tint = Color(0xFFED9F12))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Ваш рейтинг", color = Purple, fontWeight = FontWeight.SemiBold)
                Heading(m.user?.rating?.let(::points) ?: if (m.loading.value) "Загрузка…" else "Нет данных")
                Hint("+1 балл за каждую вещь, которую вы вернули владельцу.")
            }
        }
        HorizontalDivider(color = Edge)
        Action("Выйти из аккаунта", Icons.AutoMirrored.Rounded.Logout, color = Red) {
            m.confirm.value =
                Confirm(
                    "Выйти из аккаунта?",
                    "Для повторного входа понадобятся почта и пароль.",
                    "Выйти",
                    "auth/logout",
                    "Вы вышли из аккаунта",
                )
        }
    }
}
