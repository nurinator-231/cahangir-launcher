package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey

/** The two places on home where app icons sit. */
enum class IconZone { PANEL, DOCK }

/**
 * Drag-and-drop of app icons on home and inside folders, as pure list edits (unit-tested).
 *
 * The rule everywhere is the One UI one: the dragged icon takes the place of the icon it is dropped on, and the
 * icons in between shift by one. Dropped on empty space in a place, it goes to the end. Entries for apps that are
 * not installed right now keep their slots (they come back when the app is reinstalled).
 */
object IconMoves {
    /** [key] moved to [target]'s place in this list. Unchanged when either is missing or they are the same. */
    fun List<AppKey>.placedAt(key: AppKey, target: AppKey): List<AppKey> {
        val from = indexOf(key)
        val to = indexOf(target)
        if (from < 0 || to < 0 || from == to) return this
        return toMutableList().apply { add(to, removeAt(from)) }
    }

    /** [key] put in this list before [target] (or at the end when [target] is null or not here). */
    fun List<AppKey>.insertedBefore(key: AppKey, target: AppKey?): List<AppKey> {
        val rest = this - key
        val at = target?.let { rest.indexOf(it) }?.takeIf { it >= 0 } ?: rest.size
        return rest.toMutableList().apply { add(at, key) }
    }

    sealed interface Result {
        data class Moved(val panel: AppsPanelConfig, val dock: DockConfig) : Result
        /** The other place is full and the icon was not dropped on one of its icons (nothing to swap with). */
        data object Full : Result
        data object Unchanged : Result
    }

    /**
     * An icon dragged from [from] and released over [to]: on the icon [target], or on the place's empty space
     * ([target] = null).
     *
     * - Same place: reordered ([target] null → to the end).
     * - Other place with room: moved there, before [target] (or at the end).
     * - Other place that is full, dropped on an icon: the two icons swap places.
     * - Other place that is full, dropped on empty space: [Result.Full], nothing changes.
     */
    fun drop(
        panel: AppsPanelConfig,
        dock: DockConfig,
        installed: Set<AppKey>,
        from: IconZone,
        key: AppKey,
        to: IconZone,
        target: AppKey?,
    ): Result {
        if (target == key) return Result.Unchanged
        if (from == to) {
            val list = if (from == IconZone.PANEL) panel.apps else dock.apps
            if (key !in list) return Result.Unchanged
            val visible = list.filter { it in installed }
            val moved = when {
                target != null -> list.placedAt(key, target)
                // Empty space: after the last visible icon (hidden entries behind it keep their order).
                else -> visible.lastOrNull()?.takeIf { it != key }?.let { last -> list.placedAt(key, last) } ?: list
            }
            if (moved == list) return Result.Unchanged
            return if (from == IconZone.PANEL) Result.Moved(panel.copy(apps = moved, initialized = true), dock)
            else Result.Moved(panel, dock.copy(apps = moved, initialized = true))
        }
        val source = if (from == IconZone.PANEL) panel.apps else dock.apps
        val dest = if (to == IconZone.PANEL) panel.apps else dock.apps
        if (key !in source) return Result.Unchanged
        val capacity = if (to == IconZone.PANEL) panel.appSlots else dock.maxApps
        val destVisible = dest.filter { it in installed && it != key }
        val (newSource, newDest) = when {
            // Already in the other place too: it simply leaves this one and lands where it was dropped there.
            key in dest -> (source - key) to dest.insertedBefore(key, target)
            destVisible.size < capacity -> (source - key) to dest.insertedBefore(key, target)
            target != null && target in dest -> {
                // Full: swap. The icon it was dropped on goes to the dragged icon's old slot.
                val swappedSource = if (target in source) source - key else source.map { if (it == key) target else it }
                swappedSource to dest.map { if (it == target) key else it }
            }
            else -> return Result.Full
        }
        val p = if (from == IconZone.PANEL) newSource else newDest
        val d = if (from == IconZone.DOCK) newSource else newDest
        return Result.Moved(panel.copy(apps = p, initialized = true), dock.copy(apps = d, initialized = true))
    }
}
