package ru.blizhe.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

@Composable
fun BlizheApp(vm: AppViewModel) {
    BackHandler(enabled = vm.sheet != null || vm.showBack) {
        if (vm.sheet != null) vm.closeSheet() else vm.back()
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm.me?.userId) {
        if (vm.me == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (hasLocationPermission(context)) {
                    val place = deviceLocation(context)
                    if (place != null) vm.updateLocation(place.first, place.second)
                }
                delay(45_000)
            }
        }
    }
    LaunchedEffect(vm.notice) {
        if (vm.notice != null) {
            delay(2200)
            vm.consumeNotice()
        }
    }
    LaunchedEffect(vm.screen, vm.chatId) {
        if (vm.screen != Screen.Chat && vm.screen != Screen.Chats) return@LaunchedEffect
        while (true) {
            delay(5_000)
            if (vm.screen == Screen.Chat) vm.refreshChat() else vm.refreshChats()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .systemBarsPadding()
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (vm.restoring) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Входим...", color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                }
            } else {
                Header(title(vm.screen), vm.showBack, vm::back)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (vm.screen) {
                        Screen.Auth -> AuthScreen(vm)
                        Screen.Home -> HomeScreen(vm)
                        Screen.Feed -> FeedScreen(vm)
                        Screen.Profile -> ProfileScreen(vm)
                        Screen.Chats -> ChatsScreen(vm)
                        Screen.Chat -> ChatScreen(vm)
                        Screen.Me -> MeScreen(vm)
                        Screen.Blocked -> BlockedScreen(vm)
                    }
                }
                if (vm.screen == Screen.Chat) Composer(vm)
                TabBar(vm)
            }
        }
        vm.notice?.let { text ->
            Text(
                text,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 92.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Pink.ink)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        vm.sheet?.let { SafetySheet(it, vm) }
    }
}

private fun title(screen: Screen) = when (screen) {
    Screen.Chats, Screen.Chat -> "Трогательные\nбеседы"
    Screen.Me -> "Мы найдем общий\nязык"
    Screen.Blocked -> "Заблокированные"
    else -> "Ближе, чем кажется"
}

@Composable
private fun Header(title: String, showBack: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 18.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (showBack) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = Pink.accent)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Icon(Icons.Outlined.FavoriteBorder, null, tint = Pink.ink, modifier = Modifier.padding(top = 10.dp).size(28.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, color = Pink.ink, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 26.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TabBar(vm: AppViewModel) {
    val search = vm.screen == Screen.Home || vm.screen == Screen.Feed || vm.screen == Screen.Profile
    val chats = vm.screen == Screen.Chats || vm.screen == Screen.Chat
    val me = vm.screen == Screen.Me || vm.screen == Screen.Blocked
    Row(
        Modifier
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(62.dp)
            .border(1.5.dp, Pink.soft, RoundedCornerShape(22.dp))
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabIcon(Icons.Outlined.ChatBubbleOutline, "Чаты", chats, vm::tabChats)
        TabIcon(Icons.Outlined.Search, "Поиск", search, vm::tabSearch)
        TabIcon(Icons.Outlined.Person, "Профиль", me, vm::tabMe)
    }
}

@Composable
private fun TabIcon(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 72.dp, height = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, if (active) Pink.soft else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (active) Pink.accent else Pink.lineStrong, modifier = Modifier.size(26.dp))
    }
}
