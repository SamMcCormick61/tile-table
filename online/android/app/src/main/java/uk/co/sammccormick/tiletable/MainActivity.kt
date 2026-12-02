package uk.co.sammccormick.tiletable

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import uk.co.sammccormick.tiletable.ui.App

class MainActivity : ComponentActivity() {
    private val model: TableModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep the screen on while the app is open: games are short and nobody wants to unlock mid-turn.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) handleLink(intent)
        setContent { App(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    // Invite links: https://tile-table.sammccormick1.workers.dev/t/ABCD
    private fun handleLink(intent: Intent?) {
        val path = intent?.data?.path ?: return
        val code = Regex("^/t/([A-Za-z]{4})/?$").find(path)?.groupValues?.get(1)?.uppercase() ?: return
        model.pendingInvite(code)
    }
}
