package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.StreamQuality
import com.example.data.TvChannel
import com.example.ui.theme.BrandCoralRed
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.CardSlate
import com.example.ui.theme.CardSlateFocused
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PillSecondaryBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SearchOverlay(
    query: String,
    results: List<TvChannel>,
    onQueryChange: (String) -> Unit,
    onSelectChannel: (TvChannel) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.88f))
            .padding(28.dp)
            .testTag("search_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSlate)
                .border(1.dp, CardBorderSubtle, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.action_search),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                IconButton(onClick = onClose, modifier = Modifier.testTag("search_close_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(stringResource(R.string.search_hint), color = TextMuted)
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary)
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FocusBorderWhite,
                    unfocusedBorderColor = CardBorderSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = EpgProgressBlue
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_input")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = results,
                    key = { it.id },
                    contentType = { "search_channel_row" }
                ) { channel ->
                    OverlaySelectableRow(
                        leading = "${channel.number}",
                        title = channel.name,
                        subtitle = "${channel.showTitle} · ${channel.epgStart} – ${channel.epgEnd}",
                        onClick = { onSelectChannel(channel) }
                    )
                }
            }
        }
    }
}

@Composable
fun ClassicTvOverlay(
    keypadInput: String,
    channels: List<TvChannel>,
    onDigit: (String) -> Unit,
    onClear: () -> Unit,
    onTune: () -> Unit,
    onSelectChannel: (TvChannel) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.88f))
            .padding(24.dp)
            .testTag("classic_tv_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSlate)
                .border(1.dp, CardBorderSubtle, RoundedCornerShape(16.dp))
                .padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Left: Channel Number Keypad
            Column(
                modifier = Modifier.width(210.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.classic_mode_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianBg)
                        .border(1.dp, CardBorderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = keypadInput.ifEmpty { "---" },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFeatureSettings = "tnum",
                            letterSpacing = 4.sp
                        ),
                        color = if (keypadInput.isEmpty()) TextMuted else EpgProgressBlue
                    )
                }
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("C", "0", "OK")
                )
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { key ->
                            KeypadTile(
                                label = key,
                                accent = key == "OK",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    when (key) {
                                        "C" -> onClear()
                                        "OK" -> onTune()
                                        else -> onDigit(key)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Right: Channel Quick List
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.classic_mode_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    IconButton(onClick = onClose, modifier = Modifier.testTag("classic_close_button")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                LazyColumn(
                    modifier = Modifier.height(250.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = channels,
                        key = { it.id },
                        contentType = { "classic_channel_row" }
                    ) { ch ->
                        OverlaySelectableRow(
                            leading = ch.number.toString(),
                            title = ch.name,
                            subtitle = "${ch.qualityTag} · ${ch.showTitle}",
                            onClick = { onSelectChannel(ch) }
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun OverlaySelectableRow(
    leading: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) CardSlateFocused else PillSecondaryBg.copy(alpha = 0.72f))
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = leading,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = EpgProgressBlue,
            modifier = Modifier.width(34.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = TextMuted)
        }
    }
}

@Composable
private fun KeypadTile(
    label: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(100),
        label = "keypad_scale"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (accent) BrandCoralRed else PillSecondaryBg)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(8.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (label == "C") {
            Icon(
                imageVector = Icons.Rounded.Backspace,
                contentDescription = "Clear",
                tint = TextPrimary,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun QualityOptionChip(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) BrandCoralRed else PillSecondaryBg)
            .border(
                width = if (focused) 1.8.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(8.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1
        )
    }
}
