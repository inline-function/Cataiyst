package com.cataiyst.app

import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.ScriptableObject

/**
 * The one place plugin JavaScript runs.
 *
 * A plugin is a trusted extension, not hostile code, and this sandbox is sized for that: Java
 * access is shut, the run is budgeted, and nothing here claims to stop a determined attacker.
 * What it does guarantee is that a typo cannot hang the app and that a script cannot reach the
 * Android runtime by name.
 */
class ScriptHost(private val budgetMillis: Long = 250) {

    data class Result(val ok: Boolean, val value: String = "", val error: String? = null)

    fun run(source: String, bindings: Map<String, Any?> = emptyMap()): Result {
        val factory = SandboxFactory(budgetMillis)
        val context = factory.begin()
        try {
            context.languageVersion = Context.VERSION_ES6
            context.optimizationLevel = -1
            context.setClassShutter(ClassShutter { false })
            val scope = context.initStandardObjects(null, false)
            // Only primitives cross in: a Java object would be a hole in the shutter the moment
            // Rhino wrapped it for the script.
            bindings.forEach { (key, value) ->
                val safe: Any? = when (value) {
                    is String, is Number, is Boolean, null -> value
                    else -> value.toString()
                }
                ScriptableObject.putProperty(scope, key, Context.javaToJS(safe, scope))
            }
            val result = context.evaluateString(scope, source, "plugin", 1, null)
            return Result(true, Context.toString(result))
        } catch (t: Throwable) {
            return Result(false, error = t.message ?: t.javaClass.simpleName)
        } finally {
            Context.exit()
        }
    }

    /**
     * A factory whose instruction observer enforces the budget: Rhino calls it every N bytecodes,
     * so a `while (true) {}` stops at the deadline instead of freezing the app.
     */
    private class SandboxFactory(private val budgetMillis: Long) : ContextFactory() {
        private var startedAt: Long = 0

        override fun makeContext(): Context = super.makeContext().apply {
            instructionObserverThreshold = 10_000
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            if (System.currentTimeMillis() - startedAt > budgetMillis) {
                throw IllegalStateException("脚本超过 ${budgetMillis}ms 预算")
            }
        }

        fun begin(): Context {
            startedAt = System.currentTimeMillis()
            return enter()
        }
    }
}