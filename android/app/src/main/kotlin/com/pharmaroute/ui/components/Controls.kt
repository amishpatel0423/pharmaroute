package com.pharmaroute.ui.components

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType

/** iOS-style switch (green when on). The surrounding row handles the click. */
@Composable
fun PRSwitch(checked: Boolean) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(checkedTrackColor = PRColors.Success, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent),
    )
}

@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Accent.Sky.tint,
                    activeContentColor = PRColors.SkyInk,
                    inactiveContainerColor = PRColors.Surface,
                    inactiveContentColor = PRColors.TextPrimary,
                    activeBorderColor = PRColors.Divider,
                    inactiveBorderColor = PRColors.Divider,
                ),
                icon = {},
            ) {
                Text(label(option), style = PRType.Caption.copy(fontWeight = FontWeight.SemiBold, color = if (option == selected) PRColors.SkyInk else PRColors.TextPrimary))
            }
        }
    }
}

