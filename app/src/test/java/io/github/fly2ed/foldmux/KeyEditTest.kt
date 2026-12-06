package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.ui.components.KeyCatalog
import io.github.fly2ed.foldmux.ui.screens.KeyEdit
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyEditTest {
    @Test fun moveSwapsNeighbours() {
        assertEquals(listOf("b", "a", "c"), KeyEdit.move(listOf("a", "b", "c"), 1, -1))
        assertEquals(listOf("a", "b", "c"), KeyEdit.move(listOf("a", "b", "c"), 0, -1))
    }

    @Test fun toggleRespectsLimit() {
        assertEquals(listOf("a"), KeyEdit.toggle(listOf("a", "b"), "b", 2))
        assertEquals(listOf("a", "b"), KeyEdit.toggle(listOf("a", "b"), "c", 2))
        assertEquals(listOf("a", "c"), KeyEdit.toggle(listOf("a"), "c", 2))
    }

    @Test fun foldedBarSplitsIntoRowsOfSeven() {
        val rows = KeyCatalog.rows(KeyCatalog.defaultFolded, unfolded = false)
        assertEquals(listOf(7, 7), rows.map { it.size })
        assertEquals(1, KeyCatalog.rows(KeyCatalog.defaultUnfolded, unfolded = true).size)
    }

    @Test fun defaultsUseKnownKeys() {
        (KeyCatalog.defaultFolded + KeyCatalog.defaultUnfolded).forEach { assert(KeyCatalog.byId(it) != null) { it } }
    }
}
