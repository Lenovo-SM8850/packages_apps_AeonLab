/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.miscellaneous

import android.app.ActivityManager
import android.app.AppGlobals
import android.content.Context
import android.content.Intent
import android.content.pm.IPackageDeleteObserver
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.widget.Toast
import com.android.settings.R
import com.android.settings.spa.SpaActivity.Companion.startSpaActivity
import com.android.settings.spa.app.appinfo.AppInfoSettingsProvider
import com.android.settingslib.applications.AppUtils
import java.util.Locale
import java.util.SortedMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One clone of an app of the current user, or the app itself when it can be cloned (again). */
data class CloneableApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    /** The 1-based number of the clone, or 0 for the app itself. */
    val cloneNumber: Int = 0,
    /** The clone profile that holds the clone. */
    val cloneUser: UserHandle? = null,
    /** The app icon with the clone profile badge, when cloned. */
    val cloneIcon: Drawable? = null,
    /** The label with the clone profile badge label, for accessibility. */
    val cloneLabel: String? = null,
    val cloneLaunchable: Boolean = false,
) {
    val cloned: Boolean
        get() = cloneNumber > 0

    /** Identifies the row of the app or clone. */
    val key: String
        get() = "$packageName#$cloneNumber"

    /** The label, with the number of a clone that is not the first. */
    val numberedLabel: String
        get() = if (cloneNumber > 1) "$label ($cloneNumber)" else label
}

enum class CloneOperation { CREATE, DELETE, DELETE_ALL }

/** [key] is that of the [CloneableApp], or empty for an operation on all clones. */
data class PendingClone(val key: String, val operation: CloneOperation)

/**
 * Creates, opens and deletes app clones in the clone profiles of the current user. Every profile
 * holds at most one clone of an app, whose number is the badge index of the profile plus one.
 *
 * Operations run one at a time in a process scope, so leaving the screen does not abandon a
 * half-finished clone, and the screen shows the running operation again when it is reopened.
 * A clone profile created by a failed operation is removed again; the existing profiles and the
 * other apps in them are only touched by an explicit delete of one clone or of all clones.
 */
object CloneManagerBackend {
    private const val TAG = "CloneManager"
    private const val CLONE_PROFILE_NAME = "cloneUser"
    private const val DELETE_TIMEOUT_MS = 60_000L
    private const val SHORTCUT_ID_PREFIX = "clone:"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _pending = MutableStateFlow<PendingClone?>(null)
    /** The operation that is running, or null. */
    val pending: StateFlow<PendingClone?> = _pending.asStateFlow()

    private val _generation = MutableStateFlow(0)
    /** Changes after every finished operation, so lists can reload. */
    val generation: StateFlow<Int> = _generation.asStateFlow()

    private enum class Failure { RESTRICTED, LIMIT, STORAGE, FAILED }

    /** The clone profiles of the context user by the number of the clones they hold. */
    private fun cloneUsers(context: Context): SortedMap<Int, UserHandle> {
        val um = context.getSystemService(UserManager::class.java) ?: return sortedMapOf()
        return um.getProfiles(context.userId)
            .filter { it.id != context.userId && it.isCloneProfile }
            .associateTo(sortedMapOf()) { it.profileBadge + 1 to it.userHandle }
    }

    /** Whether the context user has a clone profile, which may hold no app. */
    fun hasCloneProfile(context: Context): Boolean = cloneUsers(context).isNotEmpty()

    /** Clones of the installed apps of the context user, and the apps that can be cloned. */
    fun load(context: Context): List<CloneableApp> {
        val pm = context.packageManager
        val cloneable = AppUtils.getCloneableAppList(context).toSet()

        val users = cloneUsers(context)
        val clonedPackages = users.mapValues { (_, user) ->
            pm.getInstalledPackagesAsUser(0, user.identifier).mapTo(HashSet()) { it.packageName }
        }
        val clonePms = users.mapValues { (_, user) ->
            runCatching { context.createContextAsUser(user, 0).packageManager }.getOrNull()
        }
        val canAddProfile = context.getSystemService(UserManager::class.java)
            ?.canAddMoreProfilesToUser(UserManager.USER_TYPE_PROFILE_CLONE, context.userId) == true

        return cloneable
            .flatMap { packageName ->
                val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
                    ?: return@flatMap emptyList()
                val label = info.loadLabel(pm).toString()
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                val clones = users
                    .filter { (number, _) -> packageName in clonedPackages.getValue(number) }
                    .map { (number, user) ->
                        CloneableApp(
                            packageName = packageName,
                            label = label,
                            icon = icon,
                            cloneNumber = number,
                            cloneUser = user,
                            cloneIcon = icon?.let {
                                runCatching { pm.getUserBadgedIcon(it, user) }.getOrNull()
                            },
                            cloneLabel = pm.getUserBadgedLabel(label, user).toString(),
                            cloneLaunchable =
                                clonePms[number]?.getLaunchIntentForPackage(packageName) != null,
                        )
                    }
                // Without any clone the app stays listed, and creating one tells what prevents it.
                if (clones.isEmpty() || clones.size < users.size || canAddProfile) {
                    clones + CloneableApp(packageName = packageName, label = label, icon = icon)
                } else {
                    clones
                }
            }
            .sortedWith(
                compareBy<CloneableApp> { !it.cloned }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
                    .thenBy { it.packageName }
                    .thenBy { it.cloneNumber }
            )
    }

    /** Clones [app] into the first clone profile without it, or into a new one. */
    fun create(context: Context, app: CloneableApp) =
        launchOperation(context, PendingClone(app.key, CloneOperation.CREATE)) { appContext ->
            val failure = installClone(appContext, app.packageName)
            toast(
                appContext,
                when (failure) {
                    null -> appContext.getString(R.string.cloned_app_created_toast_summary, app.label)
                    Failure.RESTRICTED -> appContext.getString(R.string.clone_manager_error_restricted)
                    Failure.LIMIT -> appContext.getString(R.string.clone_manager_error_limit)
                    Failure.STORAGE -> appContext.getString(R.string.clone_manager_error_storage)
                    Failure.FAILED ->
                        appContext.getString(R.string.clone_manager_error_create, app.label)
                },
            )
        }

    /** Uninstalls the clone [app] from its clone profile only. */
    fun delete(context: Context, app: CloneableApp) =
        launchOperation(context, PendingClone(app.key, CloneOperation.DELETE)) { appContext ->
            if (deleteClone(appContext, app)) {
                if (app.cloneNumber == 1) disableHomeShortcut(appContext, app.packageName)
            } else {
                toast(
                    appContext,
                    appContext.getString(R.string.clone_manager_error_delete, app.numberedLabel),
                )
            }
        }

    /** Starts the launcher activity of the clone [app]. */
    fun open(context: Context, app: CloneableApp) =
        open(context, app.packageName, app.numberedLabel, app.cloneNumber)

    /** Starts the launcher activity of a clone of [packageName], named [label] in errors. */
    fun open(context: Context, packageName: String, label: String, cloneNumber: Int = 1) {
        val appContext = context.applicationContext
        scope.launch {
            val opened = runCatching {
                val user = cloneUsers(appContext)[cloneNumber] ?: return@runCatching false
                if (!ensureRunning(appContext, user)) return@runCatching false
                val intent = appContext.createContextAsUser(user, 0).packageManager
                    .getLaunchIntentForPackage(packageName) ?: return@runCatching false
                appContext.startActivityAsUser(
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    user,
                )
                true
            }.onFailure { Log.w(TAG, "Failed to open clone of $packageName", it) }
                .getOrDefault(false)
            if (!opened) {
                toast(appContext, appContext.getString(R.string.clone_manager_error_open, label))
            }
        }
    }

    /** Id of the pinned home screen shortcut that opens the first clone of [packageName]. */
    fun shortcutId(packageName: String) = "$SHORTCUT_ID_PREFIX$packageName"

    /** Whether [packageName] has a first clone, the one home screen shortcuts open. */
    fun isCloneInstalled(context: Context, packageName: String): Boolean =
        cloneUsers(context)[1]?.let { isInstalled(context, packageName, it) } == true

    private fun isInstalled(context: Context, packageName: String, user: UserHandle) =
        runCatching {
            context.createContextAsUser(user, 0).packageManager.getApplicationInfo(packageName, 0)
        }.isSuccess

    /** Disables the pinned home screen shortcut of the first clone of [packageName]. */
    fun disableHomeShortcut(context: Context, packageName: String) {
        runCatching {
            context.getSystemService(ShortcutManager::class.java)
                ?.disableShortcuts(listOf(shortcutId(packageName)))
        }.onFailure { Log.w(TAG, "Failed to disable home shortcut of $packageName", it) }
    }

    private fun disableAllHomeShortcuts(context: Context) {
        runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return@runCatching
            val ids = sm.getShortcuts(ShortcutManager.FLAG_MATCH_PINNED)
                .map { it.id }
                .filter { it.startsWith(SHORTCUT_ID_PREFIX) }
            if (ids.isNotEmpty()) sm.disableShortcuts(ids)
        }.onFailure { Log.w(TAG, "Failed to disable home shortcuts", it) }
    }

    /** Opens the app info page of the clone [app]. */
    fun openAppInfo(context: Context, app: CloneableApp) {
        val user = app.cloneUser ?: return
        context.startSpaActivity(AppInfoSettingsProvider.getRoute(app.packageName, user.identifier))
    }

    /** Opens the app info page of the original [app]. */
    fun openOriginalAppInfo(context: Context, app: CloneableApp) {
        context.startSpaActivity(AppInfoSettingsProvider.getRoute(app.packageName, context.userId))
    }

    /** Removes the clone profiles with every clone and its data. */
    fun deleteAll(context: Context) =
        launchOperation(context, PendingClone("", CloneOperation.DELETE_ALL)) { appContext ->
            // Tries every profile, also after one that could not be removed.
            val left = cloneUsers(appContext).filterValues { !removeProfile(appContext, it) }
            if (1 !in left) disableAllHomeShortcuts(appContext)
            if (left.isNotEmpty()) {
                toast(appContext, appContext.getString(R.string.delete_all_app_clones_failure))
            }
        }

    private fun launchOperation(
        context: Context,
        operation: PendingClone,
        block: suspend (Context) -> Unit,
    ): Boolean {
        if (!_pending.compareAndSet(null, operation)) return false
        val appContext = context.applicationContext
        scope.launch {
            try {
                block(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "Clone ${operation.operation} failed for ${operation.key}", e)
            } finally {
                _pending.value = null
                _generation.value++
            }
        }
        return true
    }

    private fun installClone(context: Context, packageName: String): Failure? {
        val um = context.getSystemService(UserManager::class.java) ?: return Failure.FAILED
        if (um.hasUserRestriction(UserManager.DISALLOW_ADD_CLONE_PROFILE)) {
            return Failure.RESTRICTED
        }
        val existing =
            cloneUsers(context).values.firstOrNull { !isInstalled(context, packageName, it) }
        val created = existing == null
        val user: UserHandle
        if (existing != null) {
            user = existing
        } else {
            if (!um.canAddMoreProfilesToUser(UserManager.USER_TYPE_PROFILE_CLONE, context.userId)) {
                return Failure.LIMIT
            }
            val newUser = try {
                um.createProfile(CLONE_PROFILE_NAME, UserManager.USER_TYPE_PROFILE_CLONE, emptySet())
            } catch (e: UserManager.UserOperationException) {
                Log.w(TAG, "Failed to create clone profile", e)
                return when (e.userOperationResult) {
                    UserManager.USER_OPERATION_ERROR_LOW_STORAGE -> Failure.STORAGE
                    UserManager.USER_OPERATION_ERROR_MAX_USERS -> Failure.LIMIT
                    else -> Failure.FAILED
                }
            }
            user = newUser ?: return Failure.FAILED
        }

        val result = if (ensureRunning(context, user)) {
            try {
                AppGlobals.getPackageManager().installExistingPackageAsUser(
                    packageName,
                    user.identifier,
                    PackageManager.INSTALL_ALL_WHITELIST_RESTRICTED_PERMISSIONS,
                    PackageManager.INSTALL_REASON_USER,
                    null,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to install $packageName in user ${user.identifier}", e)
                PackageManager.INSTALL_FAILED_INTERNAL_ERROR
            }
        } else {
            PackageManager.INSTALL_FAILED_INTERNAL_ERROR
        }
        if (result == PackageManager.INSTALL_SUCCEEDED) return null

        Log.w(TAG, "Installing $packageName in user ${user.identifier} returned $result")
        if (created) removeProfile(context, user)
        return if (result == PackageManager.INSTALL_FAILED_USER_RESTRICTED) {
            Failure.RESTRICTED
        } else {
            Failure.FAILED
        }
    }

    private suspend fun deleteClone(context: Context, app: CloneableApp): Boolean {
        val packageName = app.packageName
        val user = app.cloneUser ?: return false
        val result = CompletableDeferred<Int>()
        context.packageManager.deletePackageAsUser(
            packageName,
            object : IPackageDeleteObserver.Stub() {
                override fun packageDeleted(name: String?, returnCode: Int) {
                    result.complete(returnCode)
                }
            },
            0,
            user.identifier,
        )
        val code = withTimeoutOrNull(DELETE_TIMEOUT_MS) { result.await() }
        if (code != PackageManager.DELETE_SUCCEEDED) {
            Log.w(TAG, "Deleting $packageName from user ${user.identifier} returned $code")
            return false
        }
        // The system removes a clone profile without apps a moment later. Do it before the next
        // operation can install into that profile.
        if (context.packageManager.getInstalledApplicationsAsUser(0, user.identifier)
                .all { it.isSystemApp || it.isUpdatedSystemApp }) {
            removeProfile(context, user)
        }
        return true
    }

    private fun removeProfile(context: Context, user: UserHandle): Boolean =
        runCatching { context.getSystemService(UserManager::class.java)?.removeUser(user) == true }
            .onFailure { Log.w(TAG, "Failed to remove clone profile ${user.identifier}", it) }
            .getOrDefault(false)

    private fun ensureRunning(context: Context, user: UserHandle): Boolean {
        val um = context.getSystemService(UserManager::class.java) ?: return false
        if (um.isUserRunning(user)) return true
        return runCatching {
            context.getSystemService(ActivityManager::class.java)?.startProfile(user) == true
        }.onFailure { Log.w(TAG, "Failed to start clone profile ${user.identifier}", it) }
            .getOrDefault(false)
    }

    private suspend fun toast(context: Context, text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
