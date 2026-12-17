package com.bloomcode.ide

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.ui.AppRoot
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.theme.BloomTheme

class MainActivity : ComponentActivity() {
    private val vm: IdeViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleHubIntent(intent)
        handleImportIntent(intent)
        RpcManager.initialize(this)
        RpcManager.post(com.bloomcode.ide.rpc.IdeEvent.AppOpened)
        setContent {
            val settings by vm.settings.collectAsState()
            BloomTheme(settings) { AppRoot(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleHubIntent(intent); handleImportIntent(intent); if (hasWindowFocus()) takeImport() }

    private var wantImport = false

    /** The Import button (floating or in the notification) brings the user back to read ChatGPT's reply from the clipboard. */
    private fun handleImportIntent(i: Intent?) {
        if (i?.action == com.bloomcode.ide.ai.HandoffService.ACTION_IMPORT_ZIP) { i?.action = null; com.bloomcode.ide.ai.HandoffBus.chooseZip(this) }
        if (i?.action == com.bloomcode.ide.ai.HandoffService.ACTION_IMPORT) { wantImport = true; i?.action = null }
    }
    private fun takeImport() { if (wantImport) { wantImport = false; com.bloomcode.ide.ai.HandoffBus.take(this) } }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) takeImport() }

    /** A notification tap asks to open a Hub section (and maybe a repo and a run). */
    private fun handleHubIntent(i: Intent?) {
        val section = i?.getStringExtra("hub_section") ?: return
        com.bloomcode.ide.hub.HubNav.request.value = com.bloomcode.ide.hub.NavRequest(
            section, i.getStringExtra("hub_repo"), i.getLongExtra("hub_run", 0L).takeIf { it != 0L })
        i.removeExtra("hub_section")
    }

    override fun onStart() { super.onStart(); com.bloomcode.ide.rpc.IdleService.stop(this); RpcManager.onForeground(this) }
    override fun onStop() {
        RpcManager.onBackground(); vm.saveAll()
        com.bloomcode.ide.data.BackupWorker.schedule(this)
        val r = vm.c.settings.rpc
        if (r.enabled && r.keepIdleInBackground && !isChangingConfigurations) com.bloomcode.ide.rpc.IdleService.start(this)
        super.onStop()
    }
    override fun onDestroy() { if (isFinishing && !com.bloomcode.ide.rpc.IdleService.running) RpcManager.shutdown(); super.onDestroy() }
}
