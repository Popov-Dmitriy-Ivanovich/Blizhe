package ru.blizhe.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var locating by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) {
            scope.launch { searchHere(context, vm) { locating = it } }
        } else {
            vm.notify("Разрешите геолокацию: без неё расстояние неизвестно")
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Globe(Modifier.fillMaxWidth(0.88f).offset(y = (-28).dp))
        PinkButton(
            if (locating || vm.busy) "Ищем..." else "Найти",
            Modifier.offset(y = 118.dp).width(210.dp),
            enabled = !locating && !vm.busy,
            onClick = {
                if (hasLocationPermission(context)) {
                    scope.launch { searchHere(context, vm) { locating = it } }
                } else {
                    permission.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            },
        )
    }
}

private suspend fun searchHere(context: android.content.Context, vm: AppViewModel, locating: (Boolean) -> Unit) {
    locating(true)
    val place = deviceLocation(context, fast = true)
    locating(false)
    if (place == null) vm.notify("Не удалось определить местоположение. Включите GPS")
    else vm.find(place.first, place.second)
}
