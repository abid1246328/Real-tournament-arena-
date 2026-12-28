package com.rta.arena

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime

@Composable fun Page(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        content()
    }
@Composable fun Btn(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth(), enabled = enabled) { Text(text, fontWeight = FontWeight.Bold) }
@Composable fun Panel(onClick: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    OutlinedCard(Modifier.fillMaxWidth(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)) { Column(Modifier.padding(14.dp), content = content) }
@Composable fun Field(value: String, label: String, secret: Boolean = false, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
@Composable fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable fun Cards(list: List<Tournament>, s: State, go: (String) -> Unit) {
    if (list.isEmpty()) Text("Nothing here yet.")
    list.sortedBy { it.time }.forEach { t ->
        Panel {
            Heading(t.title)
            Text("${t.mode} on ${t.map}, ${t.time}")
            Text("Slots left: ${t.slots - s.entries.count { it.tid == t.id }}/${t.slots}. Entry: ${if (t.fee == 0) "Free" else "₹${t.fee}"}")
            Btn("View details") { go("detail/${t.id}") }
        }
    }
}

@Composable fun Auth(vm: ArenaViewModel) = Page("REAL TOURNAMENT ARENA") {
    var signup by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var gameId by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Heading(if (signup) "Register player" else "Log in")
    Field(name, "Username") { name = it }
    if (signup) Field(gameId, "Player ID") { gameId = it }
    Field(pass, "Password", true) { pass = it }
    Btn(if (signup) "Sign up" else "Log in", !vm.busy) { vm.act("Welcome") { if (signup) signUp(name, gameId, pass) else logIn(name, pass) } }
    TextButton({ signup = !signup }) { Text(if (signup) "I have an account" else "Create an account") }
}

@Composable fun Screen(route: String, s: State, vm: ArenaViewModel, go: (String) -> Unit) {
    val id = route.substringAfter('/', "")
    val t = s.tournaments.find { it.id == id }
    when (route.substringBefore('/')) {
        "home" -> Page("Arena") {
            val next = s.tournaments.filter { it.upcoming }.sortedBy { it.time }
            Heading("Featured"); Cards(next.take(1), s, go)
            Heading("Upcoming"); Cards(next.drop(1), s, go)
            Heading("Recent winners")
            s.scores.filter { it.place == 1 }.takeLast(5).reversed().forEach { w ->
                Text("🏆 ${s.name(w.uid)}, ${s.tournaments.find { it.id == w.tid }?.title}")
            }
        }
        "play" -> Page("Tournaments") {
            var mode by rememberSaveable { mutableStateOf<Mode?>(null) }
            var paid by rememberSaveable { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<Mode?>(null) + Mode.entries).forEach { m -> FilterChip(mode == m, { mode = m }, { Text(m?.name ?: "ALL") }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(!paid, { paid = false }, { Text("Free") })
                FilterChip(paid, { paid = true }, { Text("Paid demo") })
            }
            Cards(s.tournaments.filter { (mode == null || it.mode == mode) && (it.fee > 0) == paid }, s, go)
        }
        "detail" -> Page(t?.title ?: "Not found") {
            if (t == null) Btn("Back home") { go("home") } else {
                var team by rememberSaveable { mutableStateOf("") }
                val joined = s.joined(t.id)
                Text("When: ${t.time}\nMap: ${t.map}\nType: ${t.mode}\nEntry: ${if (t.fee == 0) "Free" else "₹${t.fee}"}")
                Text("Slots left: ${t.slots - s.entries.count { it.tid == t.id }}/${t.slots}")
                Heading("Rules"); Text(t.rules)
                if (joined) Panel { Text(if (t.roomId.isEmpty()) "Room details not released yet." else "Room ID: ${t.roomId}\nPassword: ${t.roomPass}") }
                else if (t.fee > 0) Btn("Paid entry disabled", false) {}
                else if (t.upcoming) {
                    if (t.mode != Mode.SOLO) Field(team, "Teammate Player IDs (comma separated)") { team = it }
                    Btn("Join tournament", !vm.busy && s.entries.count { it.tid == t.id } < t.slots) { vm.act("You're in") { join(t.id, team) } }
                } else Text("Registration closed.")
                val results = s.scores.filter { it.tid == t.id }.sortedBy { it.place }
                if (results.isNotEmpty()) Heading("Results")
                results.forEach { Text("#${it.place} ${s.name(it.uid)}: ${it.kills} kills, ${it.points} pts") }
            }
        }
        "ranks" -> Page("Leaderboard") {
            s.ranking().forEachIndexed { i, (uid, list) ->
                Panel { Heading("#${i + 1} ${s.name(uid)}"); Text("${list.sumOf { it.points }} points, ${list.sumOf { it.kills }} kills, ${list.count { it.place == 1 }} wins") }
            }
        }
        "alerts" -> Page("Notifications") {
            val soon = LocalDateTime.now().plusHours(24).format(DATE)
            s.tournaments.filter { s.joined(it.id) && it.upcoming && it.time <= soon }.forEach { Panel { Text("⏰ ${it.title} starts at ${it.time}") } }
            if (s.notices.isEmpty()) Text("No announcements yet.")
            s.notices.forEach { Panel { Text(it) } }
        }
        "profile" -> Page("Profile") {
            val me = s.users.find { it.id == s.me }
            var name by rememberSaveable { mutableStateOf(me?.name ?: "") }
            var gameId by rememberSaveable { mutableStateOf(me?.gameId ?: "") }
            val mine = s.scores.filter { it.uid == s.me }
            val rank = s.ranking().indexOfFirst { it.first == s.me }
            Panel { Text("Matches played: ${mine.size}\nWins: ${mine.count { it.place == 1 }}\nRank: ${if (rank < 0) "Unranked" else "#${rank + 1}"}") }
            Field(name, "Username") { name = it }
            Field(gameId, "Player ID") { gameId = it }
            Btn("Save profile", !vm.busy) { vm.act("Profile saved") { updateProfile(name, gameId) } }
            if (s.admin) Btn("Admin dashboard") { go("admin") }
            else if (BuildConfig.DEBUG) Btn("Enable demo admin (debug only)") { vm.act { enableDemoAdmin() } }
            Btn("Log out") { vm.act("Logged out", { go("home") }) { logOut() } }
        }
        else -> if (!s.admin) Page("Admin only") { Btn("Back home") { go("home") } } else when (route.substringBefore('/')) {
            "edit" -> Edit(t, vm, go)
            "manage" -> if (t != null) Manage(t, s, vm) else Page("Not found") {}
            else -> Page("Admin") {
                Btn("Create tournament") { go("edit/new") }
                s.tournaments.forEach { x ->
                    var confirm by remember(x.id) { mutableStateOf(false) }
                    Panel {
                        Heading(x.title)
                        Btn("Edit") { go("edit/${x.id}") }
                        Btn("Players, room and results") { go("manage/${x.id}") }
                        Btn(if (confirm) "Tap again to delete" else "Delete", !vm.busy) { if (confirm) vm.act("Deleted") { delete(x.id) } else confirm = true }
                    }
                }
            }
        }
    }
}
