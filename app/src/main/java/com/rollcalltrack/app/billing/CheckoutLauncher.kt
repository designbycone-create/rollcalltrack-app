package com.rollcalltrack.app.billing

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

/** Opens Stripe Checkout (rollcalltrack.com/pro/checkout) in Chrome Custom Tabs. Not Play Billing. */
object CheckoutLauncher {
    fun open(context: Context, url: String) {
        require(url.startsWith("https://")) { "Checkout is https only" }
        val uri = Uri.parse(url)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .setColorScheme(CustomTabsIntent.COLOR_SCHEME_LIGHT)
                .build()
                .launchUrl(context, uri)
        } catch (_: ActivityNotFoundException) {
            val view = Intent(Intent.ACTION_VIEW, uri)
            if (context !is Activity) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(view)
        }
    }
}
