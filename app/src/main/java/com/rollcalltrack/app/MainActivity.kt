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
import com.rollcalltrack.app.ui.IncomingLink
import com.rollcalltrack.app.ui.RollCallApp

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<IncomingLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    private fun Intent.toLink(): IncomingLink? {
        val data = data?.toString() ?: return null
        if (action != Intent.ACTION_VIEW) return null
        return IncomingLink(data, System.nanoTime())
    }
}
