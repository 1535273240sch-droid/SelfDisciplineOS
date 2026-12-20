package com.mistpulse.domain

/**
 * Reconcile only the packages paused by this installation. Persist before applying a restriction
 * and after confirming its removal so interruption cannot silently lose a recovery entry.
 */
internal suspend fun reconcileSuspensions(
    recorded: Set<String>,
    desired: Set<String>,
    isSuspended: (String) -> Boolean?,
    change: (packageName: String, pause: Boolean) -> Unit,
    persist: suspend (Set<String>) -> Unit,
) {
    val owned = recorded.toMutableSet()
    for (pkg in recorded - desired) {
        if (isSuspended(pkg) == true) change(pkg, false)
        if (isSuspended(pkg) != true) {
            owned.remove(pkg)
            persist(owned.toSet())
        }
    }
    for (pkg in desired) {
        // Unknown, removed or already paused by another tool. Do not take ownership of it.
        if (isSuspended(pkg) != false) continue
        if (owned.add(pkg)) persist(owned.toSet())
        change(pkg, true)
        if (isSuspended(pkg) != true) {
            owned.remove(pkg)
            persist(owned.toSet())
        }
    }
}
