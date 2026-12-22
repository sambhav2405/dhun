package com.sambhavjain.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val vm: Vm by viewModels()
    private val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private var allowed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; if (ok) vm.reload() }
            val asked = remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { if (!allowed && !asked.value) { asked.value = true; ask.launch(permission) } }
            App(vm, allowed) { ask.launch(permission) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!BuildConfig.IS_PLAY) Updater.check(this, "dhun", "Dhun.apk")
        val ok = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        if (ok && (!allowed || vm.songs.isEmpty())) vm.reload()
        allowed = ok
    }
}
