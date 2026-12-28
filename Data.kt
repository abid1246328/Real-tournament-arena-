package com.rta.arena

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

const val PAYMENTS_ENABLED = false // Keep false until legal and payment compliance exists.
val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

enum class Mode { SOLO, DUO, SQUAD }
data class User(val id: String = "", val name: String = "", val gameId: String = "", val salt: String = "", val hash: String = "")
data class Tournament(val id: String = "", val title: String = "", val mode: Mode = Mode.SOLO, val map: String = "", val time: String = "",
    val slots: Int = 48, val fee: Int = 0, val rules: String = "", val roomId: String = "", val roomPass: String = "") {
    val upcoming get() = LocalDateTime.parse(time, DATE).isAfter(LocalDateTime.now())
}
data class Entry(val tid: String = "", val uid: String = "", val team: String = "")
data class Score(val tid: String = "", val uid: String = "", val kills: Int = 0, val place: Int = 0) {
    val points get() = kills + (listOf(12, 9, 8, 7, 6, 5, 4, 3, 2, 1).getOrNull(place - 1) ?: 0)
}
data class State(val users: List<User> = emptyList(), val tournaments: List<Tournament> = emptyList(),
    val entries: List<Entry> = emptyList(), val scores: List<Score> = emptyList(),
    val notices: List<String> = emptyList(), val me: String = "", val admin: Boolean = false) {
    fun name(uid: String) = users.find { it.id == uid }?.name ?: "Unknown"
    fun joined(tid: String) = entries.any { it.tid == tid && it.uid == me }
    fun ranking() = scores.groupBy { it.uid }.toList().sortedByDescending { p -> p.second.sumOf { it.points } }
}

/** Implement this with Firebase later; the UI depends only on this contract. */
interface ArenaRepository {
    val state: StateFlow<State?>
    suspend fun load()
    suspend fun reset()
    suspend fun signUp(name: String, gameId: String, password: String)
    suspend fun logIn(name: String, password: String)
    suspend fun logOut()
    suspend fun updateProfile(name: String, gameId: String)
    suspend fun enableDemoAdmin()
    suspend fun join(tid: String, team: String)
    suspend fun save(t: Tournament)
    suspend fun delete(tid: String)
    suspend fun removeEntry(e: Entry)
    suspend fun publishRoom(tid: String, roomId: String, pass: String)
    suspend fun saveScore(s: Score)
    suspend fun deleteScore(s: Score)
}

class DemoRepository(context: Context) : ArenaRepository {
    private val prefs = context.getSharedPreferences("arena", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val flow = MutableStateFlow<State?>(null)
    override val state = flow.asStateFlow()
    private val s get() = checkNotNull(flow.value) { "Data not loaded" }

    override suspend fun load() {
        flow.value = withContext(Dispatchers.IO) { prefs.getString("s", null)?.let { gson.fromJson(it, State::class.java) } ?: seed() }
    }
    private suspend fun commit(n: State) {
        withContext(Dispatchers.IO) { check(prefs.edit().putString("s", gson.toJson(n)).commit()) { "Could not save" } }
        flow.value = n
    }
    override suspend fun reset() = commit(seed())
    private fun hash(p: String, salt: String) = MessageDigest.getInstance("SHA-256").digest((salt + p).toByteArray()).joinToString("") { "%02x".format(it) }
    private fun checkName(name: String, gameId: String) {
        require(name.trim().length >= 3) { "Username needs 3+ characters" }
        require(gameId.isNotBlank()) { "Enter your Player ID" }
        require(s.users.none { it.id != s.me && it.name.equals(name.trim(), true) }) { "Username is taken" }
    }
    override suspend fun signUp(name: String, gameId: String, password: String) {
        checkName(name, gameId)
        require(password.length >= 6) { "Password needs 6+ characters" }
        val id = UUID.randomUUID().toString()
        commit(s.copy(users = s.users + User(id, name.trim(), gameId.trim(), id, hash(password, id)), me = id))
    }
    override suspend fun logIn(name: String, password: String) {
        val u = s.users.find { it.name.equals(name.trim(), true) && it.hash == hash(password, it.salt) }
        commit(s.copy(me = requireNotNull(u) { "Wrong username or password" }.id))
    }
    override suspend fun logOut() = commit(s.copy(me = "", admin = false))
    override suspend fun updateProfile(name: String, gameId: String) {
        checkName(name, gameId)
        commit(s.copy(users = s.users.map { if (it.id == s.me) it.copy(name = name.trim(), gameId = gameId.trim()) else it }))
    }
    override suspend fun enableDemoAdmin() {
        check(BuildConfig.DEBUG) { "Not available" }
        commit(s.copy(admin = true))
    }
    private fun find(tid: String) = requireNotNull(s.tournaments.find { it.id == tid }) { "Tournament not found" }
    private fun admin() = check(s.admin) { "Admin only" }
    private fun note(msg: String) = listOf(msg) + s.notices.take(49)

    override suspend fun join(tid: String, team: String) {
        val t = find(tid)
        check(s.me.isNotEmpty()) { "Log in first" }
        check(t.fee == 0 || PAYMENTS_ENABLED) { "Paid entry is disabled" }
        check(t.upcoming) { "Registration is closed" }
        check(!s.joined(tid)) { "Already joined" }
        check(s.entries.count { it.tid == tid } < t.slots) { "No slots left" }
        require(t.mode == Mode.SOLO || team.split(",").count { it.isNotBlank() } == if (t.mode == Mode.DUO) 1 else 3) { "Enter every teammate ID, separated by commas" }
        commit(s.copy(entries = s.entries + Entry(tid, s.me, team.trim())))
    }
    override suspend fun save(t: Tournament) {
        admin()
        require(t.title.isNotBlank() && t.map.isNotBlank()) { "Title and map are required" }
        require(runCatching { LocalDateTime.parse(t.time, DATE) }.isSuccess) { "Use date format yyyy-MM-dd HH:mm" }
        require(t.slots > 0 && t.slots >= s.entries.count { it.tid == t.id }) { "Slots are below registrations" }
        require(t.fee >= 0) { "Fee cannot be negative" }
        val new = t.id.isEmpty()
        val item = if (new) t.copy(id = UUID.randomUUID().toString()) else t
        commit(s.copy(tournaments = if (new) s.tournaments + item else s.tournaments.map { if (it.id == t.id) item else it },
            notices = note("${if (new) "New tournament" else "Match updated"}: ${t.title}")))
    }
    override suspend fun delete(tid: String) {
        admin()
        val t = find(tid)
        commit(s.copy(tournaments = s.tournaments - t, entries = s.entries.filter { it.tid != tid },
            scores = s.scores.filter { it.tid != tid }, notices = note("Cancelled: ${t.title}")))
    }
    override suspend fun removeEntry(e: Entry) { admin(); commit(s.copy(entries = s.entries - e)) }
    override suspend fun publishRoom(tid: String, roomId: String, pass: String) {
        admin()
        require(roomId.isNotBlank() && pass.isNotBlank()) { "Enter room ID and password" }
        commit(s.copy(tournaments = s.tournaments.map { if (it.id == tid) it.copy(roomId = roomId, roomPass = pass) else it },
            notices = note("Room released for ${find(tid).title}. Registered players can view it.")))
    }
    override suspend fun saveScore(s0: Score) {
        admin()
        require(s0.kills >= 0 && s0.place > 0) { "Enter valid kills and placement" }
        require(s.scores.none { it.tid == s0.tid && it.uid != s0.uid && it.place == s0.place }) { "Placement already used" }
        commit(s.copy(scores = s.scores.filterNot { it.tid == s0.tid && it.uid == s0.uid } + s0,
            notices = note("Results updated: ${find(s0.tid).title}")))
    }
    override suspend fun deleteScore(s: Score) { admin(); commit(this.s.copy(scores = this.s.scores - s)) }

    private fun seed(): State {
        fun at(h: Long) = LocalDateTime.now().plusHours(h).format(DATE)
        val rules = "No hacks or emulators. Join the room 10 minutes early. Admin decisions are final."
        return State(
            users = listOf(User("d1", "DemoHawk", "100001"), User("d2", "DemoViper", "100002")),
            tournaments = listOf(
                Tournament("t1", "Booyah Night Solo", Mode.SOLO, "Bermuda", at(5), 48, 0, rules),
                Tournament("t2", "Duo Clash", Mode.DUO, "Purgatory", at(30), 24, 0, rules),
                Tournament("t3", "Squad Pro (paid demo)", Mode.SQUAD, "Kalahari", at(54), 12, 50, rules),
                Tournament("t0", "Opening Cup", Mode.SOLO, "Bermuda", at(-48), 48, 0, rules)),
            entries = listOf(Entry("t0", "d1"), Entry("t0", "d2")),
            scores = listOf(Score("t0", "d1", 7, 1), Score("t0", "d2", 4, 2)))
    }
}
