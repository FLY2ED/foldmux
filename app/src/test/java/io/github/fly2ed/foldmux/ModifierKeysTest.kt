package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.data.Sample
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ui.components.ModKey
import io.github.fly2ed.foldmux.ui.components.ModState
import io.github.fly2ed.foldmux.ui.components.ModifierKeys
import io.github.fly2ed.foldmux.ui.screens.sortedForHome
import org.junit.Assert.assertEquals
import org.junit.Test

class ModifierKeysTest {
    @Test fun tapCyclesOffArmedLockedOff() {
        var m = ModifierKeys()
        m = m.tap(ModKey.Shift); assertEquals(ModState.Armed, m.stateOf(ModKey.Shift))
        m = m.tap(ModKey.Shift); assertEquals(ModState.Locked, m.stateOf(ModKey.Shift))
        m = m.tap(ModKey.Shift); assertEquals(ModState.Off, m.stateOf(ModKey.Shift))
    }

    @Test fun armedReleasesAfterKeyButLockedStays() {
        val m = ModifierKeys().tap(ModKey.Shift).tap(ModKey.Ctrl).tap(ModKey.Ctrl)
        assertEquals(setOf(ModKey.Shift, ModKey.Ctrl), m.active)
        val after = m.afterKeySent()
        assertEquals(ModState.Off, after.stateOf(ModKey.Shift))
        assertEquals(ModState.Locked, after.stateOf(ModKey.Ctrl))
    }

    @Test fun homePutsWaitingSessionsFirst() {
        val sorted = sortedForHome(Sample.sessions.reversed())
        assertEquals(SessionState.WaitingApproval, sorted.first().state)
        assertEquals(SessionState.Working, sorted[1].state)
    }
}
