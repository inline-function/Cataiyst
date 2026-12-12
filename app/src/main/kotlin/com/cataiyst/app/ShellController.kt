package com.cataiyst.app

import com.cataiyst.plugin.BuiltIns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A tab as the shell holds it: a contribution kind, a target, and the label the strip shows. */
data class ShellTab(val kindId: String, val target: String, val label: String) {
    companion object {
        fun file(path: String) = ShellTab(BuiltIns.EDITOR, path, fileName(path))

        /** A tab starts with its file name; [ShellController] adds the parent only on a collision. */
        fun fileName(path: String) = path.substringAfterLast('/').ifEmpty { path }

        fun shortPath(path: String) = fileName(path)
    }
}

/** Where a UI change came from, so the screen can flash the thing an external caller touched. */
data class RemoteOrigin(val client: String, val target: String, val at: Long = System.currentTimeMillis())

/**
 * Everything the shell shows that an external caller may also change: the open tabs, which one is
 * in front, which panel is selected, and whether a drawer or the search sheet is out.
 *
 * It is a StateFlow rather than Compose state because the local server reads and writes the same
 * object from another thread. The screen collects it; a request mutates it; both see one truth.
 */
data class ShellState(
    val tabs: List<ShellTab> = emptyList(),
    val active: ShellTab? = null,
    val panel: String = BuiltIns.TERMINAL,
    val filesOpen: Boolean = false,
    val panelOpen: Boolean = false,
    val origin: RemoteOrigin? = null,
)

class ShellController {

    private val _state = MutableStateFlow(ShellState())
    val state: StateFlow<ShellState> = _state.asStateFlow()

    fun openTab(kindId: String, target: String, label: String, origin: RemoteOrigin? = null) {
        val tab = ShellTab(kindId, target, label)
        _state.update { current ->
            val tabs = relabel(
                if (current.tabs.any { it.kindId == kindId && it.target == target }) {
                    current.tabs
                } else {
                    current.tabs + tab
                },
            )
            current.copy(
                tabs = tabs,
                active = tabs.first { it.kindId == kindId && it.target == target },
                filesOpen = false,
                origin = origin ?: current.origin,
            )
        }
    }

    fun closeTab(kindId: String, target: String) {
        _state.update { current ->
            val tabs = relabel(
                current.tabs.filterNot { it.kindId == kindId && it.target == target },
            )
            current.copy(
                tabs = tabs,
                active = if (current.active?.matches(kindId, target) == true) {
                    tabs.lastOrNull()
                } else {
                    current.active?.let { old ->
                        tabs.firstOrNull { it.matches(old.kindId, old.target) }
                    }
                },
            )
        }
    }

    fun activate(kindId: String, target: String) {
        _state.update { current ->
            current.copy(active = current.tabs.firstOrNull { it.matches(kindId, target) } ?: current.active)
        }
    }

    fun moveTab(index: Int, delta: Int) {
        _state.update { current ->
            if (index !in current.tabs.indices) return@update current
            val to = (index + delta).coerceIn(0, current.tabs.lastIndex)
            if (to == index) return@update current
            val tabs = current.tabs.toMutableList()
            tabs.add(to, tabs.removeAt(index))
            current.copy(tabs = tabs)
        }
    }

    fun showPanel(id: String) = _state.update {
        it.copy(panel = id, panelOpen = true, filesOpen = false)
    }

    fun setPanel(id: String) = _state.update { it.copy(panel = id) }

    fun setFiles(open: Boolean) = _state.update {
        it.copy(filesOpen = open, panelOpen = false)
    }

    fun setPanelOpen(open: Boolean) = _state.update {
        it.copy(panelOpen = open, filesOpen = false)
    }

    /**
     * The search box lives at the top of the file drawer now, so the old "show search"
     * verb is just "show the files". Kept so the local server's `/v1/ui/search` keeps
     * meaning something to callers that predate the move.
     */
    fun setSearch(open: Boolean) = setFiles(open)

    fun closeDrawers() = _state.update {
        it.copy(filesOpen = false, panelOpen = false)
    }

    /** Restores a saved working set without treating it as an external change. */
    fun restore(tabs: List<ShellTab>, active: ShellTab?) = _state.update {
        val labelled = relabel(tabs)
        it.copy(
            tabs = labelled,
            active = active?.let { old ->
                labelled.firstOrNull { tab -> tab.matches(old.kindId, old.target) }
            },
        )
    }

    /** The screen consumed the flash; clearing it keeps the next remote action visible. */
    fun clearOrigin() = _state.update { it.copy(origin = null) }

    fun noteRemote(client: String, target: String) = _state.update {
        it.copy(origin = RemoteOrigin(client, target))
    }
}

private fun ShellTab.matches(kindId: String, target: String) = this.kindId == kindId && this.target == target

/**
 * A tab shows its file name alone; only when two open editor tabs share that name do both gain
 * their parent directory. The rule is applied to the whole set on every open/close, so closing the
 * second `a/x.txt` returns the first tab to `x.txt`.
 */
private fun relabel(tabs: List<ShellTab>): List<ShellTab> {
    val counts = tabs
        .filter { it.kindId == BuiltIns.EDITOR }
        .groupingBy { ShellTab.fileName(it.target) }
        .eachCount()
    return tabs.map { tab ->
        if (tab.kindId != BuiltIns.EDITOR) {
            tab
        } else {
            val name = ShellTab.fileName(tab.target)
            val parent = tab.target.substringBeforeLast('/', "").substringAfterLast('/')
            val label = if ((counts[name] ?: 0) > 1 && parent.isNotEmpty()) "$parent/$name" else name
            if (label == tab.label) tab else tab.copy(label = label)
        }
    }
}
