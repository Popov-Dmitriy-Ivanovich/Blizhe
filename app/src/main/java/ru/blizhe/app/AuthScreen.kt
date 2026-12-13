package ru.blizhe.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AuthScreen(vm: AppViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var askingCode by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Globe(Modifier.fillMaxWidth(0.88f))
        Column(Modifier.fillMaxWidth(0.78f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PinkField(email, { email = it }, "mail", keyboard = KeyboardType.Email)
            PinkField(password, { password = it }, "pass", password = true, keyboard = KeyboardType.Password)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PinkButton("Sign in", Modifier.weight(1f)) { vm.login(email, password) }
                PinkButton("Sign up", Modifier.weight(1f)) {
                    vm.register(email, password)
                    askingCode = true
                }
            }
            Text(
                ApiConfig.baseUrl,
                color = Pink.muted,
                fontSize = 12.sp,
            )
            Text(
                "Демо: demo@mail.ru / 123456",
                color = Pink.muted,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.clickable {
                    email = "demo@mail.ru"
                    password = "123456"
                    vm.login("demo@mail.ru", "123456")
                },
            )
        }
        if (askingCode) {
            CodeDialog(vm, email, password, onCancel = { askingCode = false })
        }
    }
}

@Composable
private fun CodeDialog(vm: AppViewModel, email: String, password: String, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    Box(
        Modifier.fillMaxSize().background(Color(0x474A1830)).clickable { onCancel() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Введите код для проверки", color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, textAlign = TextAlign.Center)
            PinkField(
                code,
                { code = it.filter(Char::isDigit).take(4) },
                "код",
                keyboard = KeyboardType.Number,
            )
            PinkButton("Подтвердить", Modifier.fillMaxWidth(), enabled = !vm.busy) { vm.confirmCode(email, password, code) }
            GhostButton("Отмена", onCancel)
        }
    }
}
