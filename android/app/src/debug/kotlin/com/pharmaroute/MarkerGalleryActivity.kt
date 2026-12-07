package com.pharmaroute

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pharmaroute.map.MarkerKind
import com.pharmaroute.ui.route.MarkerContent
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.PharmaRouteTheme

/** Debug-only: every marker state on a map-like background. `adb shell am start -n com.pharmaroute.debug/com.pharmaroute.MarkerGalleryActivity` */
class MarkerGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            PharmaRouteTheme(darkTheme = dark) {
                Column(
                    Modifier.fillMaxSize().background(if (dark) Color(0xFF1C1C1E) else Color(0xFFF5F5F7)).padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Text("Markers", style = PRType.LargeTitle)
                    listOf(
                        Triple(MarkerKind.NORMAL, "3", false) to "Normal",
                        Triple(MarkerKind.NORMAL, "1", true) to "Next (normal)",
                        Triple(MarkerKind.EMERGENCY, "2", false) to "Emergency",
                        Triple(MarkerKind.EMERGENCY, "1", true) to "Next (emergency)",
                        Triple(MarkerKind.PINNED, "4", false) to "First / Last",
                        Triple(MarkerKind.DELIVERED, "5", false) to "Delivered",
                        Triple(MarkerKind.FAILED, "6", false) to "Failed",
                    ).forEach { (m, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            MarkerContent(m.first, m.second, m.third, pulse = if (m.third) 0.5f else 0f)
                            Text(label, style = PRType.Body)
                        }
                    }
                }
            }
        }
    }
}
