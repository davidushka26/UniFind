package ru.unifind

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal enum class Tone(
    val icon: ImageVector,
    val color: Color,
) {
    Waiting(Icons.Rounded.Schedule, Purple),
    Accepted(Icons.Rounded.CheckCircle, Mint),
    Returned(Icons.Rounded.TaskAlt, Mint),
    Received(Icons.Rounded.SouthWest, Mint),
    Given(Icons.Rounded.NorthEast, Purple),
    Cancelled(Icons.AutoMirrored.Rounded.Undo, Color(0xFF99510D)),
    Declined(Icons.Rounded.Cancel, Red),
    Closed(Icons.Rounded.Lock, Sub),
}

internal data class Status(
    val title: String,
    val tone: Tone,
    val explanation: String = "",
)

internal val ReturnDirection.tone get() = if (this == ReturnDirection.Received) Tone.Received else Tone.Given
internal val ReturnDirection.label get() = if (this == ReturnDirection.Received) "Вам вернули" else "Вы вернули владельцу"

internal fun Post.returnStatus(isAuthor: Boolean): Status {
    val direction = direction(isAuthor)
    val actor = if (isAuthor) "Вы подтвердили возврат" else "Автор подтвердил возврат"
    return Status(
        if (direction == ReturnDirection.Received) "Вам вернули вещь" else "Вы вернули вещь владельцу",
        direction.tone,
        "$actor · ${shortDate(returnDate())}" + if (direction == ReturnDirection.Given) "\n+1 балл к вашему рейтингу" else "",
    )
}

internal fun postStatus(
    status: String,
    owner: Boolean,
): Status? =
    when (status) {
        "CLOSED" ->
            Status(
                if (owner) "Вы закрыли объявление" else "Автор закрыл объявление",
                Tone.Closed,
                "Возврат вещи не подтверждён.",
            )
        "RETURNED" ->
            Status(
                if (owner) "Вы подтвердили возврат" else "Автор подтвердил возврат",
                Tone.Returned,
                "Вещь вернулась к владельцу.",
            )
        else -> null
    }

internal fun claimStatus(
    c: Claim,
    incoming: Boolean,
    postStatus: String?,
): Status =
    when (c.status) {
        "PENDING" ->
            // В ClaimService только отмена принятия возвращает изменённую заявку в PENDING.
            if (c.updatedAt != c.createdAt) {
                Status(
                    if (incoming) "Вы отменили принятие" else "Автор отменил принятие",
                    Tone.Cancelled,
                    "Заявка снова на рассмотрении.",
                )
            } else {
                Status(if (incoming) "Ждёт вашего решения" else "На рассмотрении у автора", Tone.Waiting)
            }
        "ACCEPTED" ->
            Status(
                if (incoming) "Вы приняли заявку" else "Автор принял вашу заявку",
                Tone.Accepted,
                "Договоритесь о передаче вещи.",
            )
        "REJECTED" -> Status(if (incoming) "Вы отклонили заявку" else "Автор отклонил вашу заявку", Tone.Declined)
        "WITHDRAWN" -> Status(if (incoming) "Отправитель отозвал заявку" else "Вы отозвали заявку", Tone.Cancelled)
        "COMPLETED" -> Status(if (incoming) "Вы подтвердили возврат" else "Автор подтвердил возврат", Tone.Returned)
        "CLOSED" ->
            Status(
                "Заявка закрыта автоматически",
                Tone.Closed,
                when (postStatus) {
                    "RETURNED" -> "Вещь вернули по другой заявке."
                    "CLOSED" -> if (incoming) "Вы закрыли объявление без возврата." else "Автор закрыл объявление без возврата."
                    else -> ""
                },
            )
        else -> Status("Статус заявки неизвестен", Tone.Closed)
    }

@Composable
internal fun StatusLabel(
    status: Status,
    compact: Boolean = false,
) {
    val color = status.tone.color
    val modifier = if (compact) Modifier else Modifier.fillMaxWidth().background(color.copy(.08f), RoundedCornerShape(14.dp)).padding(12.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(status.tone.icon, null, Modifier.size(if (compact) 16.dp else 21.dp), tint = color)
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(status.title, fontWeight = FontWeight.SemiBold, color = color, fontSize = if (compact) 13.sp else 15.sp, lineHeight = 19.sp)
            if (!compact && status.explanation.isNotEmpty()) {
                Text(status.explanation, color = Ink, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
}

internal fun points(value: Long): String {
    val unit =
        when {
            value % 100 in 11L..14L -> "баллов"
            value % 10 == 1L -> "балл"
            value % 10 in 2L..4L -> "балла"
            else -> "баллов"
        }
    return "$value $unit"
}

@Composable
internal fun Partner(
    partner: ReturnPartner,
    direction: ReturnDirection,
    compact: Boolean = false,
) {
    val color = direction.tone.color
    val modifier = if (compact) Modifier else Modifier.background(Ice, RoundedCornerShape(15.dp)).padding(12.dp)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!compact) {
            Box(Modifier.size(38.dp).background(color.copy(.10f), RoundedCornerShape(13.dp)), Alignment.Center) {
                Icon(Icons.Rounded.PersonOutline, null, tint = color)
            }
        }
        Column(Modifier.weight(1f)) {
            if (!compact) Hint(if (direction == ReturnDirection.Received) "Кто вернул вещь" else "Кому вы вернули вещь")
            Text(
                partner.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 14.sp else 16.sp,
                lineHeight = 20.sp,
                maxLines = if (compact) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            Modifier.background(Color(0xFFFFF1CF), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(Icons.Rounded.Star, "Рейтинг", Modifier.size(16.dp), tint = Color(0xFFC17A00))
            Text(partner.rating.toString(), fontWeight = FontWeight.Bold, color = Color(0xFF774A00), fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}
