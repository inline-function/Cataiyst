package com.cataiyst.app

import android.content.Context
import com.cataiyst.plugin.BuiltIns
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The sessions, held by the process instead of by the activity.
 *
 * They moved because the local server may be asked about a project nobody has open: a request that
 * arrives while Cataiyst sits in the background still has to name a directory. A registry that only
 * exists while an activity is alive cannot serve that, and one that rebuilds the sessions per launch
 * would forget which workspace a caller was talking about.
 *
 * Built on first touch rather than at process start, because a ContentProvider is constructed before
 * `Application#onCreate` returns — reading the registry should not happen on the way to something
 * that only wanted the document roots.
 */
class AppHub private constructor(private val app: Context) {

    init {
        EditorSettings.attach(app)
        ShortcutRegistry.attach(app)
        // Loaded once at process start so a broken manifest is visible in the log even when
        // nobody opened the settings page to look at it.
        val plugins = PluginHost.get(app)
        android.util.Log.i(
            "CataiystPlugins",
            "boot installed=${plugins.installed} tabs=${plugins.tabs.size} panels=${plugins.panels.size} rejected=${plugins.rejected}",
        )
    }

    /** Not cancelled when the UI goes away: a server request outlives the screen that showed it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val workspacesDir = workspacesRoot(app)
    private val registry = ProjectRegistry(File(app.filesDir, "created-projects.json"))

    private val lock = Any()
    private val live = mutableListOf<IdeSession>()
    private var loaded = false

    fun projects(): List<IdeSession> = synchronized(lock) {
        if (!loaded) {
            loaded = true
            val removed = app.getSharedPreferences(LIST_PREFS, Context.MODE_PRIVATE).removedProjects()
            (ProjectCatalog.all + registry.read()).filterNot { it.id in removed }
                .mapTo(live) { session(it) }
        }
        live.toList()
    }

    fun project(id: String): IdeSession? = projects().firstOrNull { it.profile.id == id }

    /**
     * A workspace that did not exist before. [seed] runs against the new directory before the
     * project is registered: an import that fails halfway must not leave a half-copied project
     * in the list, so the session is only built when the seed says it succeeded.
     *
     * The template's own files are written after [seed], and only where nothing exists yet: an
     * imported tree keeps its `main.py`, while a fresh project gets the starter.
     */
    fun create(
        name: String,
        taken: Set<String>,
        template: String = BuiltIns.BLANK,
        seed: ((File) -> Boolean)? = null,
    ): IdeSession? =
        synchronized(lock) {
            val profile = ProjectCatalog.fresh(name, taken, template)
            val directory = File(workspacesDir, profile.id)
            if (seed != null && !seed(directory)) return null
            val resolved = Templates.find(app, profile.template)
            if (resolved != null) Templates.apply(directory, resolved, profile.name)
            session(profile).also {
                registry.add(it.profile)
                live += it
            }
        }

    fun forget(id: String) = synchronized(lock) {
        registry.remove(id)
        live.removeAll { it.profile.id == id }
    }

    private fun session(profile: ProjectProfile): IdeSession {
        val directory = File(workspacesDir, profile.id).also(File::mkdirs)
        return IdeSession(
            profile = profile,
            // Every workspace this build knows about is one the reader made, so every one
            // starts as an empty map: a directory that is only files the person put there.
            workspace = Workspace(directory),
            scope = scope,
        )
    }

    companion object {
        @Volatile
        private var instance: AppHub? = null

        fun get(context: Context): AppHub = instance ?: synchronized(this) {
            instance ?: AppHub(context.applicationContext).also { instance = it }
        }
    }
}
