package com.cataiyst.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import java.io.File

/**
 * A screen over [AppHub], nothing more. The hub owns the sessions because the local server has to
 * reach a project with no screen attached; the activity only draws what the hub already knows.
 */
class MainActivity : ComponentActivity() {

    private lateinit var hub: AppHub

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) DebugPerf.attach(window)
        hub = AppHub.get(this)
        ShizukuState.attach()
        // The local HTTP server has no entry in this build: stop any instance an older build
        // left running, and clear the switch so the boot receiver will not bring it back.
        // Port and token stay in prefs for when the server is exposed again.
        if (ServerConfig.get(this).enabled) ServerConfig.get(this).enabled = false
        IdeServerService.stop(this)
        setContent { Root(hub) }
    }
}

/**
 * Workspaces sit in internal storage, beside the rootfs: the external directory is FUSE and mounted
 * noexec, while a workspace's git needs rename, symlink and mode bits to behave like real POSIX.
 * What that costs — no file manager on the phone can reach the code — is the exposed roots' job
 * to pay.
 */
internal fun workspacesRoot(context: Context): File =
    File(context.filesDir, "workspace").also(File::mkdirs)
