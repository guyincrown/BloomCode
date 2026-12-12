package com.bloomcode.ide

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
        RpcManager.initialize(this)
        RpcManager.post(com.bloomcode.ide.rpc.IdeEvent.AppOpened)
        setContent {
            val settings by vm.settings.collectAsState()
            BloomTheme(settings) { AppRoot(vm) }
        }
    }

    override fun onStart() { super.onStart(); RpcManager.onForeground(this) }
    override fun onStop() { RpcManager.onBackground(); vm.saveAll(); super.onStop() }
    override fun onDestroy() { if (isFinishing) RpcManager.shutdown(); super.onDestroy() }
}
