package com.filome.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.LocalCalPalette

/**
 * Cal.com signature pill-in-pill segmented control (`nav-pill-group`).
 */
@Composable
fun <T> CalNavPillGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    darkStage: Boolean = false,
) {
    val palette = LocalCalPalette.current
    val trackBg = if (darkStage) Color(0xFF1A1A1A) else palette.surfaceSoft
    val trackBorder = if (darkStage) Color(0x1FFFFFFF) else palette.hairline
    val activeBg = if (darkStage) Color(0xFFFFFFFF) else palette.surfaceElevated
    val activeBorder = if (darkStage) Color.Transparent else palette.hairline
    val activeInk = if (darkStage) Color(0xFF111111) else palette.ink
    val inactiveInk = if (darkStage) Color(0xFFA1A1AA) else palette.muted

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9999.dp))
            .background(trackBg)
            .border(1.dp, trackBorder, RoundedCornerShape(9999.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isActive = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9999.dp))
                    .background(if (isActive) activeBg else Color.Transparent)
                    .then(
                        if (isActive && activeBorder != Color.Transparent) {
                            Modifier.border(1.dp, activeBorder, RoundedCornerShape(9999.dp))
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = CalMediaTextStyles.Caption,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isActive) activeInk else inactiveInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun CalHairlineDivider(
    modifier: Modifier = Modifier,
    soft: Boolean = true,
) {
    val palette = LocalCalPalette.current
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 1.dp,
        color = if (soft) palette.hairlineSoft else palette.hairline,
    )
}

@Composable
fun CalBadgePill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentColor: Color? = null,
    mono: Boolean = false,
) {
    val palette = LocalCalPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor ?: palette.surfaceCard)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = if (mono) CalMediaTextStyles.MonoTime else CalMediaTextStyles.Caption,
            color = contentColor ?: palette.muted,
            maxLines = 1,
        )
    }
}

@Composable
fun CalCircularIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    containerColor: Color? = null,
    borderColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val palette = LocalCalPalette.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor ?: palette.surfaceSoft,
        border = BorderStroke(1.dp, borderColor ?: palette.hairline),
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun CalPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val palette = LocalCalPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) Color(0xFFEF4444) else palette.primary,
            contentColor = if (danger) Color.White else palette.onPrimary,
            disabledContainerColor = palette.hairline,
            disabledContentColor = palette.muted,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    ) {
        Text(
            text = text,
            style = CalMediaTextStyles.Button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CalSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalCalPalette.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, palette.hairline),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = palette.canvas,
            contentColor = palette.ink,
        ),
    ) {
        Text(
            text = text,
            style = CalMediaTextStyles.Button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
