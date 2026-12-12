package com.cataiyst.plugin

/**
 * A way of opening a target. The editor is one, the markdown preview is another, a plugin's CSV
 * table is a third; which one a tab uses is a lookup, not a `when` in the shell.
 */
interface TabKind {
    val id: String
    val title: String

    /** Null means "not claimable by target": the document and scope tabs are opened deliberately. */
    val match: String?
    val view: ViewSpec

    fun matches(target: String): Boolean = Glob.matches(match, target)
}

data class DeclaredTabKind(
    override val id: String,
    override val title: String,
    override val match: String?,
    override val view: ViewSpec,
) : TabKind

/**
 * The kinds this build knows about. Registration is idempotent by id: the second registration is
 * refused rather than silently replacing the first, because two plugins answering to one id is a
 * conflict the user has to resolve, not something the loader should guess at.
 */
class TabKindRegistry(initial: List<TabKind> = emptyList()) {

    private val kinds = LinkedHashMap<String, TabKind>()

    init {
        initial.forEach { register(it) }
    }

    fun register(kind: TabKind): Boolean {
        if (kind.id.isBlank() || kinds.containsKey(kind.id)) return false
        kinds[kind.id] = kind
        return true
    }

    fun unregister(id: String): TabKind? = kinds.remove(id)

    fun byId(id: String): TabKind? = kinds[id]

    fun all(): List<TabKind> = kinds.values.toList()

    /** Every way this target could be opened, in declaration order; drives 「打开方式」. */
    fun forTarget(target: String): List<TabKind> = kinds.values.filter { it.matches(target) }
}