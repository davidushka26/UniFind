package ru.unifind

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
fun BadgeText(
    label: String,
    color: Color = Purple,
) {
    Text(
        label,
        Modifier
            .background(White, RoundedCornerShape(10.dp))
            .background(color.copy(.08f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
fun Kind(post: Post) {
    when {
        post.type == "LOST" -> BadgeText("Потеряли", Color(0xFFAB4623))
        else -> BadgeText("Нашли", Mint)
    }
}

fun shortDate(value: String): String {
    val months = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    return "${value.takeLast(2).toInt()} ${months[value.substring(5,7).toInt() - 1]} ${value.take(4)}"
}

@Composable
fun Place(post: Post) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Rounded.Place, null, Modifier.size(16.dp), tint = Sub)
        Text(post.campus, Modifier.weight(1f), fontSize = 13.sp, color = Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(shortDate(post.eventDate), fontSize = 13.sp, color = Sub)
    }
}

@Composable
private fun ReturnHeader(
    direction: ReturnDirection,
    count: Int,
) {
    val tone = direction.tone
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.size(34.dp).background(tone.color.copy(.10f), RoundedCornerShape(11.dp)), Alignment.Center) {
            Icon(tone.icon, null, Modifier.size(20.dp), tint = tone.color)
        }
        Text(direction.label, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        BadgeText(count.toString(), tone.color)
    }
}

@Composable
private fun Item(
    m: ClientModel,
    p: Post,
    small: Boolean,
    direction: ReturnDirection? = null,
) {
    val author = p.authorId == m.user?.id
    val badge: @Composable () -> Unit = {
        if (direction == null) Kind(p) else BadgeText(if (author) "Ваше объявление" else "Ваша заявка", direction.tone.color)
    }
    val info: @Composable () -> Unit = {
        if (direction == null) {
            Place(p)
            postStatus(p.status, author)?.let { StatusLabel(it, compact = true) }
        } else {
            p.partner?.let { Partner(it, direction, compact = true) }
            StatusLabel(Status("Возврат · ${shortDate(p.returnDate())}", direction.tone), compact = true)
        }
    }
    val modifier =
        Modifier
            .fillMaxWidth()
            .clip(curve)
            .background(White)
            .border(1.dp, Edge, curve)
            .clickable { m.go(Screen.Detail, p.id) }
    if (small) {
        Row(
            modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Artwork(p, Modifier.size(82.dp).clip(RoundedCornerShape(15.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                badge()
                Text(p.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                info()
            }
        }
    } else {
        Column(modifier) {
            Box {
                Artwork(p, Modifier.fillMaxWidth().height(132.dp))
                Box(Modifier.padding(12.dp)) { badge() }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(p.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
                info()
            }
        }
    }
}

@Composable
private fun Search(m: ClientModel) {
    val focus = LocalFocusManager.current
    val error =
        m.query.value
            .trim()
            .length > 120

    fun search() {
        if (error) return
        focus.clearFocus()
        m.filters["q"] = m.query.value.trim()
        m.refresh()
    }
    OutlinedTextField(
        m.query.value,
        { m.query.value = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        placeholder = { Text("Найти вещь") },
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = White,
                focusedContainerColor = White,
                unfocusedBorderColor = Edge,
            ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
        leadingIcon = { IconButton({ search() }) { Icon(Icons.Rounded.Search, "Искать", tint = Purple) } },
        trailingIcon =
            if (m.query.value.isBlank()) {
                null
            } else {
                {
                    IconButton({
                        m.query.value = ""
                        search()
                    }) { Icon(Icons.Rounded.Close, "Очистить поиск") }
                }
            },
    )
    if (error) Text("Запрос должен быть до 120 символов", color = Red)
}

@Composable
private fun Controls(
    m: ClientModel,
    narrow: Boolean,
) {
    val dropdown = AndroidLayout.current || narrow
    if (m.screen == Screen.Mine) {
        HistoryFilter(m, dropdown)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (narrow) {
            Box {
                Winter(Modifier.fillMaxWidth().height(106.dp))
                Box(Modifier.padding(14.dp).background(White.copy(.92f), RoundedCornerShape(12.dp)).padding(8.dp)) { Brand() }
            }
            Search(m)
        } else {
            Box(contentAlignment = Alignment.CenterStart) {
                Winter(Modifier.fillMaxWidth().height(168.dp))
                Column(Modifier.fillMaxWidth(.56f).padding(start = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Бюро находок", fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
                    Search(m)
                }
            }
        }
        FeedFilters(m, dropdown)
    }
}

@Composable
fun Empty(
    title: String,
    hint: String,
    extra: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.ManageSearch, null, Modifier.size(48.dp), Purple)
        Heading(title)
        Hint(hint)
        extra()
    }
}

internal expect fun Modifier.feedWheel(state: LazyGridState): Modifier

@Composable
fun Feed(
    m: ClientModel,
    gridState: LazyGridState = rememberLazyGridState(),
    showLoading: Boolean = false,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = maxWidth < 540.dp
        val list = m.posts.value
        val returns = m.screen == Screen.Mine && m.mineStatus.value == "RETURNED"
        val userId = m.user?.id
        val groups =
            remember(list, returns, userId) {
                if (returns) list.groupBy { it.direction(it.authorId == userId) } else emptyMap()
            }
        LazyVerticalGrid(
            GridCells.Adaptive(245.dp),
            modifier = Modifier.feedWheel(gridState),
            state = gridState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            contentPadding =
                PaddingValues(
                    bottom =
                        when {
                            AndroidLayout.current -> createButtonClearance
                            Compact.current -> 26.dp
                            else -> 8.dp
                        },
                ),
            overscrollEffect = if (Compact.current) rememberOverscrollEffect() else null,
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Controls(m, small) }
            if (m.loading.value && !m.hasResults.value) {
                if (showLoading) item(span = { GridItemSpan(maxLineSpan) }) { LoadingCards(small) }
            } else if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (returns) {
                        Empty("Возвратов пока нет", "Здесь появятся вещи, которые вернули вам или которые вы передали владельцам.")
                    } else if (m.screen == Screen.Feed && m.filters.values.any { it.isNotBlank() }) {
                        Empty("Ничего не найдено", "Попробуйте другие условия поиска.") {
                            TextButton({
                                m.query.value = ""
                                m.filters.clear()
                                m.refresh()
                            }) { Text("Сбросить поиск и фильтры") }
                        }
                    } else {
                        Empty("Объявлений пока нет", "Здесь появятся объявления из этой категории.") {
                            if (!AndroidLayout.current) Action("Разместить объявление", Icons.Rounded.Add) { m.go(Screen.Create) }
                        }
                    }
                }
            } else if (returns) {
                ReturnDirection.entries.forEach { direction ->
                    val group = groups[direction] ?: return@forEach
                    item(key = direction.name, span = { GridItemSpan(maxLineSpan) }) { ReturnHeader(direction, group.size) }
                    items(group, key = { it.id }) { Item(m, it, small, direction) }
                }
            } else {
                items(list, key = { it.id }) { Item(m, it, small) }
            }
        }
    }
}
