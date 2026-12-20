package com.mistpulse.constraint

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import com.mistpulse.data.local.dao.SettingsDao
import com.mistpulse.domain.lockedAt
import com.mistpulse.domain.reconcileSuspensions
import com.topjohnwu.superuser.Shell
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class EntertainmentApp(val name: String, val packageName: String)

private val packageNamePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")

fun String.decodePackages(): Set<String> = runCatching {
    val array = JSONArray(this)
    (0 until array.length()).map { array.optString(it) }.filter { it.matches(packageNamePattern) }.toSet()
}.getOrDefault(emptySet())

fun Set<String>.encodePackages(): String = JSONArray(sorted()).toString()

/** No QUERY_ALL_PACKAGES. Only installed, launchable entertainment apps are eligible. */
@Suppress("DEPRECATION")
fun Context.entertainmentApps(): List<EntertainmentApp> {
    val pm = packageManager
    val protected = listOf(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
        Intent(Intent.ACTION_SENDTO, Uri.parse("sms:")),
        Intent(AlarmClock.ACTION_SET_ALARM),
        Intent(AlarmClock.ACTION_SHOW_ALARMS),
    ).flatMap { intent -> pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName } }
        .toSet() + packageName
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val categories = setOf(ApplicationInfo.CATEGORY_GAME, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO)
    return pm.queryIntentActivities(launcher, PackageManager.MATCH_DISABLED_COMPONENTS)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { app ->
            app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 &&
                app.enabled && app.packageName !in protected && app.packageName.matches(packageNamePattern) &&
                (app.category in categories || app.flags and ApplicationInfo.FLAG_IS_GAME != 0)
        }
        .map { EntertainmentApp(it.loadLabel(pm).toString(), it.packageName) }
        .sortedBy { it.name }
}

/**
 * Root is never requested before an explicit opt-in. The recovery ledger is distinct from the
 * user's selection. Packages that were already suspended are never adopted or unsuspended.
 */
class RootLockController(private val context: Context, private val settings: SettingsDao) {
    private val mutex = Mutex()
    val supportedUser get() = Process.myUserHandle() == UserHandle.getUserHandleForUid(0)

    suspend fun requestAuthorization(): Boolean = withContext(Dispatchers.IO) {
        if (!supportedUser) return@withContext false
        runCatching {
            val cached = Shell.getCachedShell()
            if (cached != null && !cached.isRoot) cached.close()
            Shell.getShell().isRoot
        }.getOrDefault(false)
    }

    suspend fun reconcile(now: ZonedDateTime, exact: Boolean) = mutex.withLock {
        val cfg = settings.read() ?: return@withLock
        val applied = cfg.appliedPackagesJson.decodePackages()
        if (!cfg.rootAuthorized || !supportedUser) return@withLock
        val selected = cfg.suspendedPackagesJson.decodePackages()
        val target = if (cfg.lockedAt(now) && cfg.enableRootHardLock && exact && selected.isNotEmpty()) {
            selected.intersect(context.entertainmentApps().map { it.packageName }.toSet())
        } else emptySet()
        if (target.isEmpty() && applied.isEmpty()) return@withLock
        val shell = runCatching { Shell.getShell() }.getOrNull()
        if (shell == null || !shell.isRoot) {
            settings.change { it.copy(rootAuthorized = false) }
            return@withLock
        }

        fun suspended(pkg: String): Boolean? = try {
            context.packageManager.isPackageSuspended(pkg)
        } catch (_: PackageManager.NameNotFoundException) { null }

        fun setSuspended(pkg: String, value: Boolean) {
            require(pkg.matches(packageNamePattern))
            val action = if (value) "suspend" else "unsuspend"
            shell.newJob().add("pm $action --user 0 $pkg").exec()
        }

        reconcileSuspensions(applied, target, ::suspended, ::setSuspended) { ledger ->
            settings.change { it.copy(appliedPackagesJson = ledger.encodePackages()) }
        }
    }
}
