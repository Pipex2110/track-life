package com.lifetrack.app.data

import android.content.Context
import java.security.MessageDigest

/**
 * Owns one Room instance per local account. The historical lifetrack.db is deliberately
 * retained as an unowned legacy store and is never opened for an authenticated account.
 * Instances stay open for the process lifetime so Activity, Service and workers share one
 * Room object and cannot close a database that another component is still using.
 */
object AccountDatabaseProvider {
    const val GUEST_SCOPE_ID = "__lifetrack_guest_local_scope__"
    private const val ACCOUNT_PREFIX = "lifetrack_account_"
    private val lock = Any()
    private val instances = mutableMapOf<String, LifeTrackDatabase>()

    /** New signed-out personal data goes to a fresh guest store, never to unowned legacy history. */
    fun guest(context: Context): LifeTrackDatabase = getOrOpen(context, LifeTrackDatabase.GUEST_NAME)

    /** Opens the preserved, unowned legacy database only for explicit recovery/maintenance. */
    fun legacy(context: Context): LifeTrackDatabase = getOrOpen(context, LifeTrackDatabase.NAME)

    fun forAccount(context: Context, accountId: String): LifeTrackDatabase {
        require(accountId.isNotBlank() && accountId.length <= 512) { "Invalid account identity" }
        return getOrOpen(context, accountDatabaseName(accountId))
    }

    /** Opens existing stores only; retention never creates a database for a missing account. */
    fun existingDatabases(context: Context): List<LifeTrackDatabase> {
        val names = context.applicationContext.databaseList()
            .filter {
                it == LifeTrackDatabase.NAME ||
                    it == LifeTrackDatabase.GUEST_NAME ||
                    it.matches(Regex("lifetrack_account_[a-f0-9]{64}\\.db"))
            }
            .sorted()
        return names.map { getOrOpen(context, it) }
    }

    internal fun accountDatabaseName(accountId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(accountId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$ACCOUNT_PREFIX$digest.db"
    }

    private fun getOrOpen(context: Context, name: String): LifeTrackDatabase = synchronized(lock) {
        instances.getOrPut(name) { LifeTrackDatabase.createNamed(context.applicationContext, name) }
    }

    /** Test-only cleanup; production account data is never deleted by this provider. */
    internal fun deleteForTest(context: Context, accountId: String) = synchronized(lock) {
        val name = accountDatabaseName(accountId)
        instances.remove(name)?.close()
        context.applicationContext.deleteDatabase(name)
        Unit
    }
}
