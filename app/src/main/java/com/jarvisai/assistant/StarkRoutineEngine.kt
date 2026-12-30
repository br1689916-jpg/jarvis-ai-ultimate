package com.jarvisai.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Local-first routines: safe allow-list only, with a separate confirmation step. */
object StarkRoutineEngine {
    private const val ROUTINES_KEY = "stark_routines_v1"
    private const val PENDING_KEY = "stark_routine_pending_v1"
    private const val MAX_ROUTINES = 10
    private const val MAX_STEPS = 5
    private val allowed = setOf(
        "flashlight on", "flashlight off", "volume up", "volume down", "mute", "unmute",
        "open lens", "open camera", "open youtube", "open instagram", "open chrome",
        "open maps", "open gmail", "open photos", "open calendar", "open settings",
        "open telegram", "open spotify", "open whatsapp"
    )

    fun isAllowedStep(raw: String): Boolean =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("[.!?]+$"), "") in allowed

    fun parseCreateCommand(raw: String): Pair<String, List<String>>? {
        val match = Regex("(?i)^create routine\\s+([a-z0-9][a-z0-9 _-]{0,29})\\s*:\\s*(.+)$")
            .matchEntire(raw.trim()) ?: return null
        val name = normalize(match.groupValues[1])
        val steps = match.groupValues[2].split(";").map { it.trim() }
        if (name.isBlank() || steps.size !in 1..MAX_STEPS || steps.any { !isAllowedStep(it) }) return null
        return name to steps
    }

    private fun normalize(value: String) = value.trim().lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ").take(30)

    fun handle(context: Context, store: SecureStore, raw: String): String? {
        val input = raw.trim()
        val create = parseCreateCommand(input)
        if (create != null) {
            val (name, steps) = create
            val routines = read(store)
            if (!routines.containsKey(name) && routines.size >= MAX_ROUTINES)
                return "You can save up to $MAX_ROUTINES routines. Delete one before adding another."
            routines[name] = steps
            write(store, routines)
            return "Routine '$name' saved with ${steps.size} safe steps. Say 'run routine $name' to preview it."
        }
        if (input.startsWith("create routine ", true))
            return "Routine not saved. Example: create routine focus: volume down; mute. Only supported safe commands are accepted."

        val run = Regex("(?i)^run routine\\s+(.+)$").matchEntire(input)
        if (run != null) {
            val name = normalize(run.groupValues[1])
            val steps = read(store)[name] ?: return "I couldn't find routine '$name'."
            store.put(PENDING_KEY, name)
            return "Routine '$name' is ready: ${steps.joinToString(" → ")}. Say 'confirm routine' to run it, or 'cancel routine' to stop."
        }
        if (input.equals("cancel routine", true)) {
            store.remove(PENDING_KEY)
            return "Routine cancelled. No actions were run."
        }
        if (input.equals("confirm routine", true)) {
            val name = store.get(PENDING_KEY, "")
            store.remove(PENDING_KEY)
            if (name.isBlank()) return "There is no routine waiting for confirmation."
            val steps = read(store)[name] ?: return "That routine no longer exists."
            val outcomes = steps.map { step ->
                VoiceFeatureActions.handle(context, store, step) ?: "Skipped unsupported step: $step"
            }
            return "Routine '$name' finished. " + outcomes.joinToString(" ")
        }
        if (input.startsWith("delete routine ", true)) {
            val name = normalize(input.substringAfter("delete routine ", ""))
            val routines = read(store)
            if (routines.remove(name) == null) return "I couldn't find routine '$name'."
            write(store, routines)
            if (store.get(PENDING_KEY, "") == name) store.remove(PENDING_KEY)
            return "Routine '$name' deleted."
        }
        return null
    }

    private fun read(store: SecureStore): LinkedHashMap<String, List<String>> {
        val result = linkedMapOf<String, List<String>>()
        runCatching {
            val json = JSONObject(store.get(ROUTINES_KEY, "{}"))
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val array = json.optJSONArray(key) ?: continue
                val steps = buildList {
                    for (i in 0 until array.length()) {
                        val step = array.optString(i).trim()
                        if (isAllowedStep(step)) add(step)
                    }
                }
                if (steps.isNotEmpty() && steps.size <= MAX_STEPS) result[key] = steps
            }
        }
        return result
    }

    private fun write(store: SecureStore, routines: Map<String, List<String>>) {
        val json = JSONObject()
        routines.forEach { (name, steps) ->
            if (steps.size in 1..MAX_STEPS && steps.all(::isAllowedStep))
                json.put(name, JSONArray(steps))
        }
        store.put(ROUTINES_KEY, json.toString())
    }
}
