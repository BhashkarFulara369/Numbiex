package org.numbiex.project

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.numbiex.project.signal.WorkbenchState
import org.numbiex.project.theme.NumbiexColors
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun TopBar(
    isDesktop: Boolean,
    activePage: String,
    state: WorkbenchState,
    onSettings: () -> Unit,
    onCompare: () -> Unit,
    onNotebook: () -> Unit,
    onExport: () -> Unit,
) {
    if (isDesktop) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pageTitle(activePage),
                color = Ink,
                fontSize = NumbiexTypography.Label,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (activePage == "Library" && state.session != null) {
                OutlinedButton(onClick = onCompare) { Text("Compare rules") }
                OutlinedButton(onClick = onExport) { Text("Export") }
            }
            if (activePage == "Library") OutlinedButton(onClick = onNotebook) { Text("Notebook") }
            OutlinedButton(onClick = onSettings) {
                SettingsIcon()
                Spacer(Modifier.width(7.dp))
                Text("Settings")
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pageTitle(activePage),
                    color = Ink,
                    fontSize = NumbiexTypography.Label,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                    SettingsIcon()
                    Spacer(Modifier.width(6.dp))
                    Text("Settings", color = Ink)
                }
            }
            if (activePage == "Library") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.session != null) {
                        OutlinedButton(onClick = onCompare, modifier = Modifier.weight(1f)) { Text("Compare", maxLines = 1) }
                        OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f)) { Text("Export", maxLines = 1) }
                    }
                    OutlinedButton(onClick = onNotebook, modifier = Modifier.weight(1f)) { Text("Notebook", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
internal fun DesktopSidebar(
    activePage: String,
    onNavigate: (String) -> Unit,
) {
    Column(
        Modifier
            .width(158.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandTitle(Modifier.padding(bottom = 10.dp))
        listOf("Home", "Devices", "Library", "Arcade").forEach { page ->
            NavigationButton(page, activePage == page, Modifier.fillMaxWidth()) { onNavigate(page) }
        }
        Spacer(Modifier.weight(1f))
        Text("Signal workbench", color = Muted, fontSize = NumbiexTypography.Caption)
    }
}

@Composable
internal fun MobileNavigation(
    activePage: String,
    onNavigate: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Panel),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("Home", "Devices", "Library", "Arcade").forEach { page ->
            NavigationButton(page, activePage == page, Modifier.weight(1f)) { onNavigate(page) }
        }
    }
}

@Composable
internal fun LibraryTabs(
    section: String,
    onSelect: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Recordings", "Experiments").forEach { item ->
            NavigationButton(item, section == item, Modifier.weight(1f)) { onSelect(item) }
        }
    }
}

internal fun pageTitle(page: String): String =
    when (page) {
        "Library" -> "Library"
        "Devices" -> "Devices"
        "Arcade" -> "Arcade"
        "Settings" -> "Settings"
        else -> "Home"
    }

@Composable
internal fun NavigationButton(
    page: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val motion = !systemPrefersReducedMotion()
    val fill by animateColorAsState(
        if (selected) NumbiexColors.TealWash else NumbiexColors.Surface.copy(alpha = 0f),
        animationSpec = tween(if (motion) 160 else 0),
        label = "navigation fill",
    )
    val borderWidth by animateDpAsState(if (selected) 1.5.dp else 1.dp, tween(if (motion) 160 else 0), label = "navigation border")
    val textColor by animateColorAsState(
        if (selected) NumbiexColors.Teal else NumbiexColors.Muted,
        animationSpec = tween(if (motion) 160 else 0),
        label = "navigation text",
    )
    TextButton(
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(fill)
                .border(
                    borderWidth,
                    if (selected) NumbiexColors.Border else NumbiexColors.Surface.copy(alpha = 0f),
                    RoundedCornerShape(10.dp),
                ),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Text(page, color = textColor, fontSize = NumbiexTypography.Caption, maxLines = 1)
    }
}
