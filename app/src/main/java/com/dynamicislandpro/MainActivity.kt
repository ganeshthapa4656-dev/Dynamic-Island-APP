package com.dynamicislandpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val phonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val bg = Color(0xFF080A10)
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF9B8CFF), background = bg, surface = Color(0xFF171B26))) {
                var running by remember { mutableStateOf(false) }
                var accent by remember { mutableFloatStateOf(0.62f) }
                var pillWidth by remember { mutableFloatStateOf(290f) }
                var duration by remember { mutableFloatStateOf(4f) }
                var showAll by remember { mutableStateOf(true) }
                var showMedia by remember { mutableStateOf(true) }
                var showCalls by remember { mutableStateOf(true) }
                Surface(Modifier.fillMaxSize(), color = bg) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(15.dp)
                    ) {
                        Text("Dynamic Island Pro", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Built for Galaxy S25 Ultra", color = Color(0xFF9BA4B5))
                        Box(Modifier.fillMaxWidth().height(142.dp).background(Color(0xFF151923), RoundedCornerShape(24.dp)), contentAlignment = Alignment.TopCenter) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 12.dp)) {
                                Box(Modifier.width(34.dp).height(34.dp).background(Color.Black, CircleShape))
                                Spacer(Modifier.height(14.dp))
                                Text("Idle camera cutout preview", color = Color.White)
                                Text("Expands for media, calls and notifications", color = Color(0xFF9BA4B5), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(
                            onClick = {
                                if (!Settings.canDrawOverlays(this@MainActivity)) {
                                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                } else {
                                    val intent = Intent(this@MainActivity, IslandOverlayService::class.java)
                                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                                    running = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (running) "Restart island overlay" else "Enable Dynamic Island") }
                        OutlinedButton(onClick = { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Grant notification & media access")
                        }
                        OutlinedButton(onClick = {
                            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
                                phonePermission.launch(Manifest.permission.READ_PHONE_STATE)
                            else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                        }, modifier = Modifier.fillMaxWidth()) { Text("Enable incoming-call detection") }
                        OutlinedButton(onClick = {
                            stopService(Intent(this@MainActivity, IslandOverlayService::class.java)); running = false
                        }, modifier = Modifier.fillMaxWidth()) { Text("Stop island") }

                        Text("Notifications", color = Color.White, fontWeight = FontWeight.SemiBold)
                        SettingSwitch("Show notifications from all apps", showAll) { showAll = it; save("all_notifications", it) }
                        SettingSwitch("Show music and media", showMedia) { showMedia = it; save("media_enabled", it) }
                        SettingSwitch("Show incoming calls", showCalls) { showCalls = it; save("calls_enabled", it) }

                        Text("Appearance", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Expanded width • ${pillWidth.toInt()} dp", color = Color.LightGray)
                        Slider(value = pillWidth, onValueChange = { pillWidth = it; save("pill_width", it) }, valueRange = 220f..340f)
                        Text("Auto-collapse delay • ${duration.toInt()} sec", color = Color.LightGray)
                        Slider(value = duration, onValueChange = { duration = it; save("collapse_seconds", it) }, valueRange = 2f..10f)
                        Text("Accent intensity • ${(accent * 100).toInt()}%", color = Color.LightGray)
                        Slider(value = accent, onValueChange = { accent = it; save("accent_intensity", it) })
                        Text("The island uses Android notification access for app alerts, music sessions, navigation and timer notifications. Some apps hide notification content.", color = Color(0xFF8993A5), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 31)
        }
    }

    private fun save(key: String, value: Any) {
        getSharedPreferences("island_settings", MODE_PRIVATE).edit().apply {
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Float -> putFloat(key, value)
            }
        }.apply()
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color(0xFFE2E5EC), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
