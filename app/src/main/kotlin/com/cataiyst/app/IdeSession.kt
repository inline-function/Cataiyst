package com.cataiyst.app

import kotlinx.coroutines.CoroutineScope

/**
 * One open project in the process.
 *
 * The IDE's screens read the profile and the workspace from here, and the local server reaches the
 * same object, so an external caller and a person tapping the same tab are acting on one directory
 * rather than on two copies of it.
 */
class IdeSession(
    val profile: ProjectProfile,
    val workspace: Workspace,
    val scope: CoroutineScope,
) {
    /** Shared with the local server: both the screen and an HTTP request go through it. */
    val shell = ShellController()

    val id: String get() = profile.id
    val name: String get() = profile.name
}
