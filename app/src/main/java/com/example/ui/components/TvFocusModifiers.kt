package com.example.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/**
 * Single-focus-node clickable modifier for Android TV.
 *
 * Avoids stacking a redundant `.focusable()` before `.clickable()` (which creates two
 * competing focus targets where the outer node can swallow DPAD_CENTER / Enter).
 * Always passes an explicit [MutableInteractionSource] and indication to `clickable`
 * so both D-pad Select and pointer taps dispatch instantaneously on the main thread.
 */
@Composable
fun Modifier.tvClickable(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit
): Modifier {
    val indication = LocalIndication.current
    return this.clickable(
        interactionSource = interactionSource,
        indication = indication,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick
    )
}
