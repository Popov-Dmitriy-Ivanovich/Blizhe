package ru.blizhe.app

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ProfileScreen(vm: AppViewModel) {
    val person = vm.profile ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Box(Modifier.padding(top = 84.dp).fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Pink.lineStrong, RoundedCornerShape(22.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 92.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(person.name, color = Pink.accent, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    person.bio.ifBlank { "Пока ничего не написал" },
                    color = Pink.bio,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp).heightIn(max = 150.dp),
                )
                Spacer(Modifier.height(16.dp))
                PinkButton("Chat!", Modifier.width(210.dp), onClick = vm::startChat)
            }
            UserAvatar(
                person,
                156.dp,
                Modifier.align(Alignment.TopCenter).offset(y = (-78).dp).border(6.dp, Color.White, CircleShape),
            )
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                BanButton { vm.openSafety(person.userId, person.name) }
            }
        }
    }
}
