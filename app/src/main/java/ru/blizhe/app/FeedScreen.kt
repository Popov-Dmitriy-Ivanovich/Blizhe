package ru.blizhe.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

internal fun formatKm(value: Double?): String {
    if (value == null) return "—"
    return when {
        value < 0.1 -> String.format(Locale("ru"), "%.2f км", value)
        value < 10.0 -> String.format(Locale("ru"), "%.1f км", value)
        else -> "${value.roundToInt()} км"
    }
}

@Composable
internal fun FeedScreen(vm: AppViewModel) {
    Box(Modifier.fillMaxSize()) {
        Globe(Modifier.align(Alignment.Center).fillMaxWidth(0.72f).alpha(0.28f))
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (vm.feed.isEmpty()) {
                    Text("Рядом пока никого нет", color = Pink.muted, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 32.dp).fillMaxWidth(), textAlign = TextAlign.Center)
                }
                vm.feed.forEach { person ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.5.dp, Pink.lineStrong, RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.94f))
                            .clickable { vm.openProfile(person.userId) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UserAvatar(person, 42.dp)
                        Text(person.name, color = Pink.accent, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text(formatKm(person.distanceKm), color = Pink.accent, fontWeight = FontWeight.ExtraBold)
                    }
                }
                if (vm.feedCursor != null) {
                    PinkButton(
                        if (vm.busy) "Загружаем..." else "Показать ещё",
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        enabled = !vm.busy,
                        onClick = vm::loadMoreFeed,
                    )
                }
            }
        }
    }
}
