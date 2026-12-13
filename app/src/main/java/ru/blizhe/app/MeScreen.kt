package ru.blizhe.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MeScreen(vm: AppViewModel) {
    val person = vm.me ?: return
    var name by remember(person.userId, person.name) { mutableStateOf(person.name) }
    var age by remember(person.userId, person.age) { mutableStateOf(person.age.toString()) }
    var bio by remember(person.userId, person.bio) { mutableStateOf(person.bio) }
    val focus = remember { FocusRequester() }
    var picking by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val source = android.graphics.BitmapFactory.decodeStream(stream) ?: return@use null
            val side = minOf(source.width, source.height)
            val cropped = android.graphics.Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val scaled = android.graphics.Bitmap.createScaledBitmap(cropped, 512, 512, true)
            java.io.ByteArrayOutputStream().also { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
        }
        if (bytes != null) {
            vm.uploadPhoto(bytes)
            picking = false
        } else {
            vm.notify("Не удалось прочитать фото")
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Box(Modifier.padding(top = 84.dp).fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Pink.lineStrong, RoundedCornerShape(22.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 92.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PinkField(name, { name = it }, "Имя", Modifier.focusRequester(focus))
                PinkField(age, { age = it.filter(Char::isDigit).take(2) }, "Возраст", Modifier.width(140.dp), keyboard = KeyboardType.Number)
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(300) },
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    placeholder = { Text("Коротко о себе", color = Pink.placeholder, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pink.accent,
                        unfocusedBorderColor = Pink.line,
                        cursorColor = Pink.accent,
                        focusedTextColor = Pink.ink,
                        unfocusedTextColor = Pink.ink,
                    ),
                )
                PinkButton("Save", Modifier.width(210.dp)) { vm.saveMe(name, age.toIntOrNull() ?: 0, bio) }
            }
            UserAvatar(
                person,
                156.dp,
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-78).dp)
                    .border(6.dp, Color.White, CircleShape)
                    .clickable { picking = true },
            )
            IconButton(
                onClick = { focus.requestFocus() },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(36.dp).border(1.5.dp, Pink.line, RoundedCornerShape(12.dp)),
            ) {
                Icon(Icons.Outlined.Edit, "Редактировать имя", tint = Pink.accent)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            Text("Заблокированные", color = Pink.muted, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = vm::openBlocked).padding(8.dp))
            Text("Выйти", color = Pink.muted, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = vm::logout).padding(8.dp))
        }
    }
    if (picking) {
        AvatarPicker(
            onPhoto = { gallery.launch("image/*") },
            onPreset = { id ->
                vm.setAvatarPreset(id)
                picking = false
            },
            onClose = { picking = false },
        )
    }
}

@Composable
private fun AvatarPicker(onPhoto: () -> Unit, onPreset: (String) -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x474A1830)).clickable(onClick = onClose)) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Color.White)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Аватар", color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            PinkButton("Загрузить фото", Modifier.fillMaxWidth(), onClick = onPhoto)
            Text("Женские", color = Pink.muted, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AvatarCatalog.female.forEach { preset ->
                    DrawnAvatar(preset.look, 64.dp, Modifier.clickable { onPreset(preset.id) })
                }
            }
            Text("Мужские", color = Pink.muted, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AvatarCatalog.male.forEach { preset ->
                    DrawnAvatar(preset.look, 64.dp, Modifier.clickable { onPreset(preset.id) })
                }
            }
            GhostButton("Отмена", onClose)
        }
    }
}
