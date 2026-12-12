package com.cataiyst.app

import android.content.Context
import java.security.SecureRandom

/**
 * What the local server is allowed to do, kept in one place because the server, the settings page
 * and the foreground service all have to agree.
 *
 * The defaults are the ones a phone can live with: loopback only, a fresh bearer token, and no
 * reach outside the workspace. Everything beyond that is a switch the user turns on deliberately.
 */
class ServerConfig private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("local-server", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    var port: Int
        get() = prefs.getInt("port", DEFAULT_PORT)
        set(value) = prefs.edit().putInt("port", value.coerceIn(1024, 65535)).apply()

    /** Bearer token; generated once and never displayed in full outside the settings page. */
    val token: String
        get() = synchronized(this) {
            prefs.getString("token", null) ?: newToken().also {
                prefs.edit().putString("token", it).apply()
            }
        }

    fun rotateToken(): String = newToken().also {
        prefs.edit().putString("token", it).apply()
    }

    /** Reach files outside the project directory (still bounded to no symlink escape). */
    var allowOutsideWorkspace: Boolean
        get() = prefs.getBoolean("outside", false)
        set(value) = prefs.edit().putBoolean("outside", value).apply()

    /** Run shell commands in a project through the guest. Off by default: this is the sharp edge. */
    var allowExec: Boolean
        get() = prefs.getBoolean("exec", false)
        set(value) = prefs.edit().putBoolean("exec", value).apply()

    companion object {
        const val DEFAULT_PORT = 8737

        @Volatile
        private var instance: ServerConfig? = null

        fun get(context: Context): ServerConfig = instance ?: synchronized(this) {
            instance ?: ServerConfig(context.applicationContext).also { instance = it }
        }

        private fun newToken(): String {
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}
