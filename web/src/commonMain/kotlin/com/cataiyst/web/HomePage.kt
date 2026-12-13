package com.cataiyst.web

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.design.FolderGlyph
import com.cataiyst.design.Ui

/**
 * The home list: one row per project, opening into the project shell. The Android home screen's
 * row order is kept (marker, name, last opened, then the project actions), only the container
 * changes from a phone list to a wider desktop page.
 */
@Composable
internal fun HomePage(
    projects: List<ProjectEntry>,
    onOpen: (ProjectEntry) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlugins: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Ui.xl),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The brand is the one place the accent is allowed to be large, as on Android.
            Text(scriptAwareAnnotatedString("Cataiyst"),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.primary,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable { onOpenPlugins() },
                contentAlignment = Alignment.Center,
            ) { WebIconGlyph(WebIcon.Extension, tint = scheme.onSurface) }
            Box(
                Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable { onOpenSettings() },
                contentAlignment = Alignment.Center,
            ) { WebIconGlyph(WebIcon.Settings, tint = scheme.onSurface) }
        }
        projects.forEachIndexed { index, project ->
            // A list enters as a wave, not a dump: each row waits one beat longer than the one
            // above it, exactly the 26ms cadence the phone's lists keep.
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(durationMillis = 180, delayMillis = index * 26)) +
                    slideInVertically(tween(durationMillis = 220, delayMillis = index * 26)) { it / 3 },
            ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerLow)
                    .pressBounce(remember { MutableInteractionSource() })
                    .clickable { onOpen(project) }
                    .padding(start = Ui.l, end = Ui.xs, top = Ui.m, bottom = Ui.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FolderGlyph()
                Box(Modifier.width(Ui.m))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(scriptAwareAnnotatedString(project.name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(scriptAwareAnnotatedString(project.lastOpened), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                Box(
                    Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { onOpenSettings() },
                    contentAlignment = Alignment.Center,
                ) { WebIconGlyph(WebIcon.Settings, glyphSize = 22.dp, tint = scheme.onSurfaceVariant) }
            }
            }
        }
    }
}

/**
 * The placeholder pages behind the home entries. They are honest about being empty rather than
 * drawing a fake list: the web shell's first version has no plugin host or settings store yet.
 */
@Composable
internal fun StubPage(title: String, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(Ui.xl), verticalArrangement = Arrangement.spacedBy(Ui.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(40.dp))
                    .background(scheme.surfaceContainerHigh)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) { WebIconGlyph(WebIcon.Back, tint = scheme.onSurfaceVariant) }
            Text(scriptAwareAnnotatedString(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = Ui.s))
        }
        Text(scriptAwareAnnotatedString("Web 初版尚未接入这一页。"), color = scheme.onSurfaceVariant)
    }
}
