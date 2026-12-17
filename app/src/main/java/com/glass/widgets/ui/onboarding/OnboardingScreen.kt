package com.glass.widgets.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glass.widgets.R
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.glass
import com.glass.widgets.core.ui.theme.Glass
import androidx.compose.foundation.shape.RoundedCornerShape

private data class Page(val icon: ImageVector, val title: Int, val body: Int)

private val pages = listOf(
    Page(Icons.Filled.Widgets, R.string.ui_onb_1_title, R.string.ui_onb_1_body),
    Page(Icons.Filled.Palette, R.string.ui_onb_2_title, R.string.ui_onb_2_body),
    Page(Icons.Filled.AutoAwesome, R.string.ui_onb_3_title, R.string.ui_onb_3_body),
)

/** Courte présentation au premier lancement (3 écrans, passable à tout moment, aucun glissement requis). */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val t = Glass.tokens
    var index by rememberSaveable { mutableIntStateOf(0) }
    val last = index == pages.lastIndex
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!last) GlassButton(stringResource(R.string.ui_onb_skip), onFinish, primary = false)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    if (t.reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                    else fadeIn(tween(260)) togetherWith fadeOut(tween(180))
                },
                label = "onboarding",
            ) { i ->
                val p = pages[i]
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(132.dp).glass(CircleShape, t.glassFillStrong, t.rimLight, t.rimDark, 20.dp),
                        contentAlignment = Alignment.Center,
                    ) { Icon(p.icon, null, tint = t.accent, modifier = Modifier.size(64.dp)) }
                    Spacer(Modifier.height(32.dp))
                    Text(stringResource(p.title), style = MaterialTheme.typography.headlineLarge, color = t.onGlass,
                        textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(p.body), style = MaterialTheme.typography.bodyLarge, color = t.onGlassSecondary, textAlign = TextAlign.Center)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp).semantics(mergeDescendants = true) { contentDescription = "Page ${index + 1} sur ${pages.size}" },
            horizontalArrangement = Arrangement.Center,
        ) {
            pages.indices.forEach { i ->
                Box(
                    Modifier.padding(4.dp).height(8.dp).width(if (i == index) 26.dp else 8.dp).clip(RoundedCornerShape(50))
                        .background(if (i == index) t.accent else t.onGlassSecondary.copy(alpha = 0.4f))
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (index > 0) GlassButton(stringResource(R.string.ui_onb_prev), { index-- }, Modifier.weight(1f), primary = false)
            GlassButton(
                stringResource(if (last) R.string.ui_onb_start else R.string.ui_onb_next),
                { if (last) onFinish() else index++ },
                Modifier.weight(1f),
            )
        }
    }
}
