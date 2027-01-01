package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.TopNavTab
import com.example.ui.theme.BrandCoralRed
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.CardSlate
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.PillActiveBg
import com.example.ui.theme.PillContainerBg
import com.example.ui.theme.PillSecondaryBg
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val VisibleTopNavTabs = listOf(
    TopNavTab.HOME,
    TopNavTab.INDIA_TV,
    TopNavTab.MOVIES,
    TopNavTab.SERIALS,
    TopNavTab.FAVOURITES
)

@Composable
fun NextGenTopBar(
    activeTab: TopNavTab,
    selectedRegion: String,
    regions: List<String>,
    activeTabFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    compactMode: Boolean,
    onSelectTab: (TopNavTab) -> Unit,
    onSearchClick: () -> Unit,
    onClassicTvClick: () -> Unit,
    onRegionSelected: (String) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentTimeText by remember { mutableStateOf(formatCurrentTime()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                currentTimeText = formatCurrentTime()
                val now = System.currentTimeMillis()
                val msToNextMinute = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
                delay(msToNextMinute)
            }
        }
    }

    var regionMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compactMode) 24.dp else 44.dp,
                vertical = if (compactMode) 8.dp else 16.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand Logo: NextGenTV anchored far left
        NextGenBrandLogo(compact = compactMode)

        // Centered/Right Pill Navigation + Utility Controls on one single clean row
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 12.dp)
        ) {
            Spacer(modifier = Modifier.width(if (compactMode) 8.dp else 16.dp))

            // Main pill tab capsule (Search + Home + categories)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xA6292E36))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(50))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactMode) 1.dp else 2.dp)
            ) {
                TopBarIconPill(
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.action_search),
                            tint = TextPrimary,
                            modifier = Modifier.size(if (compactMode) 16.dp else 18.dp)
                        )
                    },
                    onClick = onSearchClick,
                    downFocusRequester = downFocusRequester,
                    testTag = "top_search_button",
                    compact = compactMode
                )

                VisibleTopNavTabs.forEach { tab ->
                    val isSelected = tab == activeTab
                    val tabModifier = if (isSelected) {
                        Modifier.focusRequester(activeTabFocusRequester)
                    } else {
                        Modifier
                    }
                    val tabClick = remember(tab, onSelectTab) { { onSelectTab(tab) } }
                    NavTabPill(
                        label = tab.label,
                        selected = isSelected,
                        compact = compactMode,
                        onClick = tabClick,
                        modifier = tabModifier
                            .focusProperties { down = downFocusRequester }
                            .testTag("tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Live Clock — pure crisp light-grey/white (zero orange/yellow tint) with tabular numerals
            Text(
                text = currentTimeText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = if (compactMode) 11.5.sp else 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.35.sp
                ),
                color = Color(0xFFE9EDF3),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(horizontal = if (compactMode) 2.dp else 4.dp)
                    .testTag("live_clock")
            )

            // Classic TV pill
            UtilityPillButton(
                text = stringResource(R.string.action_classic_tv),
                compact = compactMode,
                onClick = onClassicTvClick,
                downFocusRequester = downFocusRequester,
                testTag = "classic_tv_button"
            )

            // Region Dropdown pill ("INDIA TV ▾")
            Box {
                UtilityPillButton(
                    text = selectedRegion,
                    trailingDropdown = true,
                    compact = compactMode,
                    onClick = { regionMenuExpanded = true },
                    downFocusRequester = downFocusRequester,
                    testTag = "region_dropdown_button"
                )
                DropdownMenu(
                    expanded = regionMenuExpanded,
                    onDismissRequest = { regionMenuExpanded = false },
                    modifier = Modifier.background(CardSlate)
                ) {
                    regions.forEach { region ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = region,
                                    color = if (region == selectedRegion) BrandCoralRed else TextPrimary,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            onClick = {
                                regionMenuExpanded = false
                                onRegionSelected(region)
                            }
                        )
                    }
                }
            }

            // Settings circular gear icon
            TopBarIconPill(
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = Color(0xFFE3E8F0),
                        modifier = Modifier.size(if (compactMode) 16.dp else 18.dp)
                    )
                },
                background = PillSecondaryBg,
                bordered = true,
                onClick = onSettingsClick,
                downFocusRequester = downFocusRequester,
                testTag = "settings_button",
                compact = compactMode
            )
        }
    }
}

@Composable
private fun NextGenBrandLogo(compact: Boolean) {
    val nextGen = stringResource(R.string.brand_nextgen)
    val tv = stringResource(R.string.brand_tv)
    val logoText = remember(nextGen, tv) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic
                )
            ) {
                append(nextGen)
            }
            withStyle(
                SpanStyle(
                    color = BrandCoralRed,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic
                )
            ) {
                append(tv)
            }
        }
    }
    Text(
        text = logoText,
        style = MaterialTheme.typography.titleLarge.copy(
            fontSize = if (compact) 17.sp else 20.sp,
            letterSpacing = (-0.5).sp
        ),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .padding(end = 6.dp)
            .testTag("brand_logo")
    )
}

@Composable
private fun NavTabPill(
    label: String,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "nav_pill_scale"
    )
    val bgColor = when {
        selected -> Color(0xCC6D737E)
        focused -> PillSecondaryBg
        else -> Color.Transparent
    }
    val borderColor = if (focused) FocusBorderWhite else Color.Transparent

    // Outer 48dp accessible hit target wraps sleek visual pill so capsule never balloons vertically.
    // Single focus node via tvClickable(interactionSource) prevents dropped DPAD_CENTER presses.
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(50))
                .background(bgColor)
                .border(
                    width = if (focused) 1.5.dp else 0.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(50)
                )
                .padding(
                    horizontal = if (compact) 10.dp else 13.dp,
                    vertical = if (compact) 5.dp else 6.5.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 11.sp else 12.5.sp,
                    fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected || focused) TextPrimary else Color(0xFFE1E5EC),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UtilityPillButton(
    text: String,
    trailingDropdown: Boolean = false,
    compact: Boolean,
    onClick: () -> Unit,
    downFocusRequester: FocusRequester,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "utility_pill_scale"
    )

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .focusProperties { down = downFocusRequester }
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(50))
                .background(if (focused) PillActiveBg else Color(0xC2282D35))
                .border(
                    width = if (focused) 1.5.dp else 1.dp,
                    color = if (focused) FocusBorderWhite else CardBorderSubtle,
                    shape = RoundedCornerShape(50)
                )
                .padding(
                    horizontal = if (compact) 11.dp else 14.dp,
                    vertical = if (compact) 5.5.dp else 7.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
            if (trailingDropdown) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color(0xFFDCE2EA),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun TopBarIconPill(
    icon: @Composable () -> Unit,
    background: Color = Color.Transparent,
    bordered: Boolean = false,
    onClick: () -> Unit,
    downFocusRequester: FocusRequester,
    testTag: String,
    compact: Boolean
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "icon_pill_scale"
    )
    val pillSize = if (compact) 30.dp else 34.dp

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .focusProperties { down = downFocusRequester }
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(pillSize)
                .clip(CircleShape)
                .background(if (focused) PillActiveBg else background)
                .border(
                    width = if (focused) 1.5.dp else if (bordered) 1.dp else 0.dp,
                    color = if (focused) FocusBorderWhite else CardBorderSubtle,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
    }
}

private fun formatCurrentTime(): String {
    val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
    return formatter.format(Date())
}
