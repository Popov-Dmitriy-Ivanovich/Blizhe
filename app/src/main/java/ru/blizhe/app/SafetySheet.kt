package ru.blizhe.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SafetySheet(sheet: Sheet, vm: AppViewModel) {
    Box(Modifier.fillMaxSize().background(Color(0x474A1830)).clickable { vm.closeSheet() }) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Color.White)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (sheet) {
                is Sheet.Menu -> {
                    Text(sheet.name, color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    GhostButton("Пожаловаться", vm::showReport)
                    PinkButton("Заблокировать", Modifier.fillMaxWidth(), onClick = vm::askBlock)
                    GhostButton("Отмена", vm::closeSheet)
                }
                is Sheet.Report -> {
                    var comment by remember { mutableStateOf("") }
                    Text("Жалоба", color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("spam" to "Спам", "insult" to "Оскорбления", "fake" to "Фейк", "other" to "Другое").forEach { (id, label) ->
                            val on = sheet.reason == id
                            Text(
                                label,
                                color = if (on) Color.White else Pink.ink,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (on) Pink.accent else Color.White)
                                    .border(1.5.dp, if (on) Pink.accent else Pink.line, RoundedCornerShape(20.dp))
                                    .clickable { vm.selectReason(id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it.take(500) },
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        placeholder = { Text("Что случилось", color = Pink.placeholder) },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pink.accent, unfocusedBorderColor = Pink.line, cursorColor = Pink.accent),
                    )
                    PinkButton("Отправить", Modifier.fillMaxWidth()) { vm.sendReport(comment) }
                    GhostButton("Отмена", vm::closeSheet)
                }
                is Sheet.ConfirmBlock -> {
                    Text("Заблокировать?", color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Text("${sheet.name} пропадёт из ленты и чатов. Диалог можно вернуть позже.", color = Pink.muted, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    PinkButton("Заблокировать", Modifier.fillMaxWidth(), onClick = vm::confirmBlock)
                    GhostButton("Отмена", vm::closeSheet)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
