package com.rollcalltrack.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rollcalltrack.app.alerts.AlertNotifier
import com.rollcalltrack.app.billing.parseProActivation
import com.rollcalltrack.app.data.parseItemOpen
import com.rollcalltrack.app.ui.IncomingLink
import com.rollcalltrack.app.ui.RollCallApp

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<IncomingLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertNotifier.ensureChannel(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#152238")),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
        )
        incoming = intent.toLink()
        setContent { RollCallApp(incoming) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent.toLink()
    }

    /**
     * Welcome-page return: rollcalltrack://pro/activate?session_id=cs_...
     * session_id is kept when it looks like a Checkout session; the link
     * still counts without one so Pro can be verified by app_user_id.
     */
    private fun Intent.toLink(): IncomingLink? {
        val raw = data?.toString() ?: return null
        if (action != Intent.ACTION_VIEW) return null
        val activation = parseProActivation(raw)
        if (activation != null) {
            return IncomingLink(url = raw, sessionId = activation.sessionId, nonce = System.nanoTime())
        }
        val item = parseItemOpen(raw) ?: return null
        return IncomingLink(
            url = raw,
            sessionId = null,
            nonce = System.nanoTime(),
            openItemUrl = item.url,
            openItemTitle = item.title,
            openAlerts = item.alerts,
        )
    }
}
