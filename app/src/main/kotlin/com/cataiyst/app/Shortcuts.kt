package com.cataiyst.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import com.cataiyst.plugin.KeyChord
import com.cataiyst.plugin.Keybindings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** What a shortcut does when it fires. */
enum class ShortcutActionType { Ide, Shell, Script, Plugin }

/**
 * One configurable key binding.
 *
 * [payload] is an IDE action id, a shell command, JS source, or a plugin command id. Keeping the
 * payload as text rather than a variant makes the settings file readable and lets an entry move
 * between kinds without changing its identity.
 */
data class ShortcutBinding(
    val id: String,
    val title: String,
    val chord: KeyChord,
    val type: ShortcutActionType,
    val payload: String,
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
)

/**
 * Built-in defaults plus the user's edits.
 *
 * A built-in is never mutated in place: editing it writes an override with the same id, deleting it
 * records a disabled id. That is what lets "恢复默认" be exact instead of a best-guess reconstruction.
 */
object ShortcutRegistry {

    private const val PREFS = "shortcuts"
    private const val USER = "user"
    private const val DISABLED = "disabled"
    private var prefs: SharedPreferences? = null

    var bindings by mutableStateOf(defaults())
        private set

    private var user: List<ShortcutBinding> = emptyList()
    private var disabled: Set<String> = emptySet()

    fun attach(context: Context) {
        val loaded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        user = runCatching {
            Json.parseToJsonElement(loaded.getString(USER, "[]").orEmpty()).jsonArray.mapNotNull(::decode)
        }.getOrDefault(emptyList())
        disabled = loaded.getStringSet(DISABLED, emptySet()).orEmpty()
        rebuild()
    }

    fun byChord(chord: KeyChord): ShortcutBinding? =
        bindings.firstOrNull { it.enabled && it.chord.id == chord.id }

    fun byModifier(ctrl: Boolean, alt: Boolean): List<ShortcutBinding> =
        bindings.filter { it.enabled && it.chord.ctrl == ctrl && it.chord.alt == alt }

    fun upsert(binding: ShortcutBinding) {
        user = user.filterNot { it.id == binding.id } + binding.copy(builtIn = false)
        disabled = disabled - binding.id
        persist()
        rebuild()
    }

    fun remove(id: String) {
        user = user.filterNot { it.id == id }
        if (defaults().any { it.id == id }) disabled = disabled + id
        persist()
        rebuild()
    }

    fun reset() {
        user = emptyList()
        disabled = emptySet()
        persist()
        rebuild()
    }

    private fun rebuild() {
        val overridden = user.associateBy { it.id }
        val builtIns = defaults()
            .filterNot { it.id in disabled }
            .map { overridden[it.id] ?: it }
        val custom = user.filterNot { candidate -> builtIns.any { it.id == candidate.id } }
        bindings = builtIns + custom
    }

    private fun persist() {
        val p = prefs ?: return
        val json = buildJsonArray {
            user.forEach { add(encode(it)) }
        }
        p.edit()
            .putString(USER, json.toString())
            .putStringSet(DISABLED, disabled)
            .apply()
    }

    private fun encode(binding: ShortcutBinding): JsonObject = buildJsonObject {
        put("id", binding.id)
        put("title", binding.title)
        put("chord", binding.chord.id)
        put("type", binding.type.name)
        put("payload", binding.payload)
        put("enabled", binding.enabled)
    }

    private fun decode(element: kotlinx.serialization.json.JsonElement): ShortcutBinding? {
        val o = element as? JsonObject ?: return null
        val chord = o["chord"]?.jsonPrimitive?.contentOrNull?.let(Keybindings::parse) ?: return null
        val type = runCatching {
            ShortcutActionType.valueOf(o["type"]?.jsonPrimitive?.contentOrNull.orEmpty())
        }.getOrNull() ?: return null
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return ShortcutBinding(
            id = id,
            title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { id },
            chord = chord,
            type = type,
            payload = o["payload"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            builtIn = false,
            enabled = o["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
        )
    }

    private fun defaults(): List<ShortcutBinding> = listOf(
        ide("save", "保存", "ctrl+s"),
        ide("undo", "撤销", "ctrl+z"),
        ide("redo", "重做", "ctrl+y"),
        ide("redo-shift", "重做（Shift）", "ctrl+shift+z", payload = "redo"),
        ide("selectAll", "全选", "ctrl+a"),
        ide("copy", "复制", "ctrl+c"),
        ide("cut", "剪切", "ctrl+x"),
        ide("paste", "粘贴", "ctrl+v"),
        ide("find", "查找", "ctrl+f"),
        ide("gotoLine", "跳转行", "ctrl+g"),
        ide("quickOpen", "快速打开", "ctrl+p"),
        ide("closeTab", "关闭当前标签页", "ctrl+w"),
        ide("reopenTab", "重新打开标签页", "ctrl+shift+t"),
        ide("nextTab", "下一个标签页", "ctrl+tab"),
        ide("prevTab", "上一个标签页", "ctrl+shift+tab"),
        ide("duplicateLine", "复制当前行", "ctrl+d"),
        ide("moveLineUp", "上移当前行", "alt+up"),
        ide("moveLineDown", "下移当前行", "alt+down"),
        ide("searchWorkspace", "在工作区搜索", "ctrl+shift+f"),
    )

    private fun ide(
        id: String,
        title: String,
        chord: String,
        payload: String = id,
    ): ShortcutBinding = ShortcutBinding(
        id = id,
        title = title,
        chord = Keybindings.parse(chord) ?: error("bad default chord: $chord"),
        type = ShortcutActionType.Ide,
        payload = payload,
        builtIn = true,
    )
}

/** Compose key events as the same canonical chord the manifests and settings use. */
object ShortcutChords {

    /**
     * A soft-keyboard character as a chord while sticky modifiers are active.
     *
     * Shift is inferred from an uppercase letter or a shifted punctuation glyph; the IME does not
     * expose Shift as a KeyEvent of its own.
     */
    fun fromIme(char: Char, modifiers: Set<String>): KeyChord? {
        val shifted = char.isUpperCase() || char in SHIFTED_PUNCTUATION
        val base = when {
            char.isLetter() -> char.lowercaseChar().toString()
            char.isDigit() -> char.toString()
            char.lowercaseChar() in 'a'..'z' -> char.lowercaseChar().toString()
            else -> SHIFTED_TO_PLAIN[char] ?: char.toString().takeIf { it in PLAIN_PUNCTUATION }
        } ?: return null
        return KeyChord(
            key = base,
            ctrl = "ctrl" in modifiers,
            shift = "shift" in modifiers || shifted,
            alt = "alt" in modifiers,
        )
    }

    private val SHIFTED_TO_PLAIN = mapOf(
        '!' to "1", '@' to "2", '#' to "3", '$' to "4", '%' to "5", '^' to "6",
        '&' to "7", '*' to "8", '(' to "9", ')' to "0", '_' to "-", '+' to "=",
        '{' to "[", '}' to "]", '|' to "\\", ':' to ";", '"' to "'",
        '<' to ",", '>' to ".", '?' to "/", '~' to "`",
    )
    private val SHIFTED_PUNCTUATION = SHIFTED_TO_PLAIN.keys
    private val PLAIN_PUNCTUATION = setOf("/", ".", ",", ";", "'", "[", "]", "\\", "`", "-", "=")

    fun of(event: KeyEvent): KeyChord? {
        val key = when (event.key) {
            Key.A -> "a"; Key.B -> "b"; Key.C -> "c"; Key.D -> "d"; Key.E -> "e"
            Key.F -> "f"; Key.G -> "g"; Key.H -> "h"; Key.I -> "i"; Key.J -> "j"
            Key.K -> "k"; Key.L -> "l"; Key.M -> "m"; Key.N -> "n"; Key.O -> "o"
            Key.P -> "p"; Key.Q -> "q"; Key.R -> "r"; Key.S -> "s"; Key.T -> "t"
            Key.U -> "u"; Key.V -> "v"; Key.W -> "w"; Key.X -> "x"; Key.Y -> "y"
            Key.Z -> "z"
            Key.Zero -> "0"; Key.One -> "1"; Key.Two -> "2"; Key.Three -> "3"; Key.Four -> "4"
            Key.Five -> "5"; Key.Six -> "6"; Key.Seven -> "7"; Key.Eight -> "8"; Key.Nine -> "9"
            Key.F1 -> "f1"; Key.F2 -> "f2"; Key.F3 -> "f3"; Key.F4 -> "f4"
            Key.F5 -> "f5"; Key.F6 -> "f6"; Key.F7 -> "f7"; Key.F8 -> "f8"
            Key.F9 -> "f9"; Key.F10 -> "f10"; Key.F11 -> "f11"; Key.F12 -> "f12"
            Key.DirectionLeft -> "left"; Key.DirectionRight -> "right"
            Key.DirectionUp -> "up"; Key.DirectionDown -> "down"
            Key.MoveHome -> "home"; Key.MoveEnd -> "end"
            Key.PageUp -> "pageup"; Key.PageDown -> "pagedown"
            Key.Slash -> "/"; Key.Period -> "."; Key.Comma -> ","
            Key.Semicolon -> ";"; Key.Apostrophe -> "'"; Key.LeftBracket -> "["
            Key.RightBracket -> "]"; Key.Backslash -> "\\"; Key.Grave -> "`"
            Key.Minus -> "-"; Key.Equals -> "="
            Key.Tab -> "tab"; Key.Enter -> "enter"; Key.Spacebar -> "space"
            Key.Backspace -> "backspace"; Key.Delete -> "delete"; Key.Insert -> "insert"
            Key.Escape -> "escape"
            else -> return null
        }
        return KeyChord(
            key = key,
            ctrl = event.isCtrlPressed,
            shift = event.isShiftPressed,
            alt = event.isAltPressed,
            meta = event.isMetaPressed,
        )
    }
}
