package com.rollcalltrack.app.alerts

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.billing.EntitlementClient
import com.rollcalltrack.app.billing.EntitlementPolicy
import com.rollcalltrack.app.billing.EntitlementRead
import com.rollcalltrack.app.billing.SecureStore
import com.rollcalltrack.app.data.RecordRepository
import com.rollcalltrack.app.data.planBackgroundAlerts
import com.rollcalltrack.app.data.watchedMemberNames

/**
 * Periodic check for new roll calls, STOCK Act filings, and saved-bill updates
 * that match the watchlist. Notifications deep-link back into the record.
 */
class AlertWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = SecureStore(applicationContext)
        if (!store.alertsEnabled()) return Result.success()
        if (!proAllowed(store)) return Result.success()
        val snapshot = try {
            RecordRepository(applicationContext.cacheDir.resolve("feeds"))
                .load(force = true, cacheTtlMs = 0L)
        } catch (_: Exception) {
            return if (runAttemptCount >= 3) Result.success() else Result.retry()
        }
        val votes = snapshot.senate + snapshot.house
        if (votes.isEmpty() && snapshot.trades.isEmpty()) {
            return if (runAttemptCount >= 3) Result.success() else Result.retry()
        }
        val saved = store.readSavedBills()
        val plan = planBackgroundAlerts(
            watchMembers = watchedMemberNames(store.readWatchlist()),
            savedBills = saved,
            votes = votes,
            trades = snapshot.trades,
            seenTrades = store.readBaseline(),
            seenVotes = store.readVoteBaseline(),
        )
        plan.hits.forEach { hit -> AlertNotifier.post(applicationContext, hit) }
        if (snapshot.trades.isNotEmpty()) store.writeBaseline(plan.nextTradeKeys)
        if (votes.isNotEmpty()) store.writeVoteBaseline(plan.nextVoteKeys)
        if (plan.updatedBills != saved) store.writeSavedBills(plan.updatedBills)
        return Result.success()
    }

    private fun proAllowed(store: SecureStore): Boolean {
        if (BuildConfig.PRO_PREUNLOCKED) return true
        val now = System.currentTimeMillis()
        val cached = store.readEntitlement()
        if (EntitlementPolicy.offlinePro(cached, now)) return true
        return try {
            val check = EntitlementClient().check(
                store.getOrCreateUserId(),
                store.readCheckoutEmail(),
                store.readSessionId(),
            )
            when (check.read) {
                EntitlementRead.Pro -> {
                    store.writeEntitlement(true, now)
                    true
                }
                EntitlementRead.NotPro -> {
                    store.writeEntitlement(false, now)
                    false
                }
                EntitlementRead.Unreadable -> false
            }
        } catch (_: Exception) {
            false
        }
    }
}
