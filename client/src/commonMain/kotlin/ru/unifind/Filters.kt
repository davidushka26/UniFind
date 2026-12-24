package ru.unifind

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val types = mapOf("" to "Все", "LOST" to "Потеряли", "FOUND" to "Нашли")
private val history = mapOf("ACTIVE" to "Активные", "RETURNED" to "Возвраты", "CLOSED" to "Закрыты без возврата")
private val filterShape = RoundedCornerShape(15.dp)

@Composable
private fun Selector(
    text: String,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    highlight: Boolean = false,
    invalid: Boolean = false,
    click: () -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(180))
    val color by animateColorAsState(if (expanded || highlight) Purple else Ink)
    Row(
        modifier
            .clip(filterShape)
            .background(if (expanded || highlight) Lilac else White)
            .border(
                1.dp,
                if (invalid) {
                    Red
                } else if (expanded) {
                    Purple
                } else {
                    Edge
                },
                filterShape,
            ).clickable(onClick = click)
            .heightIn(min = 48.dp)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = Purple)
        Text(text, Modifier.weight(1f), color = color, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp).rotate(rotation), tint = color)
    }
}

@Composable
private fun Options(
    labels: Map<String, String>,
    value: String,
    modifier: Modifier = Modifier,
    icon: (String) -> ImageVector? = { null },
    invalid: Boolean = false,
    placeholder: String = "",
    choose: (String) -> Unit,
) {
    val expanded = remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BoxWithConstraints(modifier) {
        Selector(labels[value] ?: value.ifBlank { placeholder }, expanded.value, Modifier.fillMaxWidth(), icon(value), invalid = invalid) {
            focus.clearFocus()
            expanded.value = true
        }
        DropdownMenu(
            expanded.value,
            { expanded.value = false },
            modifier = Modifier.width(maxWidth),
            offset = DpOffset(0.dp, 5.dp),
            shape = filterShape,
            containerColor = White,
            shadowElevation = 6.dp,
        ) {
            labels.forEach { (key, label) ->
                val selected = key == value
                val color = if (selected) Purple else Ink
                val mark = icon(key)
                DropdownMenuItem(
                    text = { Text(label, color = color, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                    leadingIcon = mark?.let { { Icon(it, null, tint = color) } },
                    trailingIcon =
                        if (selected) {
                            { Icon(Icons.Rounded.Check, null, tint = Purple) }
                        } else {
                            null
                        },
                    modifier = if (selected) Modifier.background(Lilac) else Modifier,
                    onClick = {
                        expanded.value = false
                        if (!selected) choose(key)
                    },
                )
            }
        }
    }
}

@Composable
internal fun CampusField(
    m: ClientModel,
    meeting: Boolean = false,
) {
    val key = if (meeting) "meetingCampus" else "campus"
    val error = m.errors[key]
    val choices = if (meeting) mapOf("" to "Не указывать") + campusChoices else campusChoices
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Hint(if (meeting) "Корпус для передачи" else "Корпус")
        Options(
            choices,
            m.fields[key].orEmpty(),
            Modifier.fillMaxWidth(),
            icon = { Icons.Rounded.LocationOn },
            invalid = !error.isNullOrEmpty(),
            placeholder = "Выберите корпус",
        ) {
            if (it.isEmpty()) m.fields.remove(key) else m.fields[key] = it
            m.errors.remove(key)
        }
        if (!error.isNullOrEmpty()) Text(error, color = Red, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun CampusFilter(
    value: String,
    choose: (String) -> Unit,
) {
    Options(
        mapOf("" to "Все корпуса") + campusChoices,
        value,
        Modifier.fillMaxWidth(),
        icon = { Icons.Rounded.LocationOn },
        choose = choose,
    )
}

@Composable
internal fun HistoryFilter(
    m: ClientModel,
    dropdown: Boolean,
) {
    val status = m.mineStatus.value
    val change: (String) -> Unit = {
        m.mineStatus.value = it
        m.refresh()
    }
    if (dropdown) {
        Options(history, status, Modifier.fillMaxWidth(), icon = {
            postStatus(it, true)?.tone?.icon ?: Icons.Rounded.Campaign
        }, choose = change)
    } else {
        Choices(history, status, change)
    }
}

@Composable
internal fun FeedFilters(
    m: ClientModel,
    dropdown: Boolean,
) {
    val count = listOf("category", "dateFrom", "campus").count { !m.filters[it].isNullOrBlank() }
    val label = if (count > 0) "Фильтры · $count" else "Фильтры"
    val open = m.showFilters.value
    val type = m.filters["type"].orEmpty()
    val change: (String) -> Unit = {
        m.filters["type"] = it
        m.refresh()
    }
    if (dropdown) {
        val focus = LocalFocusManager.current
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Options(types + ("" to "Все типы"), type, Modifier.weight(1f), choose = change)
            Selector(label, open, Modifier.weight(1f), Icons.Rounded.Tune, count > 0) {
                focus.clearFocus()
                if (open) m.showFilters.value = false else m.openFilters()
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) + fadeOut(),
        ) { FilterPanel(m, true) }
    } else {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Choices(types, type, change)
            TextButton(m::openFilters) {
                Icon(Icons.Rounded.Tune, null)
                Text("  $label")
            }
        }
        if (open) FilterPanel(m, false)
    }
}

@Composable
private fun FilterPanel(
    m: ClientModel,
    dropdown: Boolean,
) {
    val draft = m.draftFilters
    val category = draft["category"].orEmpty()
    val campus = draft["campus"].orEmpty()
    val date = draft["dateFrom"].orEmpty()
    val error = date.takeIf { it.isNotBlank() }?.let { dateError(it.trim()) }
    val focus = LocalFocusManager.current

    fun dismiss() {
        focus.clearFocus()
        m.showFilters.value = false
    }
    val fields: @Composable () -> Unit = {
        if (dropdown) {
            Options(mapOf("" to "Все категории") + categories, category, Modifier.fillMaxWidth(), icon = {
                if (it.isEmpty()) Icons.Rounded.Category else art(it).icon
            }) { draft["category"] = it }
        } else {
            Hint("Категория")
            Choices(mapOf("" to "Все") + categories, category) { draft["category"] = it }
        }
        CampusFilter(campus) { draft["campus"] = it }
        OutlinedTextField(date, { draft["dateFrom"] = it }, Modifier.fillMaxWidth(), label = { Text("Дата (ГГГГ-ММ-ДД)") }, singleLine = true, shape = filterShape)
        if (error != null) Text(error, color = Red)
    }
    val apply: @Composable () -> Unit = {
        Button({
            m.filters.putAll(mapOf("category" to category, "campus" to campus.trim(), "dateFrom" to date.trim(), "dateTo" to date.trim()))
            dismiss()
            m.refresh()
        }, enabled = error == null) { Text("Применить") }
    }
    val reset: @Composable () -> Unit = {
        TextButton({
            m.filters.clear()
            m.query.value = ""
            dismiss()
            m.refresh()
        }) { Text("Сбросить") }
    }
    if (dropdown) {
        Panel {
            fields()
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                reset()
                apply()
            }
        }
    } else {
        AlertDialog(onDismissRequest = ::dismiss, title = { Text("Фильтры") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { fields() }
        }, confirmButton = apply, dismissButton = reset)
    }
}
