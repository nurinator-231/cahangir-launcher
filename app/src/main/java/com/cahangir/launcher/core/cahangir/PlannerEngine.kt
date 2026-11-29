package com.cahangir.launcher.core.cahangir

import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.Scriptable
import java.util.TimeZone

/**
 * Runs the shared Cahangir planner (planner.js, the single authoritative implementation from the
 * CahangirAI repository) on Rhino, fully offline.
 *
 * Resource rules: nothing is created until the first call (lazy); calls run on the caller's thread
 * (the repository uses a background dispatcher, never the main thread); [release] drops the compiled
 * scope so its memory can be reclaimed (the repository releases it after a short idle period).
 * Rhino runs in interpreted mode (Android cannot load generated JVM bytecode).
 *
 * The time zone is set on every call from the device's current zone: a Rhino Context otherwise
 * keeps the zone it saw first, which the shared fixtures showed gives wrong local times after the
 * zone changes (travel, DST rules updates).
 */
class PlannerEngine(private val sources: () -> List<Pair<String, String>>) {
    private var scope: Scriptable? = null
    private val lock = Any()

    val isLoaded: Boolean get() = synchronized(lock) { scope != null }

    /** Calls `CahangirPlanner.<function>(…args)` and returns the result as JSON text. */
    fun callJson(function: String, vararg args: Any?): String = synchronized(lock) {
        val cx = Context.enter()
        try {
            val s = prepare(cx)
            val planner = s.get("CahangirPlanner", s) as Scriptable
            val fn = planner.get(function, planner) as? Function ?: error("planner has no function $function")
            val jsArgs = args.map { a -> if (a is String && a.startsWith(JSON_ARG)) cx.evaluateString(s, "(" + a.removePrefix(JSON_ARG) + ")", "arg", 1, null) else Context.javaToJS(a, s) }.toTypedArray()
            val result = fn.call(cx, s, planner, jsArgs)
            val json = s.get("JSON", s) as Scriptable
            Context.toString((json.get("stringify", json) as Function).call(cx, s, json, arrayOf(result)))
        } finally {
            Context.exit()
        }
    }

    /** Runs arbitrary script in the planner scope (used by the fixture harness in tests). */
    fun evalString(script: String): String = synchronized(lock) {
        val cx = Context.enter()
        try {
            val s = prepare(cx)
            Context.toString(cx.evaluateString(s, script, "eval", 1, null))
        } finally {
            Context.exit()
        }
    }

    fun release() = synchronized(lock) { scope = null }

    private fun prepare(cx: Context): Scriptable {
        cx.setInterpretedMode(true)
        cx.setLanguageVersion(Context.VERSION_ES6)
        cx.setTimeZone(TimeZone.getDefault())
        return scope ?: cx.initSafeStandardObjects().also { sc ->
            cx.evaluateString(sc, "var globalThis = this;", "init", 1, null)
            for ((name, src) in sources()) cx.evaluateString(sc, src, name, 1, null)
            scope = sc
        }
    }

    companion object {
        /** Prefix marking a String argument that is JSON to be passed as a JS object. */
        const val JSON_ARG = "\u0000json:"
        fun jsonArg(json: String) = JSON_ARG + json
    }
}
