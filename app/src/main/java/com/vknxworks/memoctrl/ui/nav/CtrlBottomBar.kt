package com.vknxworks.memoctrl.ui.nav
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.vknxworks.memoctrl.ui.theme.islandBar

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import com.vknxworks.memoctrl.ui.theme.PulseColors
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vknxworks.memoctrl.ui.theme.CtrlColors

data class TabItem(@StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val BarShape = RoundedCornerShape(22.dp)
private val ItemShape = RoundedCornerShape(16.dp)

/**
 * The Ctrl floating tab bar: 64dp tall, graphite at 92% with a hairline border. The selected tab is an
 * accent block with its icon and name; the others show just their icon.
 */
@Composable
fun CtrlBottomBar(
    items: List<TabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    // Pulse: a floating pill only as wide as its tabs, centred, translucent, with a soft shadow.
    // The 20 dp gutters come from where the bar is placed, not again here: at large text they're room for the
    // selected tab's label.
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .shadow(24.dp, RoundedCornerShape(percent = 50), ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
                .height(60.dp)
                .clip(RoundedCornerShape(percent = 50))
                .islandBar()
                .padding(horizontal = 6.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { i, item ->
                val selected = i == selectedIndex
                val label = stringResource(item.label)
                val bg by animateColorAsState(if (selected) PulseColors.TabFill else CtrlColors.Surface.copy(alpha = 0f), label = "tab-bg")
                val fg by animateColorAsState(if (selected) PulseColors.TabInk else CtrlColors.Muted, label = "tab-fg")
                // The selected tab's label gives way first (big fonts, display size, long translations): the other
                // tabs keep their 48 dp and are never squeezed out of the bar.
                var labelFits by remember(label) { mutableStateOf(true) }
                Row(
                    (if (selected) Modifier.weight(1f, fill = false) else Modifier)
                        .heightIn(min = 48.dp)
                        .widthIn(min = 48.dp)
                        .clip(ItemShape)
                        .background(bg)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = {
                                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(i)
                            },
                        )
                        .semantics { contentDescription = label }
                        .padding(horizontal = if (selected) 18.dp else 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (selected) item.selectedIcon else item.icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                    // The label only when it fits whole (a cut-off label helps nobody); the tab keeps its name for TalkBack.
                    AnimatedVisibility(visible = selected && labelFits, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, softWrap = false,
                                overflow = TextOverflow.Clip, onTextLayout = { if (it.hasVisualOverflow) labelFits = false },
                            )
                        }
                    }
                }
            }
        }
    }
}
