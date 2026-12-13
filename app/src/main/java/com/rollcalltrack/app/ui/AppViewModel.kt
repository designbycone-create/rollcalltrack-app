package com.rollcalltrack.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.alerts.AlertScheduler
import com.rollcalltrack.app.billing.BillingConfig
import com.rollcalltrack.app.billing.EntitlementClient
import com.rollcalltrack.app.billing.EntitlementPolicy
import com.rollcalltrack.app.billing.EntitlementRead
import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.billing.SecureStore
import com.rollcalltrack.app.billing.StatusCheck
import com.rollcalltrack.app.billing.isAppUserId
import com.rollcalltrack.app.billing.isCheckoutEmail
import com.rollcalltrack.app.billing.isCheckoutSessionId
import com.rollcalltrack.app.updates.AppUpdateClient
import com.rollcalltrack.app.updates.SUBSCRIBE_FAILURE
import com.rollcalltrack.app.updates.SubscribeResult
import com.rollcalltrack.app.updates.SubscribeSource
import com.rollcalltrack.app.updates.UpdateCheckPolicy
import com.rollcalltrack.app.updates.normalizeSubscribeEmail
import com.rollcalltrack.app.updates.offerFor
import com.rollcalltrack.app.updates.parseLatestRelease
import com.rollcalltrack.app.updates.prepareSubscribe
import com.rollcalltrack.app.data.Member
import com.rollcalltrack.app.data.PartyFilter
import com.rollcalltrack.app.data.RecordRepository
import com.rollcalltrack.app.data.RollCall
import com.rollcalltrack.app.data.SavedBill
import com.rollcalltrack.app.data.TradeSide
import com.rollcalltrack.app.data.WatchItem
import com.rollcalltrack.app.data.isBillUrl
import com.rollcalltrack.app.data.savedBillFrom
import com.rollcalltrack.app.data.savedBillFromPage
import com.rollcalltrack.app.data.toggleBill as flipBill
import com.rollcalltrack.app.data.toggleWatch
import com.rollcalltrack.app.data.unseenTrades
import com.rollcalltrack.app.data.withLatestVotes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val records = RecordRepository(app.cacheDir.resolve("feeds"))
    private val entitlements = EntitlementClient()
    private val updates = AppUpdateClient()
    private val entitlementGate = Mutex()
    private val started = AtomicBoolean(false)
    private val updateChecked = AtomicBoolean(false)
    private var hydrated = false
    private var awaitingCheckout = false
    private var pendingSessionId: String? = null
    private var baseline: Set<String> = emptySet()
    private var feedGeneration = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    fun onForeground() {
        val first = started.compareAndSet(false, true)
        if (first) checkForUpdate()
        viewModelScope.launch {
            val proNow = entitlementGate.withLock {
                if (first) hydrate() else reloadTracking()
                val force = first || awaitingCheckout
                refreshEntitlement(force = force, sessionId = pendingSessionId)
                if (!first) awaitingCheckout = false
                _state.value.isPro
            }
            if (_state.value.alertsEnabled) AlertScheduler.ensure(getApplication())
            refreshFeeds(force = first || proNow)
        }
    }

    /** Welcome-page return. [link] already has session_id extracted in MainActivity. */
    fun onActivation(link: IncomingLink) {
        if (BuildConfig.PRO_PREUNLOCKED) {
            _state.update { it.copy(isPro = true, showUpgrade = false, banner = "Pro is unlocked.") }
            return
        }
        val session = link.sessionId?.takeIf { isCheckoutSessionId(it) }
        if (session != null) pendingSessionId = session
        viewModelScope.launch {
            entitlementGate.withLock {
                hydrate()
                if (session != null) {
                    withContext(Dispatchers.IO) { store.writeSessionId(session) }
                }
                _state.update { it.copy(banner = "Confirming Pro…", showUpgrade = false) }
                refreshEntitlement(force = true, sessionId = session)
                val pro = _state.value.isPro
                _state.update {
                    it.copy(
                        banner = if (pro) {
                            "Pro is unlocked."
                        } else {
                            "Pro isn't active yet. In Settings, restore with the email from your Stripe receipt."
                        },
                        showUpgrade = false,
                    )
                }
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
        if (BuildConfig.PRO_PREUNLOCKED) return
        _state.update { it.copy(showUpgrade = true, upgradeReason = reason) }
    }

    fun dismissUpgrade() = _state.update { it.copy(showUpgrade = false) }

    fun selectPlan(plan: Plan) = _state.update { it.copy(plan = plan) }

    fun setProEmail(email: String) = _state.update { it.copy(proEmail = email.take(200)) }

    fun setUpdateEmail(email: String) = _state.update {
        it.copy(emailDraft = email.take(200), emailError = null, emailNotice = null)
    }

    fun setNewsletterOptIn(enabled: Boolean) = _state.update {
        it.copy(newsletterOptIn = enabled, emailError = null, emailNotice = null)
    }

    fun skipOnboarding() {
        _state.update { it.copy(showOnboarding = false, emailSubmitting = false, emailError = null) }
        viewModelScope.launch(Dispatchers.IO) { store.markOnboardingEmailSeen() }
    }

    fun submitOnboardingEmail() = submitEmail(SubscribeSource.ONBOARDING)

    fun submitSettingsEmail() = submitEmail(SubscribeSource.SETTINGS)

    fun dismissUpdate() {
        val code = _state.value.updateOffer?.versionCode ?: return
        _state.update { it.copy(updateOffer = null) }
        viewModelScope.launch(Dispatchers.IO) { store.dismissUpdate(code) }
    }

    fun markCheckoutStarted() {
        awaitingCheckout = true
    }

    fun checkoutUrl(plan: Plan): String? {
        _state.update { it.copy(plan = plan) }
        return BillingConfig.checkoutUrl(_state.value.userId, plan, _state.value.proEmail)
    }

    fun restore() {
        val typed = _state.value.proEmail.trim()
        if (typed.isNotEmpty() && !isCheckoutEmail(typed)) {
            _state.update { it.copy(banner = "Enter the email from your Stripe receipt.") }
            return
        }
        val explicitEmail = typed.takeIf { isCheckoutEmail(it) }
        viewModelScope.launch {
            entitlementGate.withLock {
                _state.update { it.copy(restoring = true) }
                refreshEntitlement(force = true, email = explicitEmail, emailOverride = true)
                val pro = _state.value.isPro
                _state.update {
                    it.copy(
                        restoring = false,
                        showUpgrade = if (pro) false else it.showUpgrade,
                        banner = when {
                            pro && explicitEmail != null -> "Purchase restored. Pro is unlocked."
                            pro -> "Pro is unlocked."
                            explicitEmail != null -> "No active Pro subscription was found for that email."
                            else -> "No active subscription is linked to this device yet. Enter the email from your Stripe receipt."
                        },
                    )
                }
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

    fun toggleBill(roll: RollCall) = saveBill(savedBillFrom(roll))

    fun saveBillPage(url: String, title: String) {
        if (!isBillUrl(url)) {
            togglePage(url, title)
            return
        }
        val roll = (_state.value.senate + _state.value.house).firstOrNull { it.url == url }
        if (roll != null) {
            saveBill(savedBillFrom(roll))
            return
        }
        val existing = _state.value.savedBills.firstOrNull { it.url == url || it.key == url }
        if (existing != null) {
            saveBill(existing)
            return
        }
        val created = savedBillFromPage(url, title) ?: return
        saveBill(created)
    }

    fun removeBill(bill: SavedBill) {
        viewModelScope.launch {
            val next = _state.value.savedBills.filterNot { it.key == bill.key }
            withContext(Dispatchers.IO) { store.writeSavedBills(next) }
            _state.update { it.copy(savedBills = next) }
        }
    }

    fun openWatchlist() {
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

    fun toggleAlerts() = setAlertsEnabled(!_state.value.alertsEnabled)

    fun setAlertsEnabled(enabled: Boolean) {
        if (!_state.value.isPro) {
            openUpgrade("Real-time background notifications are part of Pro.")
            return
        }
        viewModelScope.launch {
            if (enabled) seedAlertBaselines()
            withContext(Dispatchers.IO) { store.setAlertsEnabled(enabled) }
            if (enabled) AlertScheduler.enable(getApplication()) else AlertScheduler.disable(getApplication())
            baseline = withContext(Dispatchers.IO) { store.readBaseline() }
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
        val bills = withContext(Dispatchers.IO) { store.readSavedBills() }
        val alerts = withContext(Dispatchers.IO) { store.alertsEnabled() }
        baseline = withContext(Dispatchers.IO) { store.readBaseline() }
        val cached = withContext(Dispatchers.IO) { store.readEntitlement() }
        val email = withContext(Dispatchers.IO) { store.readCheckoutEmail().orEmpty() }
        val session = withContext(Dispatchers.IO) { store.readSessionId() }
        val seenOnboarding = withContext(Dispatchers.IO) { store.hasSeenOnboardingEmail() }
        val subscribed = withContext(Dispatchers.IO) { store.readSubscribedEmail().orEmpty() }
        val newsletter = withContext(Dispatchers.IO) { store.readNewsletterOptIn() }
        if (session != null) pendingSessionId = session
        val optimistic = BuildConfig.PRO_PREUNLOCKED || EntitlementPolicy.offlinePro(cached, System.currentTimeMillis())
        hydrated = true
        _state.update {
            it.copy(
                userId = id,
                watchlist = watch,
                savedBills = bills,
                alertsEnabled = alerts,
                isPro = optimistic,
                proEmail = it.proEmail.ifBlank { email },
                showOnboarding = !seenOnboarding && subscribed.isBlank(),
                subscribedEmail = subscribed,
                newsletterOptIn = newsletter,
                emailDraft = subscribed,
            )
        }
    }

    /**
     * @param emailOverride true on Restore: send [email] only (null checks this device's id).
     * Background checks also send a stored receipt email and the last checkout session.
     */
    private suspend fun refreshEntitlement(
        force: Boolean,
        email: String? = null,
        sessionId: String? = null,
        emailOverride: Boolean = false,
    ) {
        hydrate()
        if (BuildConfig.PRO_PREUNLOCKED) {
            _state.update { it.copy(isPro = true, showUpgrade = false) }
            return
        }
        val now = System.currentTimeMillis()
        val cached = withContext(Dispatchers.IO) { store.readEntitlement() }
        if (!force && !emailOverride && EntitlementPolicy.freshEnough(cached, now)) {
            _state.update { it.copy(isPro = cached?.pro == true) }
            return
        }
        val userId = _state.value.userId
        if (!isAppUserId(userId)) {
            _state.update { it.copy(isPro = EntitlementPolicy.offlinePro(cached, now)) }
            return
        }
        val storedEmail = withContext(Dispatchers.IO) { store.readCheckoutEmail() }
        val storedSession = withContext(Dispatchers.IO) { store.readSessionId() }
        val requestEmail = if (emailOverride) {
            email?.trim()?.takeIf { isCheckoutEmail(it) }
        } else {
            email?.trim()?.takeIf { isCheckoutEmail(it) } ?: storedEmail
        }
        val requestSession = if (emailOverride) {
            sessionId?.trim()?.takeIf { isCheckoutSessionId(it) }
        } else {
            sessionId?.trim()?.takeIf { isCheckoutSessionId(it) }
                ?: pendingSessionId?.takeIf { isCheckoutSessionId(it) }
                ?: storedSession
        }
        if (requestSession != null) pendingSessionId = requestSession
        val result = try {
            withContext(Dispatchers.IO) {
                entitlements.check(userId, requestEmail, requestSession)
            }
        } catch (_: Exception) {
            StatusCheck(EntitlementRead.Unreadable, null)
        }
        when (result.read) {
            EntitlementRead.Pro -> {
                val confirmedEmail = result.details?.email
                    ?: requestEmail?.takeIf { emailOverride && isCheckoutEmail(it) }
                withContext(Dispatchers.IO) {
                    store.writeEntitlement(true, now)
                    if (confirmedEmail != null) store.writeCheckoutEmail(confirmedEmail)
                    if (requestSession != null) store.writeSessionId(requestSession)
                }
                _state.update { current ->
                    val nextEmail = when {
                        confirmedEmail == null -> current.proEmail
                        emailOverride || current.proEmail.isBlank() || current.proEmail == storedEmail -> confirmedEmail
                        else -> current.proEmail
                    }
                    current.copy(isPro = true, proEmail = nextEmail)
                }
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
        val senate = snapshot.senate.ifEmpty { _state.value.senate }
        val house = snapshot.house.ifEmpty { _state.value.house }
        val mergedBills = withLatestVotes(_state.value.savedBills, senate + house)
        if (mergedBills != _state.value.savedBills) {
            withContext(Dispatchers.IO) { store.writeSavedBills(mergedBills) }
        }
        _state.update { current ->
            current.copy(
                loading = false,
                refreshing = false,
                senate = snapshot.senate.ifEmpty { current.senate },
                house = snapshot.house.ifEmpty { current.house },
                trades = snapshot.trades.ifEmpty { current.trades },
                members = snapshot.members.ifEmpty { current.members },
                savedBills = mergedBills,
                fromCache = snapshot.fromCache,
                errors = snapshot.errors,
                unseen = unseen,
            )
        }
    }

    private suspend fun reloadTracking() {
        val watch = withContext(Dispatchers.IO) { store.readWatchlist() }
        val bills = withContext(Dispatchers.IO) { store.readSavedBills() }
        val alerts = withContext(Dispatchers.IO) { store.alertsEnabled() }
        baseline = withContext(Dispatchers.IO) { store.readBaseline() }
        _state.update { it.copy(watchlist = watch, savedBills = bills, alertsEnabled = alerts) }
    }

    private fun saveBill(bill: SavedBill) {
        if (!_state.value.isPro) {
            openUpgrade("Saved bill tracking is part of Pro.")
            return
        }
        viewModelScope.launch {
            val next = flipBill(_state.value.savedBills, bill)
            withContext(Dispatchers.IO) { store.writeSavedBills(next) }
            _state.update { it.copy(savedBills = next) }
        }
    }

    private suspend fun seedAlertBaselines() {
        val votes = _state.value.senate + _state.value.house
        val trades = _state.value.trades
        withContext(Dispatchers.IO) {
            if (trades.isNotEmpty()) {
                store.writeBaseline(trades.map { it.identity() }.toSet())
            }
            if (votes.isNotEmpty()) {
                store.writeVoteBaseline(votes.map { it.url }.toSet())
            }
        }
    }

    private fun submitEmail(source: String) {
        if (_state.value.emailSubmitting) return
        val draft = _state.value.emailDraft
        if (normalizeSubscribeEmail(draft) == null) {
            _state.update { it.copy(emailError = "Enter a valid email address.", emailNotice = null) }
            return
        }
        val request = prepareSubscribe(
            rawEmail = draft,
            appUserId = _state.value.userId,
            appVersion = BuildConfig.VERSION_NAME,
            newsletter = _state.value.newsletterOptIn,
            source = source,
        )
        if (request == null) {
            _state.update {
                it.copy(emailError = "Still preparing this install. Try again in a moment.", emailNotice = null)
            }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    emailSubmitting = true,
                    emailError = null,
                    emailNotice = null,
                    emailDraft = request.email,
                )
            }
            val outcome = try {
                withContext(Dispatchers.IO) { updates.subscribe(request) }
            } catch (_: Exception) {
                SubscribeResult.Failed(SUBSCRIBE_FAILURE)
            }
            when (outcome) {
                SubscribeResult.Ok -> {
                    withContext(Dispatchers.IO) { store.writeSubscription(request.email, request.newsletter) }
                    _state.update { current ->
                        val stillPrompt = source == SubscribeSource.ONBOARDING && current.showOnboarding
                        current.copy(
                            emailSubmitting = false,
                            emailError = null,
                            emailNotice = if (source == SubscribeSource.SETTINGS) "Saved." else null,
                            subscribedEmail = request.email,
                            newsletterOptIn = request.newsletter,
                            emailDraft = request.email,
                            showOnboarding = false,
                            banner = if (stillPrompt) {
                                if (request.newsletter) {
                                    "We'll email you app updates and the weekly newsletter."
                                } else {
                                    "We'll email you when a new version is ready."
                                }
                            } else {
                                current.banner
                            },
                        )
                    }
                }
                is SubscribeResult.Failed -> {
                    _state.update { current ->
                        val showError = current.showOnboarding || source == SubscribeSource.SETTINGS
                        current.copy(
                            emailSubmitting = false,
                            emailError = if (showError) outcome.message else current.emailError,
                        )
                    }
                }
            }
        }
    }

    /** Once per process. A cached response newer than 6 hours is reused, and a failed fetch stays quiet. */
    private fun checkForUpdate() {
        if (!updateChecked.compareAndSet(false, true)) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val dismissed = withContext(Dispatchers.IO) { store.readDismissedUpdateCode() }
            val cached = withContext(Dispatchers.IO) { store.readCachedLatest() }
            val cachedRelease = cached?.second?.let(::parseLatestRelease)
            val fresh = cached != null && !UpdateCheckPolicy.shouldFetch(cached.first, now)
            val release = if (fresh) {
                cachedRelease
            } else {
                val fetched = try {
                    withContext(Dispatchers.IO) { updates.latest() }
                } catch (_: Exception) {
                    null
                }
                if (fetched != null && fetched.code == 200) {
                    val parsed = parseLatestRelease(fetched.body)
                    if (parsed != null) {
                        withContext(Dispatchers.IO) { store.writeCachedLatest(now, fetched.body) }
                        parsed
                    } else {
                        cachedRelease
                    }
                } else {
                    cachedRelease
                }
            }
            val offer = release?.let { offerFor(it, BuildConfig.VERSION_CODE, dismissed) }
            _state.update { it.copy(updateOffer = offer) }
        }
    }
}
