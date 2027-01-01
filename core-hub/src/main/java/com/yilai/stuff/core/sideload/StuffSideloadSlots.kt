package com.yilai.stuff.core.sideload

import android.app.ActivityManager
import android.content.Context

/**
 * The four `SideloadHostActivityN` classes are a process pool, not an app's identity.
 *
 * Sideloaded apps used to own a slot for life, which capped the install count at four and made a
 * shared slot mean a shared class: registry lookups by class, task titles, resume keys and
 * `closeMiniAppTask` all pointed at whichever app came first. Identity now travels in the launch
 * intent ([EXTRA_APP_ID]); a slot is picked when an app is opened, preferring a process that is not
 * hosting another sideloaded app.
 */
object StuffSideloadSlots {
    const val COUNT = 4

    const val EXTRA_APP_ID = "sideload_app_id"
    const val EXTRA_APP_NAME = "sideload_app_name"
    const val EXTRA_ROOT_DIR = "sideload_root_dir"
    const val EXTRA_ENTRY = "sideload_entry"
    const val EXTRA_CAPS = "sideload_caps"

    const val CLASS_PREFIX = "com.yilai.stuff.SideloadHostActivity"

    /** Not a real class: a sideloaded spec has no fixed component, its launch picks one. */
    const val POOLED_CLASS = CLASS_PREFIX

    fun className(slot: Int): String = "$CLASS_PREFIX${slot.coerceIn(0, COUNT - 1)}"

    fun slotOf(className: String?): Int? {
        if (className == null || !className.startsWith(CLASS_PREFIX)) return null
        return className.removePrefix(CLASS_PREFIX).toIntOrNull()?.takeIf { it in 0 until COUNT }
    }

    fun isHostClass(className: String?): Boolean = slotOf(className) != null

    /**
     * Pure slot choice.
     *
     * @param liveTasks slot to hosted app id of every running host task, oldest task first.
     *   A null app id means the task's intent did not say (should not happen; treated as busy).
     */
    internal fun chooseSlot(appId: String, liveTasks: List<Pair<Int, String?>>): Int {
        liveTasks.firstOrNull { it.second == appId }?.let { return it.first }
        val busy = liveTasks.mapNotNullTo(mutableSetOf()) { (slot, hosted) -> if (hosted != appId) slot else null }
        for (slot in 0 until COUNT) if (slot !in busy) return slot
        // Every process is hosting another app: pile onto the oldest task's slot and let that app
        // keep its own WebView in the same process.
        return liveTasks.firstOrNull()?.first ?: 0
    }

    fun pick(context: Context, appId: String): Int {
        val am = context.getSystemService(ActivityManager::class.java) ?: return 0
        val tasks = runCatching { am.appTasks }.getOrDefault(emptyList())
        val live = tasks.mapNotNull { task ->
            val info = task.taskInfo ?: return@mapNotNull null
            val base = info.baseIntent ?: return@mapNotNull null
            val slot = slotOf(base.component?.className) ?: return@mapNotNull null
            Triple(info.taskId, slot, base.getStringExtra(EXTRA_APP_ID))
        }.sortedBy { it.first }
        return chooseSlot(appId, live.map { it.second to it.third })
    }
}
