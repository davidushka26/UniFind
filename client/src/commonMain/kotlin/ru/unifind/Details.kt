package ru.unifind

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClaimPanel(
    m: ClientModel,
    c: Claim,
    incoming: Boolean,
    accepted: Boolean = false,
    fromList: Boolean = false,
) {
    fun ask(
        path: String,
        question: String,
        body: String,
        label: String,
        success: String,
    ) {
        m.confirm.value = Confirm(question, body, label, "claims/${c.id}/$path", success)
    }
    Panel {
        val post = if (fromList) m.claimPosts.value[c.postId] else m.detail.value
        if (fromList) Heading(post?.title.orEmpty())
        if (c.status == "COMPLETED" && post?.status == "RETURNED") {
            if (fromList) {
                StatusLabel(post.returnStatus(incoming))
                post.partner?.let { Partner(it, post.direction(incoming)) }
            } else {
                StatusLabel(Status("Возврат по этой заявке", Tone.Returned), compact = true)
            }
        } else {
            StatusLabel(claimStatus(c, incoming, post?.status))
        }
        Text(c.evidence)
        c.meetingCampus?.let { campus ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, Modifier.size(19.dp), tint = Purple)
                Text("Корпус для передачи · $campus", fontWeight = FontWeight.Medium)
            }
        }
        Hint("Контакт для связи")
        androidx.compose.foundation.text.selection
            .SelectionContainer { Text(c.contact, fontWeight = FontWeight.SemiBold) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (fromList) TextButton({ m.go(Screen.Detail, c.postId) }) { Text("К объявлению") }
            when {
                incoming && c.status == "PENDING" -> {
                    if (!accepted) {
                        Action("Принять") {
                            ask(
                                "accept",
                                "Принять заявку?",
                                "Свяжитесь с отправителем и договоритесь о передаче вещи.",
                                "Принять",
                                "Заявка принята",
                            )
                        }
                    }
                    TextButton({
                        ask(
                            "reject",
                            "Отклонить заявку?",
                            "Вернуть её на рассмотрение не получится.",
                            "Отклонить",
                            "Заявка отклонена",
                        )
                    }) { Text("Отклонить", color = Red) }
                }
                incoming && c.status == "ACCEPTED" -> {
                    Action("Подтвердить возврат", Icons.Rounded.Done) {
                        m.confirm.value =
                            Confirm(
                                "Вещь передана?",
                                "Объявление и все открытые заявки будут завершены. Отменить возврат нельзя.",
                                "Подтвердить возврат",
                                "posts/${c.postId}/return",
                                "Возврат подтверждён",
                            )
                    }
                    TextButton({
                        ask(
                            "cancel-acceptance",
                            "Отменить принятие?",
                            "Заявка снова будет на рассмотрении.",
                            "Отменить принятие",
                            "Вы отменили принятие заявки",
                        )
                    }) { Text("Отменить принятие") }
                }
                !incoming && c.status in listOf("PENDING", "ACCEPTED") ->
                    TextButton({
                        ask(
                            "withdraw",
                            "Отозвать заявку?",
                            "Для повторного обращения нужно будет создать новую заявку.",
                            "Отозвать",
                            "Вы отозвали заявку",
                        )
                    }, enabled = !m.loading.value) { Text("Отозвать", color = if (m.loading.value) Sub else Red) }
            }
        }
    }
}

@Composable
fun MyClaims(m: ClientModel) {
    val claims = m.claims.value
    if (claims.isEmpty()) {
        Empty("Заявок пока нет", "Здесь будут ваши отклики на объявления.") {
            Action("К объявлениям") { m.go(Screen.Feed) }
        }
    }
    val campus = remember { mutableStateOf("") }
    if (claims.any { it.meetingCampus != null }) {
        CampusFilter(campus.value) { campus.value = it }
    }
    val visible = claims.filter { campus.value.isEmpty() || it.meetingCampus == campus.value }
    if (claims.isNotEmpty() && visible.isEmpty()) {
        Empty("Заявок в этом корпусе нет", "Выберите другой корпус или сбросьте фильтр.") {
            TextButton({ campus.value = "" }) { Text("Все корпуса") }
        }
    }
    visible.forEach { ClaimPanel(m, it, false, fromList = true) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Details(m: ClientModel) {
    val post = m.detail.value ?: return
    val claims = m.detailClaims.value
    val preview = m.screen == Screen.Detail && m.loading.value && m.refreshState.value != RefreshState.Updating
    val active = post.status == "ACTIVE"
    val accepted = claims.any { it.status == "ACCEPTED" }
    Panel {
        Artwork(post, Modifier.fillMaxWidth().height(146.dp).clip(curve))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kind(post)
            BadgeText(categories.getValue(post.category))
        }
        Text(post.title, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 29.sp)
        if (post.status == "RETURNED" && (post.partner != null || m.owner || claims.any { it.status == "COMPLETED" })) {
            StatusLabel(post.returnStatus(m.owner))
            post.partner?.let { Partner(it, post.direction(m.owner)) }
        } else {
            postStatus(post.status, m.owner)?.let { StatusLabel(it) }
        }
        Text(post.description)
        HorizontalDivider(color = Edge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Place, null, tint = Purple)
            Text("${post.campus} · ${post.location}")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.DateRange, null, tint = Purple)
            val event = if (post.type == "LOST") "Потеряли" else "Нашли"
            Text("$event · ${shortDate(post.eventDate)}")
        }
        if (preview) return@Panel
        if (active && m.owner) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Action("Редактировать", Icons.Rounded.Edit) { m.go(Screen.Edit) }
                TextButton({
                    m.confirm.value =
                        Confirm(
                            "Закрыть объявление?",
                            "Оно исчезнет из ленты, открытые заявки закроются. Возврат не будет подтверждён.",
                            "Закрыть",
                            "posts/${post.id}/close",
                            "Вы закрыли объявление без подтверждения возврата",
                        )
                }) { Text("Закрыть объявление", color = Red) }
            }
        } else if (active && claims.none { it.status in listOf("PENDING", "ACCEPTED") }) {
            Action("Оставить заявку", Icons.Rounded.MailOutline) { m.go(Screen.Apply) }
        }
    }
    if (preview) return
    if (m.owner || claims.isNotEmpty()) Heading(if (m.owner) "Входящие заявки" else "Ваши заявки")
    if (m.owner && claims.isEmpty()) Hint("На это объявление ещё не откликнулись.")
    claims.sortedByDescending { it.status == "ACCEPTED" }.forEach { ClaimPanel(m, it, m.owner, accepted) }
}
