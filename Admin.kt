package com.rta.arena

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp

@Composable fun Edit(old: Tournament?, vm: ArenaViewModel, go: (String) -> Unit) = Page(if (old == null) "New tournament" else "Edit tournament") {
    var title by rememberSaveable { mutableStateOf(old?.title ?: "") }
    var map by rememberSaveable { mutableStateOf(old?.map ?: "Bermuda") }
    var time by rememberSaveable { mutableStateOf(old?.time ?: "2027-01-10 18:00") }
    var slots by rememberSaveable { mutableStateOf("${old?.slots ?: 48}") }
    var fee by rememberSaveable { mutableStateOf("${old?.fee ?: 0}") }
    var rules by rememberSaveable { mutableStateOf(old?.rules ?: "") }
    var mode by rememberSaveable { mutableStateOf(old?.mode ?: Mode.SOLO) }
    Field(title, "Title") { title = it }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Mode.entries.forEach { m -> FilterChip(mode == m, { mode = m }, { Text(m.name) }) } }
    Field(map, "Map") { map = it }
    Field(time, "Date and time (yyyy-MM-dd HH:mm)") { time = it }
    Field(slots, "Slots (players or teams)") { slots = it }
    Field(fee, "Entry fee (display only)") { fee = it }
    Field(rules, "Rules") { rules = it }
    Btn("Save tournament", !vm.busy) {
        vm.act("Saved", { go("admin") }) {
            save((old ?: Tournament()).copy(title = title.trim(), mode = mode, map = map.trim(), time = time.trim(),
                slots = slots.toIntOrNull() ?: 0, fee = fee.toIntOrNull() ?: -1, rules = rules))
        }
    }
}

@Composable fun Manage(t: Tournament, s: State, vm: ArenaViewModel) = Page(t.title) {
    var room by rememberSaveable { mutableStateOf(t.roomId) }
    var pass by rememberSaveable { mutableStateOf(t.roomPass) }
    Field(room, "Room ID") { room = it }
    Field(pass, "Room password") { pass = it }
    Btn("Publish room", !vm.busy) { vm.act("Room published") { publishRoom(t.id, room.trim(), pass.trim()) } }
    Heading("Participants and results")
    val entries = s.entries.filter { it.tid == t.id }
    if (entries.isEmpty()) Text("No registrations yet.")
    entries.forEach { e ->
        key(e.uid) {
            val score = s.scores.find { it.tid == t.id && it.uid == e.uid }
            var kills by rememberSaveable { mutableStateOf(score?.kills?.toString() ?: "") }
            var place by rememberSaveable { mutableStateOf(score?.place?.toString() ?: "") }
            Panel {
                Heading(s.name(e.uid))
                if (e.team.isNotEmpty()) Text("Teammates: ${e.team}")
                Field(kills, "Kills") { kills = it }
                Field(place, "Placement") { place = it }
                Btn("Save result", !vm.busy) { vm.act("Result saved") { saveScore(Score(t.id, e.uid, kills.toIntOrNull() ?: -1, place.toIntOrNull() ?: 0)) } }
                if (score != null) Btn("Delete result", !vm.busy) { vm.act("Result deleted") { deleteScore(score) } }
                Btn("Remove player", !vm.busy && score == null) { vm.act("Player removed") { removeEntry(e) } }
            }
        }
    }
}
