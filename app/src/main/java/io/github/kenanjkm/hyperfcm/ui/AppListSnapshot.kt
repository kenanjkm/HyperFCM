package io.github.kenanjkm.hyperfcm.ui

/**
 * Which group each app is listed in. The groups follow initial and external loads until the user
 * edits something during this visit; after that they stay, so a row never jumps under the finger.
 */
internal class AppListSession {
    private var userEdited = false
    private var grouping: Set<String>? = null

    fun onUserEdit() { userEdited = true }

    /** Packages shown in the "woken" group. */
    fun grouping(allowed: Set<String>): Set<String> {
        val current = grouping
        if (current != null && (userEdited || current == allowed)) return current
        return allowed.toSet().also { grouping = it }
    }
}
