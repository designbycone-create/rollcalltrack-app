package com.rollcalltrack.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rollcalltrack.app.BuildConfig
import com.rollcalltrack.app.alerts.AlertNotifier
import com.rollcalltrack.app.billing.CheckoutLauncher
import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.data.ExportFormat
import com.rollcalltrack.app.data.ExportTable
import com.rollcalltrack.app.data.filterTrades
import com.rollcalltrack.app.data.isBillUrl
import com.rollcalltrack.app.data.membersExport
import com.rollcalltrack.app.data.sessionLine
import com.rollcalltrack.app.data.tradesExport
import com.rollcalltrack.app.data.trackingExport
import com.rollcalltrack.app.data.votesExport
import com.rollcalltrack.app.export.ExportFiles
import com.rollcalltrack.app.updates.isAllowedDownloadUrl
import com.rollcalltrack.app.ui.components.CivicBottomBar
import com.rollcalltrack.app.ui.components.CivicHeader
import com.rollcalltrack.app.ui.components.EmailUpdatesCard
import com.rollcalltrack.app.ui.components.OnboardingEmailPrompt
import com.rollcalltrack.app.ui.components.UpdateAvailableBanner
import com.rollcalltrack.app.ui.components.UpgradeSheet
import com.rollcalltrack.app.ui.screens.FoiaScreen
import com.rollcalltrack.app.ui.screens.HomeScreen
import com.rollcalltrack.app.ui.screens.MembersScreen
import com.rollcalltrack.app.ui.screens.MoreScreen
import com.rollcalltrack.app.ui.screens.SearchScreen
import com.rollcalltrack.app.ui.screens.VotesScreen
import com.rollcalltrack.app.ui.screens.WatchScreen
import com.rollcalltrack.app.ui.screens.site
import com.rollcalltrack.app.ui.theme.Civic
import com.rollcalltrack.app.ui.theme.RollCallTheme
import com.rollcalltrack.app.web.SiteWebView
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId

data class IncomingLink(
    val url: String,
    val sessionId: String?,
    val nonce: Long,
    val openItemUrl: String? = null,
    val openItemTitle: String = "",
    val openAlerts: Boolean = false,
)

@Composable
fun RollCallApp(incoming: IncomingLink?, vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) vm.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            vm.onForeground()
        }
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(incoming?.nonce) {
        val link = incoming ?: return@LaunchedEffect
        when {
            link.openAlerts -> vm.openWatchlist()
            !link.openItemUrl.isNullOrBlank() -> vm.openWeb(link.openItemUrl, link.openItemTitle.ifBlank { "Record" })
            else -> vm.onActivation(link)
        }
    }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pendingTest by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            pendingTest = false
            vm.note("Allow notifications to turn on alerts.")
        } else if (pendingTest) {
            pendingTest = false
            AlertNotifier.postTest(context)
            vm.note("Test notification sent.")
        } else {
            vm.setAlertsEnabled(true)
        }
    }
    fun notificationsAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }
    fun enableAlerts() {
        if (!state.isPro) {
            vm.openUpgrade("Real-time background notifications are part of Pro.")
            return
        }
        if (state.alertsEnabled) {
            vm.setAlertsEnabled(false)
            return
        }
        if (!notificationsAllowed()) {
            pendingTest = false
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.setAlertsEnabled(true)
        }
    }
    fun sendTestNotification() {
        if (!state.isPro) {
            vm.openUpgrade("Real-time background notifications are part of Pro.")
            return
        }
        if (!notificationsAllowed()) {
            pendingTest = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            AlertNotifier.postTest(context)
            vm.note("Test notification sent.")
        }
    }
    fun deliver(table: ExportTable, format: ExportFormat) {
        try {
            when (format) {
                ExportFormat.CSV -> ExportFiles.shareCsv(context, table)
                ExportFormat.PDF -> ExportFiles.sharePdf(context, table)
            }
        } catch (_: Exception) {
            vm.note("Couldn't open the share sheet.")
        }
    }
    fun requireExport(block: () -> Unit) {
        if (!state.isPro) vm.openUpgrade("CSV and PDF export are part of Pro.") else block()
    }
    fun exportStamp(): String = LocalDate.now(ZoneId.of("America/New_York")).toString()
    fun exportVotesView(format: ExportFormat) = requireExport {
        val stamp = exportStamp()
        val table = when (state.pill) {
            VotesPill.House -> votesExport(state.house, "House", stamp)
            VotesPill.Senate -> votesExport(state.senate, "Senate", stamp)
            VotesPill.Bills -> votesExport(billRows(state), "Bills", stamp)
            VotesPill.Trades -> tradesExport(
                filterTrades(state.trades, state.tradeSide, state.tradeParty, state.tradeQuery),
                stamp,
            )
        }
        deliver(table, format)
    }
    fun exportMembers(format: ExportFormat) = requireExport {
        deliver(membersExport(state.members, exportStamp()), format)
    }
    fun exportTracking(format: ExportFormat) = requireExport {
        deliver(trackingExport(state.watchlist, state.savedBills, exportStamp()), format)
    }
    val session = sessionLine(
        headerChamber(state).first,
        headerChamber(state).second,
        congressToday(),
    )
    val showChrome = state.web == null
    BackHandler(enabled = state.showOnboarding || state.showUpgrade || state.searchOpen || state.watchOpen || state.web != null) {
        when {
            state.showOnboarding -> vm.skipOnboarding()
            state.showUpgrade -> vm.dismissUpgrade()
            state.web != null -> vm.closeWeb()
            state.searchOpen -> vm.closeSearch()
            state.watchOpen -> vm.closeWatchlist()
        }
    }
    RollCallTheme {
        Box(Modifier.fillMaxSize().background(Civic.Stone)) {
            Column(Modifier.fillMaxSize()) {
                if (showChrome) {
                    Column(Modifier.fillMaxWidth().background(Civic.Navy).statusBarsPadding()) {
                        CivicHeader(
                            session = session,
                            isPro = state.isPro,
                            searchOpen = state.searchOpen,
                            query = state.searchQuery,
                            onQuery = vm::setSearchQuery,
                            onSearch = vm::openSearch,
                            onCloseSearch = vm::closeSearch,
                            onTracking = vm::openWatchlist,
                        )
                    }
                    state.updateOffer?.let { offer ->
                        UpdateAvailableBanner(
                            label = offer.label,
                            onOpen = {
                                if (isAllowedDownloadUrl(offer.downloadUrl)) {
                                    CheckoutLauncher.open(context, offer.downloadUrl)
                                }
                            },
                            onDismiss = vm::dismissUpdate,
                        )
                    }
                    if (state.refreshing) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Civic.Gold, trackColor = Civic.Navy)
                    }
                    state.banner?.let { message ->
                        Text(
                            message,
                            color = Civic.Navy,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFFFF8E8))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .clickable { vm.dismissBanner() },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    when {
                        state.web != null -> SiteWebView(
                            url = state.web!!.url,
                            title = state.web!!.title,
                            saved = state.tracks(state.web!!.url),
                            onBack = vm::closeWeb,
                            onSave = {
                                val dest = state.web ?: return@SiteWebView
                                if (isBillUrl(dest.url)) vm.saveBillPage(dest.url, dest.title)
                                else vm.togglePage(dest.url, dest.title)
                            },
                        )
                        state.watchOpen -> WatchScreen(
                            isPro = state.isPro,
                            items = state.watchlist,
                            bills = state.savedBills,
                            onOpen = vm::openWeb,
                            onRemove = vm::removeWatch,
                            onRemoveBill = vm::removeBill,
                            onUpgrade = { vm.openUpgrade("Saved bills and the watchlist are part of Pro.") },
                            onExportCsv = { exportTracking(ExportFormat.CSV) },
                            onExportPdf = { exportTracking(ExportFormat.PDF) },
                        )
                        state.searchOpen -> SearchScreen(
                            state,
                            onOpen = vm::openWeb,
                            onWebSearch = {
                                val q = URLEncoder.encode(state.searchQuery, "UTF-8")
                                vm.openWeb(site("/search?q=$q"), "Search")
                            },
                        )
                        else -> when (state.tab) {
                            MainTab.Home -> HomeScreen(
                                state = state,
                                onOpen = vm::openWeb,
                                onSave = vm::toggleVote,
                                onTracking = vm::openWatchlist,
                                onAlerts = { vm.selectTab(MainTab.More) },
                                onExport = { vm.selectTab(MainTab.Votes) },
                            )
                            MainTab.Votes -> VotesScreen(
                                state = state,
                                onPill = vm::selectPill,
                                onOpen = vm::openWeb,
                                onSaveVote = vm::toggleVote,
                                onSaveMember = { member -> vm.toggleMember(member) },
                                onTradeSide = vm::setTradeSide,
                                onTradeParty = vm::setTradeParty,
                                onTradeQuery = vm::setTradeQuery,
                                onToggleAlerts = { enableAlerts() },
                                onSeeTrades = { vm.selectPill(VotesPill.Trades) },
                                onSaveBill = vm::toggleBill,
                                onExportCsv = { exportVotesView(ExportFormat.CSV) },
                                onExportPdf = { exportVotesView(ExportFormat.PDF) },
                            )
                            MainTab.Members -> MembersScreen(
                                state = state,
                                onOpen = vm::openWeb,
                                onSave = vm::toggleMember,
                                onExportCsv = { exportMembers(ExportFormat.CSV) },
                                onExportPdf = { exportMembers(ExportFormat.PDF) },
                            )
                            MainTab.Foia -> FoiaScreen { vm.openWeb(site("/foia"), "FOIA") }
                            MainTab.More -> MoreScreen(
                                state = state,
                                onUpgrade = { vm.openUpgrade(null) },
                                onRestore = vm::restore,
                                onProEmail = vm::setProEmail,
                                onWatchlist = vm::openWatchlist,
                                onAbout = { vm.openWeb(site("/about"), "About") },
                                onPrivacy = { vm.openWeb(site("/privacy"), "Privacy") },
                                onTerms = { vm.openWeb(site("/terms"), "Terms") },
                                onMethodology = { vm.openWeb(site("/methodology"), "Methodology") },
                                onCopyId = {
                                    if (state.userId.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(state.userId))
                                        vm.note("Device ID copied.")
                                    }
                                },
                                onToggleAlerts = { enableAlerts() },
                                onTestNotification = { sendTestNotification() },
                                onExport = {
                                    if (!state.isPro) vm.openUpgrade("CSV and PDF export are part of Pro.")
                                    else vm.selectTab(MainTab.Votes)
                                },
                                emailUpdates = {
                                    EmailUpdatesCard(
                                        email = state.emailDraft,
                                        newsletter = state.newsletterOptIn,
                                        subscribedEmail = state.subscribedEmail,
                                        submitting = state.emailSubmitting,
                                        error = state.emailError,
                                        notice = state.emailNotice,
                                        onEmail = vm::setUpdateEmail,
                                        onNewsletter = vm::setNewsletterOptIn,
                                        onSave = vm::submitSettingsEmail,
                                    )
                                },
                            )
                        }
                    }
                }
                if (showChrome && !state.searchOpen && !state.watchOpen) {
                    Column(Modifier.navigationBarsPadding()) {
                        CivicBottomBar(state.tab, vm::selectTab)
                    }
                }
            }
            if (state.showOnboarding) {
                OnboardingEmailPrompt(
                    email = state.emailDraft,
                    newsletter = state.newsletterOptIn,
                    submitting = state.emailSubmitting,
                    error = state.emailError,
                    onEmail = vm::setUpdateEmail,
                    onNewsletter = vm::setNewsletterOptIn,
                    onSubmit = vm::submitOnboardingEmail,
                    onSkip = vm::skipOnboarding,
                )
            }
            UpgradeSheet(
                visible = state.showUpgrade,
                plan = state.plan,
                restoreEmail = state.proEmail,
                restoring = state.restoring,
                note = state.banner,
                reason = state.upgradeReason,
                onSelect = vm::selectPlan,
                onRestoreEmail = vm::setProEmail,
                onCheckout = { plan -> openCheckout(vm, context, plan) },
                onRestore = vm::restore,
                onDismiss = vm::dismissUpgrade,
                onTerms = { vm.openWeb(site("/terms"), "Terms") },
                onPrivacy = { vm.openWeb(site("/privacy"), "Privacy") },
            )
        }
    }
}

private fun openCheckout(vm: AppViewModel, context: Context, plan: Plan) {
    if (BuildConfig.PRO_PREUNLOCKED) return
    val url = vm.checkoutUrl(plan)
    if (url == null) {
        vm.note("Checkout needs a moment. Try again.")
    } else {
        vm.markCheckoutStarted()
        vm.dismissUpgrade()
        CheckoutLauncher.open(context, url)
    }
}
