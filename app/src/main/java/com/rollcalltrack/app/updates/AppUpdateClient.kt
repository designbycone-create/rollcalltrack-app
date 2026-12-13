package com.rollcalltrack.app.updates

import com.rollcalltrack.app.billing.BillingConfig
import com.rollcalltrack.app.billing.HttpResult
import com.rollcalltrack.app.billing.HttpsClient

/** Network calls for update alerts. Checkout and Pro status stay on [com.rollcalltrack.app.billing.EntitlementClient]. */
class AppUpdateClient(
    private val http: HttpsClient = HttpsClient(),
) {
    fun subscribe(request: SubscribeRequest): SubscribeResult {
        val call = describeSubscribeCall(
            request = request,
            origin = BillingConfig.siteOrigin,
            userAgent = BillingConfig.userAgent,
        )
        val response = http.postJson(call.url, call.body, call.userAgent)
        return interpretSubscribe(response.code, response.body)
    }

    fun latest(): HttpResult {
        val call = describeLatestCall(BillingConfig.siteOrigin, BillingConfig.userAgent)
        return http.get(call.url)
    }
}
