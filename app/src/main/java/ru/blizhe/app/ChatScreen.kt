package ru.blizhe.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ChatScreen(vm: AppViewModel) {
    val person = vm.profile
    val scroll = rememberScrollState()
    // Прокручиваем вниз только при появлении нового сообщения (последнее id меняется),
    // а не при подгрузке старых сообщений в начало списка.
    LaunchedEffect(vm.messages.lastOrNull()?.id) { scroll.scrollTo(scroll.maxValue) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 6.dp)) {
        if (person != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(person, 42.dp)
                Spacer(Modifier.width(10.dp))
                Text(person.name, color = Pink.accent, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                BanButton { vm.openSafety(person.userId, person.name) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(1.5.dp, Pink.lineStrong, RoundedCornerShape(22.dp)),
        ) {
            Globe(Modifier.align(Alignment.Center).fillMaxWidth(0.72f).alpha(0.28f))
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)) {
                if (vm.msgCursor != null) {
                    PinkButton(
                        if (vm.busy) "Загружаем..." else "Старые сообщения",
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        enabled = !vm.busy,
                        onClick = vm::loadOlderMessages,
                    )
                }
                if (vm.messages.isEmpty()) {
                    Text("Напишите первое сообщение", color = Pink.muted, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                vm.messages.forEachIndexed { index, message ->
                    val mine = message.senderId == vm.me?.userId
                    val previous = vm.messages.getOrNull(index - 1)
                    if (previous == null || !sameDay(previous.sentAt, message.sentAt)) {
                        Text(
                            formatDay(message.sentAt),
                            color = Pink.muted,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                    ) {
                        Column(
                            Modifier
                                .widthIn(max = 280.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (mine) Pink.accent else Color.White)
                                .border(
                                    if (mine) 0.dp else 1.5.dp,
                                    Pink.line,
                                    RoundedCornerShape(18.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                message.text,
                                color = if (mine) Color.White else Pink.ink,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                message.time,
                                color = if (mine) Color.White.copy(alpha = 0.85f) else Pink.muted,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Composer(vm: AppViewModel) {
    var text by remember { mutableStateOf("") }
    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        PinkField(text, { text = it }, "Сообщение", Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = {
                val value = text
                text = ""
                vm.send(value)
            },
            modifier = Modifier.size(48.dp).border(1.5.dp, Pink.line, RoundedCornerShape(14.dp)),
        ) {
            Icon(Icons.AutoMirrored.Outlined.Send, "Отправить", tint = Pink.accent)
        }
    }
}

private fun sameDay(first: Long, second: Long): Boolean {
    return localDate(first) == localDate(second)
}

private fun formatDay(sentAt: Long): String {
    val date = localDate(sentAt)
    val pattern = if (date.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy"
    return date.format(DateTimeFormatter.ofPattern(pattern, Locale("ru")))
}

private fun localDate(sentAt: Long): LocalDate {
    return Instant.ofEpochMilli(sentAt).atZone(ZoneId.systemDefault()).toLocalDate()
}
