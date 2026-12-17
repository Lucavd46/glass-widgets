package com.glass.widgets

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.theme.GlassTheme

// Coquille temporaire — remplacée par la navigation à 5 onglets (agent Studio & App).
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GlassTheme {
                GlassBackdrop {
                    Column(Modifier.statusBarsPadding().padding(20.dp)) {
                        GlassCard { Text("GLASS Widgets") }
                    }
                }
            }
        }
    }
}
