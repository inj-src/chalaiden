package com.chalaiden.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chalaiden.app.ui.components.AppIcons
import com.chalaiden.app.ui.components.SimMark
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.Provider
import com.chalaiden.app.ussd.Sim
import kotlinx.coroutines.launch

/**
 * Home's one control for where money moves from: the service and the SIM it's dialled on. The service's mark
 * and the SIM's operator overlap like stacked profile pictures, with "bKash · SIM 1" beside them; a tap
 * opens [AccountSheet] to change either.
 */
@Composable
internal fun AccountPill(provider: Provider, sims: List<Sim>, sim: Sim?, onClick: () -> Unit) {
    val t = tokens
    val label = when {
        sims.isEmpty() -> provider.label
        sim == null -> "${provider.label} · Choose a SIM"
        else -> "${provider.label} · SIM ${sim.slot + 1}"
    }
    Row(
        // At least 56dp, and taller when the text is: a fixed height would cut large text off.
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(t.surface)
            .clickable(role = Role.Button, onClickLabel = "Change service or SIM", onClick = onClick)
            .padding(start = 10.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Stacked(provider, sim, showSim = sims.isNotEmpty())
        Spacer(Modifier.width(12.dp))
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(tween(200, delayMillis = 40)) togetherWith fadeOut(tween(120)) },
            label = "account",
            modifier = Modifier.weight(1f),
        ) { text ->
            Text(text, style = Type.button, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(AppIcons.ChevronDown, contentDescription = null, tint = t.inkSoft, modifier = Modifier.size(20.dp))
    }
}

/** The service's mark with the SIM's operator tucked behind it, overlapping by a third. */
@Composable
private fun Stacked(provider: Provider, sim: Sim?, showSim: Boolean, size: Dp = 36.dp) {
    val ring = tokens.surface
    Box(Modifier.clearAndSetSemantics { }) {
        if (showSim) {
            SimAvatar(sim, size, Modifier.offset(x = size * 2 / 3).border(2.dp, ring, CircleShape))
        }
        // On top, with a ring in the pill's colour so the overlap reads as two discs, not one blob.
        ProviderAvatar(provider, size, Modifier.border(2.dp, ring, CircleShape))
        if (showSim) Spacer(Modifier.width(size + size * 2 / 3))
    }
}

/**
 * The service as a disc in its brand colour with its initial. Not the services' own logos: those are theirs
 * to license, so the app's marks only point at them.
 */
@Composable
internal fun ProviderAvatar(provider: Provider, size: Dp, modifier: Modifier = Modifier) {
    val (bg, letter) = when (provider) {
        Provider.Bkash -> BkashPink to "b"
        Provider.Nagad -> NagadOrange to "N"
    }
    Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(
            letter, color = Color.White, maxLines = 1,
            style = Type.button.copy(fontSize = (size.value * 0.5f).sp, lineHeight = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold),
        )
    }
}

/** The SIM's operator mark on a white disc (the marks are drawn for a light ground), or the SIM glyph. */
@Composable
private fun SimAvatar(sim: Sim?, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        SimMark(sim, fallbackTint = SimGrey, modifier = Modifier.size(size * 0.62f))
    }
}

private val BkashPink = Color(0xFFE2136E)
private val NagadOrange = Color(0xFFEE4023)
private val SimGrey = Color(0xFF5C5C66)

/**
 * The drawer behind [AccountPill]: the services, each with the SIM it's dialled on, then the SIMs for the
 * service picked. Choosing a service that already has its SIM closes it; one still needing a SIM keeps it open
 * on the SIMs. Choosing a SIM closes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountSheet(
    provider: Provider,
    sims: List<Sim>,
    /** The SIM each service is dialled on, or null while none is chosen. */
    simFor: (Provider) -> Sim?,
    onProvider: (Provider) -> Unit,
    onSim: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = tokens
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close() { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = t.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            // Scrolls at large font sizes, so every row can be reached.
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 12.dp),
        ) {
            Text("Pay from", style = Type.display.copy(fontSize = 26.sp, lineHeight = 31.sp), color = t.ink)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Provider.entries.forEach { p ->
                    val sim = simFor(p)
                    val detail = when {
                        sims.isEmpty() -> p.code
                        sim == null -> "${p.code} · No SIM chosen"
                        else -> "${p.code} · SIM ${sim.slot + 1}${carrierOf(sim)?.let { ", $it" }.orEmpty()}"
                    }
                    ChoiceRow(p.label, detail, selected = p == provider, avatar = { ProviderAvatar(p, 40.dp) }) {
                        onProvider(p)
                        if (sims.size <= 1 || sim != null) close()
                    }
                }
            }
            // One SIM needs no choosing.
            if (sims.size > 1) {
                Spacer(Modifier.height(24.dp))
                Text("SIM for ${provider.label}", style = Type.label, color = t.inkSoft)
                Spacer(Modifier.height(8.dp))
                val current = simFor(provider)
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sims.forEach { sim ->
                        ChoiceRow(
                            "SIM ${sim.slot + 1}", carrierOf(sim) ?: "Unknown network",
                            selected = sim.subscriptionId == current?.subscriptionId,
                            avatar = { SimAvatar(sim, 40.dp) },
                        ) {
                            onSim(sim.subscriptionId)
                            close()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String, selected: Boolean, avatar: @Composable () -> Unit, onClick: () -> Unit) {
    val t = tokens
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(t.raised)
            .border(2.dp, if (selected) t.ink else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.button, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Type.label, color = t.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(AppIcons.Check, contentDescription = null, tint = t.ink, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * The carrier as the phone names it, or null when it only repeats the slot ("SIM 2") or is the no-service
 * text some phones report.
 */
internal fun carrierOf(sim: Sim): String? = sim.carrier.takeIf {
    it.isNotBlank() && it != "SIM ${sim.slot + 1}" && !it.contains("emergency", ignoreCase = true)
}
