package ru.blizhe.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PinkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Pink.accent,
            contentColor = Color.White,
            disabledContainerColor = Pink.accent.copy(alpha = 0.55f),
            disabledContentColor = Color.White,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    ) {
        Text(text, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
    }
}

@Composable
internal fun GhostButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Pink.ink),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Pink.line),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    ) {
        Text(text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
internal fun PinkField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = Pink.placeholder, fontWeight = FontWeight.SemiBold) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(14.dp),
        textStyle = androidx.compose.ui.text.TextStyle(color = Pink.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pink.accent,
            unfocusedBorderColor = Pink.line,
            cursorColor = Pink.accent,
            focusedTextColor = Pink.ink,
            unfocusedTextColor = Pink.ink,
        ),
    )
}

@Composable
internal fun UserAvatar(person: Person, size: Dp, modifier: Modifier = Modifier) {
    if (person.photoUrl == null) {
        DrawnAvatar(person.avatar, size, modifier)
        return
    }
    var image by remember(person.photoUrl) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(person.photoUrl) {
        image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            loadPhoto(person.photoUrl)
        }
    }
    val loaded = image
    if (loaded == null) {
        DrawnAvatar(person.avatar, size, modifier)
    } else {
        androidx.compose.foundation.Image(
            bitmap = loaded,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape),
        )
    }
}

private fun loadPhoto(url: String): androidx.compose.ui.graphics.ImageBitmap? {
    return try {
        val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.inputStream.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
internal fun DrawnAvatar(look: Look, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clip(CircleShape)) {
        val w = this.size.width
        drawRect(Color(look.bg))
        drawOval(Color(look.shirt), topLeft = Offset(w * 0.12f, w * 0.72f), size = Size(w * 0.76f, w * 0.42f))
        if (look.female) {
            drawCircle(Color(look.hair), radius = w * 0.30f, center = Offset(w * 0.5f, w * 0.40f))
            drawCircle(Color(look.skin), radius = w * 0.22f, center = Offset(w * 0.5f, w * 0.50f))
            drawArc(
                Color(look.hair),
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = true,
                topLeft = Offset(w * 0.28f, w * 0.26f),
                size = Size(w * 0.44f, w * 0.30f),
            )
        } else {
            drawCircle(Color(look.hair), radius = w * 0.24f, center = Offset(w * 0.5f, w * 0.40f))
            drawCircle(Color(look.skin), radius = w * 0.21f, center = Offset(w * 0.5f, w * 0.50f))
            drawArc(
                Color(look.hair),
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = true,
                topLeft = Offset(w * 0.30f, w * 0.30f),
                size = Size(w * 0.40f, w * 0.22f),
            )
        }
        drawCircle(Color(0xFF3A2428), radius = w * 0.02f, center = Offset(w * 0.42f, w * 0.50f))
        drawCircle(Color(0xFF3A2428), radius = w * 0.02f, center = Offset(w * 0.58f, w * 0.50f))
        drawArc(
            Color(0xFFC46A78),
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w * 0.42f, w * 0.54f),
            size = Size(w * 0.16f, w * 0.10f),
            style = Stroke(width = w * 0.015f, cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun Globe(modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        val stroke = Stroke(width = r * 0.025f, cap = StrokeCap.Round)
        drawCircle(color = Pink.line, radius = r * 0.98f, center = c, style = stroke)
        drawArc(Pink.line, 210f, 120f, false, Offset(c.x - r * 0.95f, c.y - r * 0.72f), Size(r * 0.9f, r * 1.15f), style = stroke)
        drawArc(Pink.line, 250f, 70f, false, Offset(c.x - r * 0.55f, c.y - r * 0.05f), Size(r * 0.55f, r * 0.95f), style = stroke)
        drawArc(Pink.line, 200f, 140f, false, Offset(c.x - r * 0.15f, c.y - r * 0.78f), Size(r * 1.05f, r * 0.7f), style = stroke)
        drawArc(Pink.line, 20f, 130f, false, Offset(c.x - r * 0.05f, c.y - r * 0.25f), Size(r * 0.85f, r * 1.05f), style = stroke)
        drawArc(Pink.line, 200f, 80f, false, Offset(c.x + r * 0.28f, c.y + r * 0.18f), Size(r * 0.42f, r * 0.32f), style = stroke)
    }
}

@Composable
internal fun BanButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp).border(1.5.dp, Pink.line, CircleShape)) {
        Icon(Icons.Outlined.Block, "Жалоба или блокировка", tint = Pink.accent, modifier = Modifier.size(18.dp))
    }
}
