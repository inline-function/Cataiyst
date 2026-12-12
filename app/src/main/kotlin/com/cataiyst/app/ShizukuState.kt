package com.cataiyst.app

import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku

/**
 * The one gate through which Cataiyst holds ADB-level (shell uid) privileges: Shizuku only grants
 * them after the user explicitly authorizes this app in the Shizuku manager, and nothing in the
 * app consumes the grant yet — the rows it will feed (the runtime tiers) must all look here.
 */
internal object ShizukuState {
    private const val REQUEST_CODE = 6250

    var granted by mutableStateOf(false)
        private set
    var serviceAlive by mutableStateOf(false)
        private set

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        serviceAlive = true
        granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }
    private val binderDead = Shizuku.OnBinderDeadListener {
        serviceAlive = false
        granted = false
    }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, result ->
        granted = result == PackageManager.PERMISSION_GRANTED
    }

    /** Called once from the activity; sticky so a server already running states its verdict now. */
    fun attach() {
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refresh()
    }

    fun refresh() {
        serviceAlive = Shizuku.pingBinder()
        granted = serviceAlive && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun request() {
        refresh()
        if (serviceAlive && !granted) Shizuku.requestPermission(REQUEST_CODE)
    }
}