package com.chalaiden.app.ui

import com.chalaiden.app.BuildConfig
import com.chalaiden.app.ui.components.BackButton
import com.chalaiden.app.ui.components.FixedTextScale
import com.chalaiden.app.ui.theme.Anek
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.chalaiden.app.R
import com.chalaiden.app.keyboard.ChalaidenKeyboard
import com.chalaiden.app.ui.components.AppIcons
import com.chalaiden.app.ui.components.SimMark
import com.chalaiden.app.ui.components.PrimaryButton
import com.chalaiden.app.ui.components.TextAction
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.ChalaidenAccessibility
import com.chalaiden.app.ussd.Dialer
import com.chalaiden.app.ussd.GUIDED_MODE
import com.chalaiden.app.ussd.Method
import com.chalaiden.app.ussd.Prefs
import com.chalaiden.app.ussd.Provider
import com.chalaiden.app.ussd.ShizukuAccess
import com.chalaiden.app.ussd.Sim
import kotlinx.coroutines.launch

private const val PHONE = 0
private const val SIM = 1
private const val WAY = 2
private const val STEPS = 3

/**
 * Setup as three pages, one thing each: phone access, the bKash SIM, and how bKash gets answered. That
 * last page offers one way, the Accessibility method, shown as "Automatic": it has worked best on every
 * phone tried. Guided mode, Shizuku and root sit behind "Advanced options". It opens on the first unfinished step, or on the
 * last when everything is done, since that is the one people come back to change.
 */
@Composable
fun SetupScreen(
    prefs: Prefs,
    /** Opened from the menu: the steps from the first, even when they're all done. */
    fromStart: Boolean = false,
    /** The service being set up: the payment waiting, or Home's. Its SIM must be picked on a two-SIM phone. */
    service: Provider = Provider.Bkash,
    /** A payment is waiting on this service, so it can't be switched here. */
    serviceFixed: Boolean = false,
    /** The service picked here, on Continue: it becomes Home's, the default people pay from. */
    onService: (Provider) -> Unit = {},
    rootOk: Boolean,
    shizukuOk: Boolean,
    /** Chalaiden's accessibility service is on (the Accessibility method). */
    a11yOk: Boolean,
    shizuku: ShizukuAccess.Status,
    /** The way bKash gets answered now; null while none works. */
    inUse: Method?,
    /** Switches to a way (and, for root or Shizuku, asks for it if needed). */
    onChoose: (Method) -> Unit,
    /** Opens the step-by-step guide for a way. */
    onGuide: (Method) -> Unit,
    onRecheck: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val t = tokens
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) } // bumps on resume so checks re-run
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    var denied by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { !it }) denied = true
        tick++
    }

    val phoneOk = remember(tick) { Dialer.hasPermissions(context) }
    val sims = remember(tick) { Dialer.sims(context) }
    var bkashSimId by remember(tick) {
        mutableStateOf(prefs.savedSimSubscriptionId(Provider.Bkash)?.takeIf { id -> sims.any { it.subscriptionId == id } })
    }
    var nagadSimId by remember(tick) {
        mutableStateOf(prefs.savedSimSubscriptionId(Provider.Nagad)?.takeIf { id -> sims.any { it.subscriptionId == id } })
    }
    if (sims.size == 1) {
        val only = sims.first().subscriptionId
        if (bkashSimId == null) { bkashSimId = only; prefs.setSimSubscriptionId(Provider.Bkash, only) }
        if (nagadSimId == null) { nagadSimId = only; prefs.setSimSubscriptionId(Provider.Nagad, only) }
    }
    // Setup picks a default: one service and its SIM. The other can be set any time from Home's drawer.
    // Held here until Continue, so looking at the other service and backing out leaves Home as it was.
    var chosen by remember(service) { mutableStateOf(service) }
    // No SIM is never ready: Setup must stay on the SIM step and say so.
    val simsReady = sims.isNotEmpty() && (sims.size == 1 || (if (chosen == Provider.Bkash) bkashSimId else nagadSimId) != null)
    val canFloat = remember(tick) { Settings.canDrawOverlays(context) }
    val keyboardOn = remember(tick) { ChalaidenKeyboard.isEnabled(context) }
    // Android stops showing its prompt after the second "Don't allow"; then only Settings can grant it.
    val blocked = !phoneOk && denied && (context as? Activity)?.let { a ->
        Dialer.permissions.none { ActivityCompat.shouldShowRequestPermissionRationale(a, it) }
    } == true

    val pager = rememberPagerState(initialPage = when {
        fromStart || !phoneOk -> PHONE
        !simsReady -> SIM
        else -> WAY
    }) { STEPS }
    val scope = rememberCoroutineScope()
    val go = { page: Int -> scope.launch { pager.animateScrollToPage(page) }; Unit }
    // Allowed just now, from this page: straight on to the SIM.
    val hadPhone = remember { phoneOk }
    LaunchedEffect(phoneOk) { if (phoneOk && !hadPhone && pager.currentPage == PHONE) pager.animateScrollToPage(SIM) }
    BackHandler(enabled = pager.currentPage > 0) { go(pager.currentPage - 1) }

    // What's picked among the advanced ways; the first page is always the Automatic (Accessibility) way.
    var choice by rememberSaveable { mutableStateOf((inUse ?: prefs.method)?.takeIf { it != Method.Accessibility && (GUIDED_MODE || it != Method.Guided) }) }
    LaunchedEffect(inUse) { if (choice == null && inUse != Method.Accessibility) choice = inUse }
    // Someone already on another way comes back to the list it's in.
    var advanced by rememberSaveable { mutableStateOf(choice != null) }
    BackHandler(enabled = advanced && pager.currentPage == WAY) { advanced = false }

    Column(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        SetupHeader(onBack = {
            when {
                advanced && pager.currentPage == WAY -> advanced = false
                pager.currentPage > 0 -> go(pager.currentPage - 1)
                else -> onBack()
            }
        })
        HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = false, verticalAlignment = Alignment.Top) { page ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                when (page) {
                    PHONE -> PhoneStep(phoneOk)
                    SIM -> SimStep(
                        phoneOk = phoneOk,
                        sims = sims,
                        bkashSimId = bkashSimId,
                        nagadSimId = nagadSimId,
                        onPickBkash = { bkashSimId = it; prefs.setSimSubscriptionId(Provider.Bkash, it) },
                        onPickNagad = { nagadSimId = it; prefs.setSimSubscriptionId(Provider.Nagad, it) },
                        service = chosen,
                        onService = if (serviceFixed) null else { p -> chosen = p },
                    )
                    else -> Crossfade(advanced, label = "way") { more ->
                        Column {
                            if (more) {
                                WayStep(
                                    choice = choice,
                                    onPick = { choice = it },
                                    inUse = inUse,
                                    rootOk = rootOk,
                                    shizukuOk = shizukuOk,
                                    shizuku = shizuku,
                                    keyboardOn = keyboardOn,
                                    canFloat = canFloat,
                                )
                            } else {
                                AutomaticStep(a11yOk, inUse, onHelp = { onGuide(Method.Accessibility) })
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        // The buttons for the page in front. The second line keeps its height when empty, so the main
        // button doesn't jump from page to page.
        var primary: Pair<String, () -> Unit>? = null
        var secondary: Pair<String, () -> Unit>? = null
        var quiet = false // the secondary line in grey: "Advanced options" is there, not pushed
        val finish = {
            when {
                !phoneOk -> go(PHONE)
                !simsReady -> go(SIM)
                else -> onDone()
            }
        }
        when (pager.currentPage) {
            PHONE -> primary = when {
                phoneOk -> "Continue" to { go(SIM) }
                blocked -> "Open app settings" to {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    }
                    Unit
                }
                else -> "Allow phone access" to { ask.launch(Dialer.permissions) }
            }
            SIM -> primary = "Continue" to {
                if (!serviceFixed && sims.size > 1) onService(chosen)
                go(WAY)
            }
            else -> when (if (advanced) choice else Method.Accessibility) {
                Method.Shizuku -> {
                    primary = when {
                        inUse == Method.Shizuku -> "Finish" to finish
                        shizukuOk -> "Use Shizuku" to { onChoose(Method.Shizuku) }
                        else -> shizukuAction(shizuku) to {
                            when (shizuku) {
                                ShizukuAccess.Status.NeedsPermission ->
                                    ShizukuAccess.request { granted -> if (granted) onChoose(Method.Shizuku) else onRecheck() }
                                ShizukuAccess.Status.Denied -> ShizukuAccess.openApp(context)
                                ShizukuAccess.Status.Ready -> onChoose(Method.Shizuku)
                                // Not installed, too old or not started: the guide walks through it.
                                else -> onGuide(Method.Shizuku)
                            }
                        }
                    }
                    secondary = "Show me how" to { onGuide(Method.Shizuku) }
                }
                Method.Accessibility -> {
                    primary = when {
                        inUse == Method.Accessibility -> "Finish" to finish
                        a11yOk -> "Use Automatic" to { onChoose(Method.Accessibility) }
                        // Chosen now, so it's in use as soon as the switch is on.
                        else -> "Turn on in Settings" to {
                            onChoose(Method.Accessibility)
                            A11yConsent.openSettings(context)
                        }
                    }
                    // The Play build has no other way while Guided mode is off.
                    if (!BuildConfig.PLAY || GUIDED_MODE) secondary = "Advanced options" to { advanced = true }
                    quiet = true
                }
                Method.Root -> {
                    primary = when {
                        inUse == Method.Root -> "Finish" to finish
                        rootOk -> "Use root" to { onChoose(Method.Root) }
                        else -> "Grant root" to { onChoose(Method.Root) }
                    }
                    secondary = "Show me how" to { onGuide(Method.Root) }
                }
                Method.Guided -> {
                    // The keyboard types the replies and the card shows the step; either one is enough to go.
                    val finishAnyway = "Finish without it" to finish
                    when {
                        inUse != Method.Guided -> primary = "Use Guided mode" to { onChoose(Method.Guided) }
                        !keyboardOn -> {
                            primary = "Turn on Chalaiden keyboard" to { ChalaidenKeyboard.openSettings(context) }
                            secondary = if (canFloat) finishAnyway else "Show me how" to { onGuide(Method.Guided) }
                        }
                        !canFloat -> {
                            primary = "Allow the floating card" to {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                }
                                Unit
                            }
                            secondary = finishAnyway
                        }
                        else -> primary = "Finish" to finish
                    }
                    if (secondary == null) secondary = "Show me how" to { onGuide(Method.Guided) }
                }
                null -> Unit
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val p = primary
            if (p != null) {
                PrimaryButton(p.first, enabled = pager.currentPage != SIM || simsReady, onClick = p.second)
            } else {
                PrimaryButton("Pick one", enabled = false) {}
            }
            Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) {
                secondary?.let { (label, action) -> TextAction(label, color = if (quiet) t.inkSoft else t.ink, onClick = action) }
            }
        }
    }
}

/** Back, on its own: the pages say what they're for, so there's no step count. */
@Composable
private fun SetupHeader(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
    }
}

/** Title and a line under it, at the top of each step. */
@Composable
private fun StepHeading(title: String, body: String, bodyColor: Color = tokens.inkSoft) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = Type.display, color = tokens.ink)
    Spacer(Modifier.height(10.dp))
    Text(body, style = Type.body, color = bodyColor)
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun PhoneStep(phoneOk: Boolean) {
    val t = tokens
    StepHeading(
        "Let Chalaiden open bKash & Nagad",
        "Chalaiden dials *247# and *167# for you and checks which SIMs your phone has. It never makes other calls.",
    )
    PhoneAccessArt()
    AnimatedVisibility(phoneOk, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Tick(18)
            Spacer(Modifier.width(8.dp))
            Text("Phone access is on", style = Type.label, color = t.ink)
        }
    }
}

@Composable
private fun SimStep(
    phoneOk: Boolean,
    sims: List<Sim>,
    bkashSimId: Int?,
    nagadSimId: Int?,
    onPickBkash: (Int) -> Unit,
    onPickNagad: (Int) -> Unit,
    /** The service whose SIM is being picked. */
    service: Provider,
    /** Switches the service; null when a payment waiting on it fixes it. */
    onService: ((Provider) -> Unit)?,
) {
    val t = tokens
    when {
        !phoneOk -> StepHeading("Which SIMs do you use?", "Allow phone access first, so Chalaiden can see your SIMs.")
        sims.isEmpty() -> StepHeading("Which SIMs do you use?", "No SIM found. Insert your SIM card.", bodyColor = t.error)
        sims.size == 1 -> StepHeading("Your SIM", "Your phone has one SIM, so Chalaiden dials *247# and *167# on it.")
        // A payment waiting on one service: only its SIM is asked for.
        onService == null -> StepHeading("Pick your ${service.label} SIM", "Choose which SIM has ${service.label}. You can change it any time on the home screen.")
        else -> StepHeading("Pick your SIM", "Pick the service you use most, then the SIM it's on. You can change both any time on the home screen.")
    }
    if (sims.size <= 1) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            sims.forEach { sim ->
                SimTile(sim, sim.subscriptionId == bkashSimId, compact = false, Modifier.weight(1f)) {
                    onPickBkash(sim.subscriptionId)
                    onPickNagad(sim.subscriptionId)
                }
            }
        }
        return
    }
    // One service at a time: pick bKash or Nagad, then the one SIM it's on.
    val simIdOf = { p: Provider -> if (p == Provider.Bkash) bkashSimId else nagadSimId }
    // Always one picked: Home's service, or the payment's.
    if (onService != null) {
        Text("Service", style = Type.button, color = t.ink, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Provider.entries.forEach { p ->
                ServiceTile(p, selected = p == service, Modifier.weight(1f)) { onService(p) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    Text("SIM for ${service.label}", style = Type.button, color = t.ink, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        sims.forEach { sim ->
            SimTile(sim, sim.subscriptionId == simIdOf(service), compact = true, Modifier.weight(1f)) {
                if (service == Provider.Bkash) onPickBkash(sim.subscriptionId) else onPickNagad(sim.subscriptionId)
            }
        }
    }
}

/** A service as a card, the same shape as [SimTile]: its mark and name, ticked when selected. */
@Composable
private fun ServiceTile(provider: Provider, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = tokens
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(t.surface)
            .border(2.dp, if (selected) t.ink else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            ProviderAvatar(provider, 28.dp)
            Spacer(Modifier.weight(1f))
            Radio(selected)
        }
        Spacer(Modifier.height(14.dp))
        Text(provider.label, style = Type.title, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A SIM as a card: its slot and network, ticked when selected. */
@Composable
private fun SimTile(
    sim: Sim,
    selected: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val t = tokens
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(t.surface)
            .border(2.dp, if (selected) t.ink else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(if (compact) 14.dp else 18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            SimMark(sim, fallbackTint = if (selected) t.ink else t.inkSoft, modifier = Modifier.size(if (compact) 28.dp else 36.dp))
            Spacer(Modifier.weight(1f))
            Radio(selected)
        }
        Spacer(Modifier.height(if (compact) 14.dp else 36.dp))
        Text("SIM ${sim.slot + 1}", style = Type.label, color = t.inkSoft)
        Text(sim.carrier, style = Type.title, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The way most people should use: the Accessibility method, named for what it does. A line under it
 * says it goes through Android's Accessibility setting, since that's the switch they'll be sent to.
 */
@Composable
private fun AutomaticStep(a11yOk: Boolean, inUse: Method?, onHelp: () -> Unit) {
    val t = tokens
    if (a11yOk) {
        AllSet(
            if (inUse == Method.Accessibility) "Chalaiden answers bKash and Nagad for you on this phone. You only type your PIN."
            else "Automatic is ready. Tap Use Automatic to switch to it.",
        )
        return
    }
    StepHeading(
        "Let Chalaiden answer for you",
        "Chalaiden handles bKash (*247#) and Nagad (*167#) menus for you. You only type your PIN.",
    )
    AccessibilityArt()
    Spacer(Modifier.height(20.dp))
    Text(
        "Turn on Chalaiden once in your phone's Accessibility settings. It only reads the phone's USSD menu.",
        style = Type.label.copy(lineHeight = 20.sp), color = t.inkSoft,
    )
    Text(
        "Switch greyed out? Show me how",
        style = Type.label, color = t.ink,
        modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onHelp)
            .padding(vertical = 14.dp),
    )
}

@Composable
private fun WayStep(
    choice: Method?,
    onPick: (Method) -> Unit,
    inUse: Method?,
    rootOk: Boolean,
    shizukuOk: Boolean,
    shizuku: ShizukuAccess.Status,
    keyboardOn: Boolean,
    canFloat: Boolean,
) {
    StepHeading(
        "Advanced options",
        if (BuildConfig.PLAY) "Another way to answer bKash, for phones where Automatic doesn't work."
        else "Other ways to answer bKash, for phones where Automatic doesn't work. Any one is enough.",
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (GUIDED_MODE) WayRow(
            icon = { GuidedBadge() },
            title = "Guided mode",
            tag = "Any phone",
            detail = when {
                inUse == Method.Guided && !keyboardOn ->
                    "Turn on the Chalaiden keyboard, so each reply is typed into bKash's box for you."
                inUse == Method.Guided && !canFloat ->
                    "Allow the floating card, so you see each step above bKash's menu."
                else -> "Chalaiden's keyboard types each reply into bKash's menu; you check it and tap Send. " +
                    "You type your PIN on its PIN pad."
            },
            selected = choice == Method.Guided,
        ) { onPick(Method.Guided) }
        // Google Play doesn't allow root or shell helpers driving another app: its build lists Guided mode only.
        if (!BuildConfig.PLAY) WayRow(
            icon = { AppTile(R.drawable.shizuku_icon, 40) },
            title = "Shizuku",
            tag = "No root needed",
            detail = shizukuBody(shizuku, shizukuOk),
            selected = choice == Method.Shizuku,
        ) { onPick(Method.Shizuku) }
        if (!BuildConfig.PLAY) WayRow(
            icon = { RootTrio() },
            title = "Root",
            tag = "Rooted phones",
            detail = if (rootOk) "Root is allowed. Chalaiden handles bKash's menu for you."
            else "Chalaiden answers bKash for you. Allow it in your root manager when it asks.",
            selected = choice == Method.Root,
        ) { onPick(Method.Root) }
    }
}

/** One way to answer bKash; picking it opens a line on what it does and what's left to do. */
@Composable
private fun WayRow(
    icon: @Composable () -> Unit,
    title: String,
    tag: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val t = tokens
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(t.surface)
            .border(2.dp, if (selected) t.ink else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.title, color = t.ink)
                Text(tag, style = Type.label, color = t.inkSoft)
            }
            Spacer(Modifier.width(12.dp))
            Radio(selected)
        }
        AnimatedVisibility(selected, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Text(detail, style = Type.label.copy(lineHeight = 20.sp), color = t.inkSoft, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/** The three root managers in a small arch on a tile, as on the root guide: KernelSU on top. */
@Composable
private fun RootTrio() {
    val t = tokens
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(t.raised)) {
        listOf(
            R.drawable.root_magisk to (5 to 19),
            R.drawable.root_kernelsu to (13 to 5),
            R.drawable.root_apatch to (21 to 19),
        ).forEach { (icon, at) ->
            Image(
                painterResource(icon), null,
                Modifier.offset(x = at.first.dp, y = at.second.dp).size(14.dp).clip(RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun AppTile(icon: Int, size: Int) {
    Image(painterResource(icon), null, Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)))
}

/** A radio button: a ring, or an ink disc with a tick (a choice, not money, so not blue). */
@Composable
private fun Radio(selected: Boolean) {
    val t = tokens
    if (selected) {
        Tick(22, fill = t.ink, mark = t.bg)
    } else {
        Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, t.line, CircleShape))
    }
}

/**
 * Setup done: one big tick and a line, nothing else to read. The tick pops in once; after that only a
 * soft ring breathes around it, so the screen feels settled rather than busy.
 */
@Composable
private fun AllSet(body: String) {
    val t = tokens
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 400f)) }
    val ring by rememberInfiniteTransition(label = "allset").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearOutSlowInEasing)), label = "ring",
    )
    Column(Modifier.fillMaxWidth().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(112.dp)
                    .graphicsLayer { val s = 1f + 0.4f * ring; scaleX = s; scaleY = s; alpha = 0.5f * (1f - ring) }
                    .border(2.dp, t.accent, CircleShape),
            )
            Box(Modifier.size(112.dp).clip(CircleShape).background(t.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) { Tick(72) }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("You're all set", style = Type.display, color = t.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(body, style = Type.body, color = t.inkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun Tick(size: Int, fill: Color = tokens.accent, mark: Color = tokens.onAccent) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
        Icon(AppIcons.Check, null, tint = mark, modifier = Modifier.size((size * 0.62f).dp))
    }
}

private fun shizukuBody(status: ShizukuAccess.Status, works: Boolean) = if (works) {
    "Shizuku is running and Chalaiden is allowed. It handles bKash's menu for you."
} else when (status) {
    ShizukuAccess.Status.NotInstalled -> "A free app on Google Play that gives Chalaiden the same access as root, so it answers bKash for you. " +
        "It starts over Wireless Debugging, no computer needed on Android 11 and later."
    ShizukuAccess.Status.NotRunning -> "Shizuku is installed but not running. Start it in Shizuku, then come back. " +
        "It has to be started again after each restart of the phone."
    ShizukuAccess.Status.Outdated -> "This Shizuku is too old. Update it to version 11 or later."
    ShizukuAccess.Status.NeedsPermission -> "Shizuku is running. Allow Chalaiden when Shizuku asks."
    ShizukuAccess.Status.Denied -> "Chalaiden isn't allowed in Shizuku yet. Open Shizuku and turn on access for it."
    ShizukuAccess.Status.Ready -> "Shizuku is connected, but couldn't start properly. Try again."
}

private fun shizukuAction(status: ShizukuAccess.Status) = when (status) {
    ShizukuAccess.Status.NotInstalled -> "Install Shizuku"
    ShizukuAccess.Status.Outdated -> "Update Shizuku"
    ShizukuAccess.Status.NotRunning -> "Set up Shizuku"
    ShizukuAccess.Status.NeedsPermission -> "Allow in Shizuku"
    ShizukuAccess.Status.Denied -> "Open Shizuku"
    ShizukuAccess.Status.Ready -> "Try again"
}

/**
 * Guided mode's mark: the code it walks, set like a badge. Shizuku and Root show their apps' own marks;
 * guided mode has no app behind it, only `*247#`.
 */
@Composable
private fun GuidedBadge() = FixedTextScale {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tokens.accent),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "*247#",
            style = TextStyle(fontFamily = Anek, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, letterSpacing = (-0.2).sp),
            color = tokens.onAccent,
            maxLines = 1,
        )
    }
}
