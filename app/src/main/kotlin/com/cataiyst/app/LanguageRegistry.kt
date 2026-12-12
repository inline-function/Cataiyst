package com.cataiyst.app

import com.cataiyst.plugin.LanguageContribution

/**
 * The host side of a language contribution: which span source a path's extension earns.
 *
 * A plugin declares `highlight: "markdown"`; this registry maps that id to the provider the host
 * already owns. A plugin cannot ship a SpanSource of its own yet — the extension point stops at
 * naming which built-in provider a file gets, which is the honest boundary until a plugin can
 * carry rendering code.
 */
class LanguageRegistry(contributions: List<LanguageContribution> = emptyList()) {

    companion object {
        /** The default stand-in for a call site that has no registry of its own. */
        val Empty = LanguageRegistry()
    }

    private val byExtension = HashMap<String, LanguageContribution>()

    init {
        contributions.forEach { contribution ->
            contribution.extensions.forEach { byExtension[it.lowercase()] = contribution }
        }
    }

    /** The contribution claiming this path's extension, or null when none does. */
    fun contributionFor(path: String): LanguageContribution? {
        val dot = path.lastIndexOf('.')
        if (dot < 0) return null
        return byExtension[path.substring(dot).lowercase()]
    }

    /**
     * The highlight id a path's language asks for, or null to fall back to the plain code source.
     * The registry owns the id → provider table at the call site, which stays inside composition
     * because the providers are Compose remember-based.
     */
    fun highlightFor(path: String): String? = contributionFor(path)?.highlight
}
