package io.github.tunlezah.shedload

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.tunlezah.shedload.platform.androidShedload

class ShedloadApplication : Application() {
    val shedload by lazy { androidShedload(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val shedload = (application as ShedloadApplication).shedload
        setContent { ShedloadApp(shedload) }
    }
}
