package com.rta.arena

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

class ArenaViewModel(app: Application) : AndroidViewModel(app) {
    val repo: ArenaRepository = DemoRepository(app) // swap for FirebaseRepository
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var loadFailed by mutableStateOf(false); private set
    init { load() }
    fun load() = viewModelScope.launch { loadFailed = runCatching { repo.load() }.isFailure }
    fun act(ok: String = "Done", after: () -> Unit = {}, block: suspend ArenaRepository.() -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            runCatching { repo.block() }
                .onSuccess { message = ok; loadFailed = false; after() }
                .onFailure { message = it.message ?: "Something went wrong" }
            busy = false
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFF7A00), onPrimary = Color.Black,
                secondaryContainer = Color(0xFF4A2500), background = Color.Black, surface = Color(0xFF17110C))) { App() }
        }
    }
}

@Composable
fun App(vm: ArenaViewModel = viewModel()) {
    val state by vm.repo.state.collectAsState()
    var route by rememberSaveable { mutableStateOf("home") }
    val snack = remember { SnackbarHostState() }
    val go: (String) -> Unit = { route = it }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    BackHandler(route != "home") { route = if ('/' in route && !route.startsWith("detail")) "admin" else "home" }
    val s = state
    Scaffold(snackbarHost = { SnackbarHost(snack) }, bottomBar = {
        if (s != null && s.me.isNotEmpty()) NavigationBar {
            listOf("home" to "🏠 Home", "play" to "🎮 Play", "ranks" to "🏆 Ranks", "alerts" to "🔔 Alerts", "profile" to "👤 Me").forEach { (r, label) ->
                NavigationBarItem(route == r, { go(r) }, icon = { Text(label.substringBefore(" ")) }, label = { Text(label.substringAfter(" ")) })
            }
        }
    }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).imePadding(), Alignment.TopCenter) {
            when {
                vm.loadFailed -> Page("Could not load data") {
                    Btn("Retry") { vm.load() }
                    Btn("Reset demo data") { vm.act { reset() } }
                }
                s == null -> CircularProgressIndicator()
                s.me.isEmpty() -> Auth(vm)
                else -> Crossfade(route, label = "screen") { r -> Screen(r, s, vm, go) }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
