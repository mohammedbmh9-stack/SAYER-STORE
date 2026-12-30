package com.sayerstore.local

import com.sayerstore.local.data.StoreCacheScheduler
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.sayerstore.local.ui.SayerApp
import com.sayerstore.local.ui.theme.SayerTheme
class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
        StoreCacheScheduler.schedule(applicationContext)
  setContent { SayerTheme { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { SayerApp() } } }
 }
}
