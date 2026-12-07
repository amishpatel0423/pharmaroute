package com.pharmaroute.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing

/** White rounded card separated from the grey background by colour rather than elevation. */
@Composable
fun PRCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    color: Color = PRColors.Surface,
    contentPadding: PaddingValues = PaddingValues(Spacing.l),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(PRShapes.Card)
            .background(color)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

/** Pill-shaped chip for tags such as "3 × 10", "PR" or "Skipped". */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = PRColors.Background,
    contentColor: Color = PRColors.TextPrimary,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(PRShapes.Pill)
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
        Text(text, style = PRType.Caption.copy(fontWeight = FontWeight.SemiBold, color = contentColor))
    }
}

@Composable
fun AccentPill(text: String, accent: Accent, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    Pill(text, modifier, background = accent.tint, contentColor = accent.ink, icon = icon)

/** Full-width filled button in an accent colour (14dp radius, 56dp tall). */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Accent = Accent.Sky,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = PRShapes.Button,
        colors = ButtonDefaults.buttonColors(
            containerColor = accent.color,
            contentColor = accent.onColor,
            disabledContainerColor = PRColors.Divider,
            disabledContentColor = PRColors.TextSecondaryAccessible,
        ),
        elevation = null,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Box(Modifier.size(8.dp))
        }
        Text(text, style = PRType.Button, textAlign = TextAlign.Center)
    }
}

/**
 * Plain text button in the link colour with a 48dp touch target. Set [inline] when it sits in a card
 * so its text lines up with the text above it.
 */
@Composable
fun LinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = PRColors.SkyInk,
    inline: Boolean = false,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = if (inline) PaddingValues(vertical = Spacing.s) else ButtonDefaults.TextButtonContentPadding,
    ) {
        Text(text, style = PRType.Headline.copy(color = color))
    }
}

/** Grey caption above a group of rows, iOS Settings style. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = PRType.Caption.copy(letterSpacing = 0.5.sp),
        modifier = modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.xl, bottom = Spacing.s),
    )
}

/** A single row inside a grouped card (title, optional subtitle and trailing content). */
@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    titleColor: Color = PRColors.TextPrimary,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.l, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = PRType.Body.copy(color = titleColor))
            if (subtitle != null) Text(subtitle, style = PRType.Caption)
        }
        trailing?.invoke(this)
    }
}

@Composable
fun RowDivider(startIndent: Dp = Spacing.l) {
    HorizontalDivider(Modifier.padding(start = startIndent), thickness = 0.5.dp, color = PRColors.Divider)
}

/** Round tinted badge holding an icon, used as a leading element in rows. */
@Composable
fun IconBadge(icon: ImageVector, accent: Accent, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(accent.tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = accent.ink, modifier = Modifier.size(size * 0.56f))
    }
}

/** Friendly, illustration-free empty state. */
@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.xxl, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(title, style = PRType.Title, textAlign = TextAlign.Center)
        Text(message, style = PRType.Body.copy(color = PRColors.TextSecondaryAccessible), textAlign = TextAlign.Center)
        action?.invoke()
    }
}

/** Minimum 48dp square touch target wrapper. */
fun Modifier.minTouchTarget(): Modifier = this.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
