package com.chalaiden.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.chalaiden.app.ussd.ChalaidenAccessibility
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The prominent disclosure Google Play asks for before an app sends people to switch on its accessibility
 * service for something that isn't an accessibility tool. Every way into Settings › Accessibility goes through
 * [openSettings]: the first time, it asks; once the user agrees, it goes straight there.
 */
object A11yConsent {
    private const val PREFS = "chalaiden_consent"
    private const val AGREED = "a11y_disclosure_agreed"

    /** True while the disclosure sheet is up. */
    val asking = MutableStateFlow(false)

    private fun agreed(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(AGREED, false)

    fun openSettings(context: Context) {
        if (agreed(context)) ChalaidenAccessibility.openSettings(context) else asking.value = true
    }

    fun agree(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(AGREED, true).apply()
        asking.value = false
        ChalaidenAccessibility.openSettings(context)
    }

    fun decline() {
        asking.value = false
    }
}

/** Shown over any screen while [A11yConsent.asking]. Says what the service reads, what it does, and what it never does. */
@Composable
fun A11yDisclosureHost() {
    val asking by A11yConsent.asking.collectAsState()
    if (!asking) return
    val context = LocalContext.current
    ChoiceSheet(
        art = null, // left-aligned: a list reads badly centred
        title = "Chalaiden uses Accessibility",
        body = "To answer bKash and Nagad for you, Chalaiden uses Android's Accessibility service. With it switched on, Chalaiden:\n\n" +
            "• reads only the bKash (*247#) or Nagad (*167#) menu, in your phone app, while you pay, send money, cash out or check your balance\n" +
            "• types your answers into that menu: the number, amount and reference, and your PIN after you've checked the summary\n\n" +
            "It doesn't look at other apps, and nothing it reads leaves your phone. You can switch it off any time in Settings.",
        primary = "Agree and continue" to { A11yConsent.agree(context) },
        secondary = "Not now" to A11yConsent::decline,
        onDismiss = A11yConsent::decline,
    )
}
