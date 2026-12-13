package com.rollcalltrack.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rollcalltrack.app.billing.BillingConfig
import com.rollcalltrack.app.billing.EntitlementClient
import com.rollcalltrack.app.billing.EntitlementPolicy
import com.rollcalltrack.app.billing.EntitlementRead
import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.billing.Redemption
import com.rollcalltrack.app.billing.SecureStore
import com.rollcalltrack.app.billing.parseRedemption
import com.rollcalltrack.app.data.Member
import com.rollcalltrack.app.data.PartyFilter
import com.rollcalltrack.app.data.RecordRepository
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.TradeSide
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.toggleWatch
import com.rollcalltrack.app.data.unseenTrades
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val records = RecordRepository(app.cacheDir.resolve("feeds"))
    private val entitlements = EntitlementClient()
    private val started = AtomicBoolean(false)
    private var hydrated = false
    private var awaitingCheckout = false
    private var baseline: Set<String> = emptySet()
    private var feedGeneration = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    fun onForeground() {
        val first = started.compareAndSet(false, true)
        viewModelScope.launch {
            if (first) {
                hydrate()
                refreshEntitlement(force = true)
                refreshFeeds(force = true)
            } else {
                refreshEntitlement(force = awaitingCheckout)
                awaitingCheckout = false
                refreshFeeds(force = _state.value.isPro)
            }
        }
    }

    fun onRedemption(url: String) {
        val parsed = parseRedemption(url) ?: return
        viewModelScope.launch {
            hydrate()
            _state.update { it.copy(banner = "Checking the purchase for this device…") }
            refreshEntitlement(force = true, redemption = parsed)
            val pro = _state.value.isPro
            _state.update {
                it.copy(
                    banner = if (pro) {
                        "Pro is active on this device."
                    } else {
                        "That link opened the app. No active Pro subscription is linked to this device yet."
                    },
                    showUpgrade = !pro,
                )
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _state.update { it.copy(tab = tab, searchOpen = false, watchOpen = false, web = null) }
    }

    fun selectPill(pill: VotesPill) {
        _state.update { it.copy(pill = pill, tab = MainTab.Votes) }
        if (pill == VotesPill.Trades) acknowledgeAlerts()
    }

    fun openSearch() = _state.update { it.copy(searchOpen = true, searchQuery = "", web = null, watchOpen = false) }

    fun closeSearch() = _state.update { it.copy(searchOpen = false, searchQuery = "") }

    fun setSearchQuery(query: String) = _state.update { it.copy(searchQuery = query) }

    fun openWeb(url: String, title: String) {
        if (!url.startsWith("https://rollcalltrack.com")) return
        _state.update { it.copy(web = WebDest(url, title), searchOpen = false, showUpgrade = false, watchOpen = false) }
    }

    fun closeWeb() = _state.update { it.copy(web = null) }

    fun openUpgrade(reason: String? = null) {
        _state.update { it.copy(showUpgrade = true, upgradeReason = reason) }
    }

    fun dismissUpgrade() = _state.update { it.copy(showUpgrade = false) }

    fun selectPlan(plan: Plan) = _state.update { it.copy(plan = plan) }

    fun markCheckoutStarted() {
        awaitingCheckout = true
    }

    fun checkoutUrl(): String? = BillingConfig.purchaseUrl(_state.value.userId, _state.value.plan)

    fun restore() {
        viewModelScope.launch {
            _state.update { it.copy(restoring = true) }
            refreshEntitlement(force = true)
            val pro = _state.value.isPro
            _state.update {
                it.copy(
                    restoring = false,
                    banner = if (pro) {
                        "Pro is active on this device."
                    } else {
                        "No active subscription is linked to this device yet. Open the redemption link in your receipt email and it will return here."
                    },
                )
            }
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    fun toggleVote(roll: RollCall) = toggleSaved(
        WatchItem("vote", roll.url, roll.title, roll.meta, roll.url),
    )

    fun toggleMember(member: Member) = toggleSaved(
        WatchItem("member", member.url, member.name, member.detail, member.url),
    )

    fun togglePage(url: String, title: String) = toggleSaved(
        WatchItem("page", url, title, "Saved page", url),
    )

    fun openWatchlist() {
        if (!_state.value.isPro) {
            openUpgrade("Saved reps and bills are part of Pro.")
            return
        }
        _state.update { it.copy(watchOpen = true, web = null, searchOpen = false) }
    }

    fun closeWatchlist() = _state.update { it.copy(watchOpen = false) }

    fun removeWatch(item: WatchItem) {
        viewModelScope.launch {
            val next = _state.value.watchlist.filterNot { it.key == item.key }
            withContext(Dispatchers.IO) { store.writeWatchlist(next) }
            _state.update { it.copy(watchlist = next) }
        }
    }

    fun setTradeSide(side: TradeSide) = gateFilters { _state.update { it.copy(tradeSide = side) } }

    fun setTradeParty(party: PartyFilter) = gateFilters { _state.update { it.copy(tradeParty = party) } }

    fun setTradeQuery(query: String) = gateFilters { _state.update { it.copy(tradeQuery = query) } }

    fun toggleAlerts() {
        if (!_state.value.isPro) {
            openUpgrade("Trade alerts and advanced filters are part of Pro.")
            return
        }
        viewModelScope.launch {
            val enabled = !_state.value.alertsEnabled
            if (enabled) {
                baseline = _state.value.trades.map { it.identity() }.toSet()
                withContext(Dispatchers.IO) { store.writeBaseline(baseline) }
            }
            withContext(Dispatchers.IO) { store.setAlertsEnabled(enabled) }
            _state.update { it.copy(alertsEnabled = enabled, unseen = if (enabled) emptyList() else it.unseen) }
        }
    }

    fun acknowledgeAlerts() {
        if (!_state.value.isPro || !_state.value.alertsEnabled) return
        viewModelScope.launch {
            baseline = _state.value.trades.map { it.identity() }.toSet()
            withContext(Dispatchers.IO) { store.writeBaseline(baseline) }
            _state.update { it.copy(unseen = emptyList()) }
        }
    }

    fun note(message: String) = _state.update { it.copy(banner = message) }

    private fun gateFilters(block: () -> Unit) {
        if (!_state.value.isPro) {
            openUpgrade("Trade alerts and advanced filters are part of Pro.")
        } else {
            block()
        }
    }

    private fun toggleSaved(item: WatchItem) {
        if (!_state.value.isPro) {
            openUpgrade("Saved reps and bills are part of Pro.")
            return
        }
        viewModelScope.launch {
            val next = toggleWatch(_state.value.watchlist, item)
            withContext(Dispatchers.IO) { store.writeWatchlist(next) }
            _state.update { it.copy(watchlist = next) }
        }
    }

    private suspend fun hydrate() {
        if (hydrated && _state.value.userId.isNotBlank()) return
        val id = withContext(Dispatchers.IO) { store.getOrCreateUserId() }
        val watch = withContext(Dispatchers.IO) { store.readWatchlist() }
        val alerts = withContext(Dispatchers.IO) { store.alertsEnabled() }
        baseline = withContext(Dispatchers.IO) { store.readBaseline() }
        val cached = withContext(Dispatchers.IO) { store.readEntitlement() }
        val optimistic = EntitlementPolicy.offlinePro(cached, System.currentTimeMillis())
        hydrated = true
        _state.update { it.copy(userId = id, watchlist = watch, alertsEnabled = alerts, isPro = optimistic) }
    }

    private suspend fun refreshEntitlement(force: Boolean, redemption: Redemption? = null) {
        hydrate()
        val now = System.currentTimeMillis()
        val cached = withContext(Dispatchers.IO) { store.readEntitlement() }
        if (!force && redemption == null && EntitlementPolicy.freshEnough(cached, now)) {
            _state.update { it.copy(isPro = cached?.pro == true) }
            return
        }
        val userId = _state.value.userId
        val read = try {
            withContext(Dispatchers.IO) {
                entitlements.check(userId, redemption?.token, redemption?.redeemUrl)
            }
        } catch (_: Exception) {
            EntitlementRead.Unreadable
        }
        when (read) {
            EntitlementRead.Pro -> {
                withContext(Dispatchers.IO) { store.writeEntitlement(true, now) }
                _state.update { it.copy(isPro = true) }
            }
            EntitlementRead.NotPro -> {
                withContext(Dispatchers.IO) { store.writeEntitlement(false, now) }
                _state.update { it.copy(isPro = false) }
            }
            EntitlementRead.Unreadable -> {
                _state.update { it.copy(isPro = EntitlementPolicy.offlinePro(cached, now)) }
            }
        }
    }

    private suspend fun refreshFeeds(force: Boolean) {
        val generation = ++feedGeneration
        _state.update { it.copy(refreshing = true, loading = it.senate.isEmpty() && it.house.isEmpty()) }
        val ttl = if (_state.value.isPro) RecordRepository.PRO_TTL_MS else RecordRepository.FREE_TTL_MS
        val snapshot = try {
            records.load(force = force, cacheTtlMs = ttl)
        } catch (_: Exception) {
            if (generation != feedGeneration) return
            _state.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    errors = listOf("The record is temporarily unavailable."),
                )
            }
            return
        }
        if (generation != feedGeneration) return
        val pro = _state.value.isPro
        val alerts = _state.value.alertsEnabled
        val unseen = if (pro && alerts) unseenTrades(baseline, snapshot.trades) else emptyList()
        _state.update { current ->
            current.copy(
                loading = false,
                refreshing = false,
                senate = snapshot.senate.ifEmpty { current.senate },
                house = snapshot.house.ifEmpty { current.house },
                trades = snapshot.trades.ifEmpty { current.trades },
                members = snapshot.members.ifEmpty { current.members },
                fromCache = snapshot.fromCache,
                errors = snapshot.errors,
                unseen = unseen,
            )
        }
    }
}
