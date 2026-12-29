package com.myplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VnChoice(
    val text: String,
    val condition: String,
    val effects: String,
    val target: String
)

data class VnNode(
    val id: String,
    val day: String,
    val route: String,
    val speaker: String,
    val text: String,
    val next: String,
    val bg: String,
    val sprite: String,
    val effects: String,
    val autoBranch: Boolean,
    val choices: List<VnChoice>
)

data class VnTelemetry(
    val timeText: String,
    val batteryText: String,
    val tracksCount: Int,
    val currentTrackTitle: String,
    val themeTitle: String,
    val gachaCoins: Int,
    val gachaFiveStarCount: Int
) {
    companion object {
        fun defaults(): VnTelemetry {
            val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            return VnTelemetry(
                timeText = now,
                batteryText = "78%",
                tracksCount = 842,
                currentTrackTitle = "тишина",
                themeTitle = "Kasane Teto",
                gachaCoins = 360,
                gachaFiveStarCount = 2
            )
        }
    }
}

data class VnBacklogEntry(
    val nodeId: String,
    val speaker: String,
    val text: String,
    val day: String
)

data class VnHistorySnapshot(
    val nodeId: String,
    val vars: Map<String, Any>,
    val flags: Set<String>
)

data class VnSaveData(
    val currentNodeId: String,
    val vars: Map<String, Any>,
    val flags: Set<String>,
    val history: List<VnHistorySnapshot>,
    val backlog: List<VnBacklogEntry>,
    val unlockedEndings: Set<String>,
    val dayStarts: List<VnHistorySnapshot> = emptyList()
)

data class VnEndingMeta(
    val id: String,
    val title: String,
    val heroine: String
)

object VnCatalog {
    val DAY_LABELS: Map<String, String> = mapOf(
        "1" to "День 1",
        "2" to "День 2",
        "3" to "День 3",
        "4" to "День 4",
        "5" to "День 5",
        "ending" to "Финал"
    )

    val DAY_START_NODES: List<Pair<String, String>> = listOf(
        "1" to "start",
        "2" to "d2_start",
        "3" to "d3_start",
        "4" to "d4_start",
        "5" to "d5_start"
    )

    val DAY_START_IDS: Set<String> = DAY_START_NODES.map { it.second }.toSet()

    val ENDINGS: List<VnEndingMeta> = listOf(
        VnEndingMeta("end_miku_d4", "Оборванная гармония", "Hatsune Miku"),
        VnEndingMeta("end_teto_d4", "Замолкший дуэт", "Kasane Teto"),
        VnEndingMeta("end_uta_d4", "Рассыпанный эфир", "Uta Utane"),
        VnEndingMeta("end_neru_early", "Тихий корень", "Akita Neru"),
        VnEndingMeta("end_neru_d5", "Божество шума и откат", "Akita Neru"),
        VnEndingMeta("end_rei_good", "Костёр", "Adachi Rei"),
        VnEndingMeta("end_default", "Безопасный разрыв", "Общая")
    )
}

object VnScriptParser {
    fun parse(jsonText: String): Map<String, VnNode> {
        val root = JSONObject(jsonText)
        val nodesObj = root.optJSONObject("nodes") ?: return emptyMap()
        val result = LinkedHashMap<String, VnNode>(nodesObj.length())
        val keys = nodesObj.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val raw = nodesObj.optJSONObject(id) ?: continue
            val choicesArr = raw.optJSONArray("choices")
            val choices = ArrayList<VnChoice>(choicesArr?.length() ?: 0)
            if (choicesArr != null) {
                for (i in 0 until choicesArr.length()) {
                    val ch = choicesArr.optJSONObject(i) ?: continue
                    choices.add(
                        VnChoice(
                            text = ch.optString("text", ""),
                            condition = ch.optString("condition", ""),
                            effects = ch.optString("effects", ""),
                            target = ch.optString("target", "").trim()
                        )
                    )
                }
            }
            result[id] = VnNode(
                id = id,
                day = raw.optString("day", "1"),
                route = raw.optString("route", "common"),
                speaker = raw.optString("speaker", ""),
                text = raw.optString("text", ""),
                next = raw.optString("next", "").trim(),
                bg = raw.optString("bg", "").trim(),
                sprite = raw.optString("sprite", "").trim(),
                effects = raw.optString("effects", "").trim(),
                autoBranch = raw.optBoolean("auto_branch", false),
                choices = choices
            )
        }
        return result
    }
}

object VnConditionEvaluator {
    private enum class TokenKind {
        LPAREN, RPAREN, OR, AND, OP, NOT, STR, FLAG, NUM, IDENT
    }

    private data class Token(val kind: TokenKind, val value: String)

    private val tokenRegex = Regex(
        """\s*(?:(\()|(\))|(\|\|)|(&&)|(==|!=|>=|<=|>|<)|(!)|("[^"]*"|'[^']*')|(flag:[A-Za-z0-9_.:-]+)|(-?\d+(?:\.\d+)?)|([A-Za-z_][A-Za-z0-9_]*)|(.))""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private fun tokenize(expr: String): List<Token> {
        val out = ArrayList<Token>()
        for (m in tokenRegex.findAll(expr)) {
            when {
                m.groups[1] != null -> out.add(Token(TokenKind.LPAREN, "("))
                m.groups[2] != null -> out.add(Token(TokenKind.RPAREN, ")"))
                m.groups[3] != null -> out.add(Token(TokenKind.OR, "||"))
                m.groups[4] != null -> out.add(Token(TokenKind.AND, "&&"))
                m.groups[5] != null -> out.add(Token(TokenKind.OP, m.groups[5]!!.value))
                m.groups[6] != null -> out.add(Token(TokenKind.NOT, "!"))
                m.groups[7] != null -> {
                    val s = m.groups[7]!!.value
                    out.add(Token(TokenKind.STR, s.substring(1, s.length - 1)))
                }
                m.groups[8] != null -> {
                    val f = m.groups[8]!!.value
                    out.add(Token(TokenKind.FLAG, f.substring(5)))
                }
                m.groups[9] != null -> out.add(Token(TokenKind.NUM, m.groups[9]!!.value))
                m.groups[10] != null -> {
                    val w = m.groups[10]!!.value
                    when (w.lowercase(Locale.ROOT)) {
                        "or" -> out.add(Token(TokenKind.OR, w))
                        "and" -> out.add(Token(TokenKind.AND, w))
                        "not" -> out.add(Token(TokenKind.NOT, w))
                        else -> out.add(Token(TokenKind.IDENT, w))
                    }
                }
                m.groups[11] != null -> {
                    val bad = m.groups[11]!!.value.trim()
                    if (bad.isNotEmpty()) throw IllegalArgumentException("Unexpected token: $bad")
                }
            }
        }
        return out
    }

    private fun isTruthy(value: Any?): Boolean = when (value) {
        null -> false
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        is String -> value.isNotEmpty()
        else -> true
    }

    private fun toDoubleOrNull(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull()
        else -> null
    }

    private class Parser(
        private val tokens: List<Token>,
        private val vars: Map<String, Any>,
        private val flags: Set<String>
    ) {
        private var pos = 0

        private fun peek(): Token? = if (pos < tokens.size) tokens[pos] else null
        private fun consume(): Token = tokens[pos++]

        fun parse(): Boolean {
            if (tokens.isEmpty()) return true
            val v = parseOr()
            if (pos < tokens.size) throw IllegalArgumentException("Trailing token: ${tokens[pos]}")
            return v
        }

        private fun parseOr(): Boolean {
            var left = parseAnd()
            while (peek()?.kind == TokenKind.OR) {
                consume()
                val right = parseAnd()
                left = left || right
            }
            return left
        }

        private fun parseAnd(): Boolean {
            var left = parseNot()
            while (peek()?.kind == TokenKind.AND) {
                consume()
                val right = parseNot()
                left = left && right
            }
            return left
        }

        private fun parseNot(): Boolean {
            if (peek()?.kind == TokenKind.NOT) {
                consume()
                return !parseNot()
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Boolean {
            val tok = peek() ?: throw IllegalArgumentException("Unexpected end of condition")
            if (tok.kind == TokenKind.LPAREN) {
                consume()
                val v = parseOr()
                val closing = peek()
                if (closing == null || closing.kind != TokenKind.RPAREN) {
                    throw IllegalArgumentException("Unclosed '('")
                }
                consume()
                return v
            }

            val first = consume()
            val nxt = peek()
            if (first.kind == TokenKind.IDENT && nxt != null && nxt.kind == TokenKind.OP) {
                val op = consume().value
                val rhsTok = peek()
                if (rhsTok == null || rhsTok.kind !in setOf(TokenKind.NUM, TokenKind.STR, TokenKind.IDENT)) {
                    throw IllegalArgumentException("Expected comparison RHS")
                }
                consume()
                val rhsVal: Any = if (rhsTok.kind == TokenKind.IDENT && vars.containsKey(rhsTok.value)) {
                    vars[rhsTok.value] ?: 0
                } else {
                    rhsTok.value
                }
                val lhsVal: Any = vars[first.value] ?: 0
                val lhsNum = toDoubleOrNull(lhsVal)
                val rhsNum = toDoubleOrNull(rhsVal)
                return if (lhsNum != null && rhsNum != null) {
                    when (op) {
                        "==" -> lhsNum == rhsNum
                        "!=" -> lhsNum != rhsNum
                        ">=" -> lhsNum >= rhsNum
                        "<=" -> lhsNum <= rhsNum
                        ">" -> lhsNum > rhsNum
                        "<" -> lhsNum < rhsNum
                        else -> false
                    }
                } else {
                    when (op) {
                        "==" -> lhsVal.toString().equals(rhsVal.toString(), ignoreCase = true)
                        "!=" -> !lhsVal.toString().equals(rhsVal.toString(), ignoreCase = true)
                        else -> false
                    }
                }
            }

            return when (first.kind) {
                TokenKind.FLAG -> first.value in flags || isTruthy(vars[first.value])
                TokenKind.IDENT -> first.value in flags || isTruthy(vars[first.value])
                TokenKind.NUM -> (first.value.toDoubleOrNull() ?: 0.0) != 0.0
                TokenKind.STR -> first.value.isNotEmpty()
                else -> throw IllegalArgumentException("Unexpected token: $first")
            }
        }
    }

    fun evaluate(expr: String, vars: Map<String, Any>, flags: Set<String>): Boolean {
        val trimmed = expr.trim()
        if (trimmed.isEmpty()) return true
        return try {
            val tokens = tokenize(trimmed)
            Parser(tokens, vars, flags).parse()
        } catch (_: Exception) {
            false
        }
    }
}

object VnEffectEngine {
    private val assignRegex = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*(\+=|-=|=)\s*(.+)$""")

    fun apply(expr: String, vars: MutableMap<String, Any>, flags: MutableSet<String>) {
        val trimmed = expr.trim()
        if (trimmed.isEmpty()) return
        for (rawPart in trimmed.split(';', ',')) {
            val part = rawPart.trim()
            if (part.isEmpty()) continue
            val m = assignRegex.matchEntire(part)
            if (m != null) {
                val key = m.groupValues[1]
                val op = m.groupValues[2]
                val rawVal = m.groupValues[3].trim().trim('"', '\'')
                val parsedVal: Any = rawVal.toLongOrNull()?.toInt()
                    ?: rawVal.toDoubleOrNull()
                    ?: rawVal
                when (op) {
                    "=" -> vars[key] = parsedVal
                    "+=" -> if (parsedVal is Number) {
                        val cur = vars[key] ?: 0
                        if (cur is Number) {
                            vars[key] = addNumbers(cur, parsedVal)
                        }
                    }
                    "-=" -> if (parsedVal is Number) {
                        val cur = vars[key] ?: 0
                        if (cur is Number) {
                            vars[key] = subNumbers(cur, parsedVal)
                        }
                    }
                }
            } else {
                val low = part.lowercase(Locale.ROOT)
                when {
                    low.startsWith("-flag:") || low.startsWith("!flag:") -> {
                        flags.remove(part.substring(6).trim())
                    }
                    low.startsWith("flag:") -> {
                        val fname = part.substring(5).trim()
                        if (fname.isNotEmpty()) flags.add(fname)
                    }
                    part.startsWith("-") || part.startsWith("!") -> {
                        flags.remove(part.substring(1).trim())
                    }
                    else -> flags.add(part)
                }
            }
        }
    }

    private fun addNumbers(a: Number, b: Number): Number {
        return if (a is Int && b is Int) a + b else a.toDouble() + b.toDouble()
    }

    private fun subNumbers(a: Number, b: Number): Number {
        return if (a is Int && b is Int) a - b else a.toDouble() - b.toDouble()
    }
}

class VisualNovelEngine(
    val nodes: Map<String, VnNode>,
    initialTelemetry: VnTelemetry = VnTelemetry.defaults()
) {
    var currentId: String? = null
        private set
    val vars: MutableMap<String, Any> = LinkedHashMap()
    val flags: MutableSet<String> = LinkedHashSet()
    val history: MutableList<VnHistorySnapshot> = ArrayList()
    val backlog: MutableList<VnBacklogEntry> = ArrayList()
    val unlockedEndings: MutableSet<String> = LinkedHashSet()

    private val dayStarts = linkedMapOf<String, VnHistorySnapshot>()
    private var telemetry: VnTelemetry = initialTelemetry
    private val placeholderRegex = Regex("""\{([a-zA-Z0-9_]+)\}""")

    init {
        resetState(dayNum = 1)
    }

    fun updateTelemetry(newTelemetry: VnTelemetry) {
        telemetry = newTelemetry
        applyTelemetryToVars()
    }

    private fun applyTelemetryToVars() {
        vars["time"] = telemetry.timeText
        vars["battery"] = telemetry.batteryText
        vars["tracks"] = telemetry.tracksCount
        val track = telemetry.currentTrackTitle.takeUnless { it.isBlank() || it == "тишина" }
        vars["current_track"] = track ?: "Проба звука"
        vars["playback"] = track?.let { "За стеной играет «$it»." }
            ?: "Плеер молчит. Кто тогда напевает за стеной?"
        vars["library"] = if (telemetry.tracksCount == 0) "Медиатека пуста. Включаю тестовую запись «Проба звука»."
            else "Записей в медиатеке: ${telemetry.tracksCount}."
        vars["theme"] = telemetry.themeTitle
        vars["gacha_coins"] = telemetry.gachaCoins
        vars["gacha_5star"] = telemetry.gachaFiveStarCount
    }

    fun resetState(dayNum: Int = 1) {
        dayStarts.clear()
        currentId = null
        vars.clear()
        vars["miku"] = -2
        vars["teto"] = -2
        vars["uta"] = 0
        vars["rei"] = 0
        vars["neru"] = 0
        vars["miku_talks"] = 0
        vars["teto_talks"] = 0
        vars["uta_talks"] = 0
        vars["rei_talks"] = 0
        vars["neru_talks"] = 0
        vars["miku_teto_couple"] = 1
        vars["locked_route"] = "none"
        vars["day_num"] = dayNum
        vars["free_left"] = 2
        vars["study_done"] = 0
        vars["games_won"] = 0
        applyTelemetryToVars()
        flags.clear()
        history.clear()
        backlog.clear()
    }

    fun startNew(entryId: String = "start") {
        val dayNum = dayNumForStartNode(entryId)
        resetState(dayNum)
        enter(entryId, saveHistory = false)
    }

    fun canStartDay(target: String) = target == "start" || target in dayStarts

    fun startDay(dayKey: String) {
        val target = VnCatalog.DAY_START_NODES.find { it.first == dayKey }?.second ?: return
        if (target == "start") return startNew()
        val snapshot = dayStarts[target] ?: return
        history.clear()
        backlog.clear()
        rewind(snapshot)
        enter(target, saveHistory = false)
    }

    private fun dayNumForStartNode(targetId: String): Int {
        if (targetId.startsWith("d") && targetId.length >= 7 && targetId[1].isDigit()) {
            return targetId[1].digitToInt()
        }
        return 1
    }

    fun currentNode(): VnNode? = currentId?.let { nodes[it] }

    fun visibleChoices(node: VnNode? = currentNode()): List<VnChoice> {
        if (node == null) return emptyList()
        return node.choices.filter { VnConditionEvaluator.evaluate(it.condition, vars, flags) }
    }

    fun formatText(raw: String): String {
        if (raw.isEmpty() || !raw.contains('{')) return raw
        return placeholderRegex.replace(raw) { match ->
            val key = match.groupValues[1]
            vars[key]?.let { formatVarValue(it) } ?: match.value
        }
    }

    private fun formatVarValue(v: Any): String {
        return if (v is Double && v % 1.0 == 0.0) v.toInt().toString() else v.toString()
    }

    fun canGoBack(): Boolean = history.isNotEmpty()

    fun goBack(): Boolean {
        if (history.isEmpty()) return false
        val snap = history.removeAt(history.lastIndex)
        if (backlog.lastOrNull()?.nodeId == currentId) backlog.removeAt(backlog.lastIndex)
        rewind(snap)
        return true
    }

    private fun rewind(snap: VnHistorySnapshot) {
        val day = nodes[snap.nodeId]?.day?.toIntOrNull() ?: 5
        dayStarts.keys.removeAll { dayNumForStartNode(it) > day }
        currentId = snap.nodeId
        vars.clear()
        vars.putAll(snap.vars)
        applyTelemetryToVars()
        flags.clear()
        flags.addAll(snap.flags)
    }

    fun previousChoiceIndex() = history.indexOfLast { snap ->
        nodes[snap.nodeId]?.choices?.any {
            VnConditionEvaluator.evaluate(it.condition, snap.vars, snap.flags)
        } == true
    }

    fun previousChoice(): Boolean {
        val index = previousChoiceIndex()
        if (index < 0) return false
        while (history.size > index) goBack()
        return true
    }

    fun choose(choice: VnChoice) {
        if (choice !in visibleChoices()) return
        enter(choice.target, choiceEffects = choice.effects)
    }

    fun advanceLinear(): Boolean {
        val node = currentNode() ?: return false
        if (visibleChoices(node).isNotEmpty() || node.next.isBlank()) return false
        enter(node.next)
        return true
    }

    fun enter(targetId: String, saveHistory: Boolean = true, choiceEffects: String = "") {
        if (targetId !in nodes) return
        if (currentNode()?.day == "ending" && targetId == "start") resetState()

        if (saveHistory && currentId != null) {
            history.add(
                VnHistorySnapshot(
                    nodeId = currentId!!,
                    vars = LinkedHashMap(vars),
                    flags = LinkedHashSet(flags)
                )
            )
            if (history.size > 60) {
                history.removeAt(0)
            }
        }

        if (choiceEffects.isNotBlank()) {
            VnEffectEngine.apply(choiceEffects, vars, flags)
        }

        var cur = targetId
        for (hop in 0 until 40) {
            currentId = cur
            val node = nodes[cur] ?: break
            // Store state before the day's first effects, so replay applies them exactly once.
            if (cur in VnCatalog.DAY_START_IDS) {
                dayStarts[cur] = VnHistorySnapshot(cur, vars.toMap(), flags.toSet())
            }
            if (node.effects.isNotBlank()) {
                VnEffectEngine.apply(node.effects, vars, flags)
            }
            if (!node.autoBranch) break
            var jumped: String? = null
            for (ch in node.choices) {
                if (VnConditionEvaluator.evaluate(ch.condition, vars, flags)) {
                    if (ch.effects.isNotBlank()) {
                        VnEffectEngine.apply(ch.effects, vars, flags)
                    }
                    jumped = ch.target
                    break
                }
            }
            if (jumped.isNullOrBlank()) {
                jumped = node.next
            }
            if (jumped.isBlank() || jumped == cur) break
            cur = jumped
        }

        val landed = currentNode()
        if (landed != null) {
            if (landed.day == "ending") {
                unlockedEndings.add(landed.id)
            }
            val formatted = formatText(landed.text).trim()
            if (formatted.isNotEmpty() && (backlog.isEmpty() || backlog.last().nodeId != landed.id)) {
                backlog.add(
                    VnBacklogEntry(
                        nodeId = landed.id,
                        speaker = landed.speaker,
                        text = formatted,
                        day = landed.day
                    )
                )
                if (backlog.size > 80) {
                    backlog.removeAt(0)
                }
            }
        }
    }

    fun exportSave(): VnSaveData {
        return VnSaveData(
            currentNodeId = currentId ?: "start",
            vars = LinkedHashMap(vars),
            flags = LinkedHashSet(flags),
            history = history.map { VnHistorySnapshot(it.nodeId, LinkedHashMap(it.vars), LinkedHashSet(it.flags)) },
            backlog = ArrayList(backlog),
            unlockedEndings = LinkedHashSet(unlockedEndings),
            dayStarts = dayStarts.values.toList()
        )
    }

    fun restoreSave(save: VnSaveData): Boolean {
        if (!nodes.containsKey(save.currentNodeId)) return false
        currentId = save.currentNodeId
        vars.clear()
        vars.putAll(save.vars)
        applyTelemetryToVars()
        flags.clear()
        flags.addAll(save.flags)
        history.clear()
        history.addAll(save.history.takeLast(60))
        backlog.clear()
        backlog.addAll(save.backlog.takeLast(80))
        dayStarts.clear()
        for (snapshot in save.dayStarts) {
            if (snapshot.nodeId in VnCatalog.DAY_START_IDS) dayStarts[snapshot.nodeId] = snapshot
        }
        unlockedEndings.addAll(save.unlockedEndings)
        return true
    }
}

object VnSaveStore {
    private const val PREFS_NAME = "baka_vn_state_v1"
    private const val KEY_SAVE_JSON = "autosave_json"
    private const val KEY_ENDINGS = "unlocked_endings"
    private const val KEY_FAST_TEXT = "fast_text"

    private fun saveKey(slot: Int) = if (slot == 0) KEY_SAVE_JSON else "slot_$slot"

    fun save(context: Context, data: VnSaveData, slot: Int = 0) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(saveKey(slot), serializeSave(data))
            .putStringSet(KEY_ENDINGS, data.unlockedEndings.toSet())
            .apply()
    }

    fun load(context: Context, slot: Int = 0): VnSaveData? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(saveKey(slot), null) ?: return null
        val saved = deserializeSave(raw) ?: return null
        val endings = prefs.getStringSet(KEY_ENDINGS, emptySet()).orEmpty()
        return saved.copy(unlockedEndings = saved.unlockedEndings + endings)
    }

    fun loadUnlockedEndings(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_ENDINGS, emptySet()).orEmpty().toSet()
    }

    fun isFastText(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FAST_TEXT, false)
    }

    fun setFastText(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FAST_TEXT, enabled)
            .apply()
    }

    fun serializeSave(data: VnSaveData): String {
        val root = JSONObject()
        root.put("currentNodeId", data.currentNodeId)
        root.put("vars", varsToJson(data.vars))
        root.put("flags", JSONArray(data.flags.toList()))
        root.put("unlockedEndings", JSONArray(data.unlockedEndings.toList()))

        fun snapshots(items: List<VnHistorySnapshot>) = JSONArray().apply {
            for (h in items) put(JSONObject().apply {
                put("nodeId", h.nodeId)
                put("vars", varsToJson(h.vars))
                put("flags", JSONArray(h.flags.toList()))
            })
        }
        root.put("history", snapshots(data.history.takeLast(60)))
        root.put("dayStarts", snapshots(data.dayStarts))

        val logArr = JSONArray()
        for (b in data.backlog.takeLast(80)) {
            val o = JSONObject()
            o.put("nodeId", b.nodeId)
            o.put("speaker", b.speaker)
            o.put("text", b.text)
            o.put("day", b.day)
            logArr.put(o)
        }
        root.put("backlog", logArr)
        return root.toString()
    }

    fun deserializeSave(jsonText: String): VnSaveData? {
        return runCatching {
            val root = JSONObject(jsonText)
            val currentNodeId = root.optString("currentNodeId", "")
            if (currentNodeId.isBlank()) return null
            val vars = jsonToVars(root.optJSONObject("vars"))
            val flags = jsonToStringSet(root.optJSONArray("flags"))
            val unlocked = jsonToStringSet(root.optJSONArray("unlockedEndings"))

            fun snapshots(key: String): List<VnHistorySnapshot> {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("nodeId", "")
                    if (id.isBlank()) return@mapNotNull null
                    VnHistorySnapshot(id, jsonToVars(o.optJSONObject("vars")), jsonToStringSet(o.optJSONArray("flags")))
                }
            }

            val backlog = ArrayList<VnBacklogEntry>()
            val logArr = root.optJSONArray("backlog")
            if (logArr != null) {
                for (i in 0 until logArr.length()) {
                    val o = logArr.optJSONObject(i) ?: continue
                    backlog.add(
                        VnBacklogEntry(
                            nodeId = o.optString("nodeId", ""),
                            speaker = o.optString("speaker", ""),
                            text = o.optString("text", ""),
                            day = o.optString("day", "1")
                        )
                    )
                }
            }

            VnSaveData(
                currentNodeId = currentNodeId,
                vars = vars,
                flags = flags,
                history = snapshots("history"),
                dayStarts = snapshots("dayStarts"),
                backlog = backlog,
                unlockedEndings = unlocked
            )
        }.getOrNull()
    }

    private fun varsToJson(vars: Map<String, Any>): JSONObject {
        val o = JSONObject()
        for ((k, v) in vars) {
            o.put(k, v)
        }
        return o
    }

    private fun jsonToVars(obj: JSONObject?): MutableMap<String, Any> {
        val out = LinkedHashMap<String, Any>()
        if (obj == null) return out
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v != null && v != JSONObject.NULL) {
                out[k] = v
            }
        }
        return out
    }

    private fun jsonToStringSet(arr: JSONArray?): MutableSet<String> {
        val out = LinkedHashSet<String>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "")
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
