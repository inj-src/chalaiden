package com.chalaiden.app.ussd

import android.view.accessibility.AccessibilityWindowInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Telling the open notification panel from the other windows on screen, on a 1272x2800 phone. */
class ShadeTest {
    private fun shade(type: Int, height: Int) = ChalaidenAccessibility.isShade(type, height, 2800)

    @Test fun `the open panel fills the screen`() = assertTrue(shade(AccessibilityWindowInfo.TYPE_SYSTEM, 2800))

    @Test fun `the status bar is not the panel`() = assertFalse(shade(AccessibilityWindowInfo.TYPE_SYSTEM, 157))

    @Test fun `the USSD dialog is not the panel`() = assertFalse(shade(AccessibilityWindowInfo.TYPE_SYSTEM, 1200))

    @Test fun `apps and Chalaiden's own cover are not the panel`() {
        assertFalse(shade(AccessibilityWindowInfo.TYPE_APPLICATION, 2800))
        assertFalse(shade(AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY, 2800))
    }
}
