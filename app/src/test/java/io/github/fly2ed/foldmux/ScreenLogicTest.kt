package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.ui.components.PickedGrid
import io.github.fly2ed.foldmux.ui.components.paneFraction
import io.github.fly2ed.foldmux.ui.components.pickedLayout
import io.github.fly2ed.foldmux.ui.screens.ServerForm
import io.github.fly2ed.foldmux.ui.screens.SiteElement
import io.github.fly2ed.foldmux.ui.screens.isLocalLink
import io.github.fly2ed.foldmux.ui.screens.linkHost
import io.github.fly2ed.foldmux.ui.screens.linkPort
import io.github.fly2ed.foldmux.ui.screens.reconnectDelayMs
import io.github.fly2ed.foldmux.ui.screens.shouldShowInApp
import io.github.fly2ed.foldmux.ui.screens.tmuxSessionName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLogicTest {
    @Test fun formNeedsHostUserAndValidPort() {
        assertEquals(setOf("host", "user", "port"), ServerForm.errors("", "", "0").keys)
        assertEquals(setOf("host"), ServerForm.errors("mac mini", "me", "22").keys)
        assertTrue(ServerForm.errors("macmini", "me", "22").isEmpty())
        assertEquals(setOf("port"), ServerForm.errors("macmini", "me", "70000").keys)
    }

    @Test fun sessionNameReplacesDotAndColonLikeTmux() {
        assertEquals("v1_2_x", tmuxSessionName(" v1.2:x "))
    }

    @Test fun linkParts() {
        assertTrue(isLocalLink("http://localhost:3013/"))
        assertTrue(isLocalLink("http://127.0.0.1:5173/a"))
        assertFalse(isLocalLink("https://github.com/h3nock/remux/pull/173"))
        assertEquals("github.com", linkHost("https://github.com/h3nock/remux"))
        assertEquals(3013, linkPort("http://localhost:3013/x"))
        assertNull(linkPort("https://github.com/"))
    }

    @Test fun reconnectBacksOffToTwoMinutes() {
        assertEquals(500L, reconnectDelayMs(0))
        assertEquals(4000L, reconnectDelayMs(3))
        assertEquals(120_000L, reconnectDelayMs(20))
    }

    @Test fun noBannerForSessionBeingViewed() {
        assertFalse(shouldShowInApp("api", "api"))
        assertTrue(shouldShowInApp("api", "webapp"))
        assertTrue(shouldShowInApp("api", null))
    }

    private val eight = (0 until 8).map { Pane(it, "p$it", "zsh", emptyList(), left = (it % 4) * 40, top = (it / 4) * 28, width = 39, height = 27) }

    @Test fun pickedLayoutPutsChosenPanesSideBySideInPickOrder() {
        val two = pickedLayout(eight, listOf(0, 2))
        assertEquals(listOf(0, 2), two.map { it.index })
        val f0 = paneFraction(two[0], PickedGrid, PickedGrid)
        val f1 = paneFraction(two[1], PickedGrid, PickedGrid)
        assertEquals(0f, f0.x0); assertEquals(0.5f, f0.x1); assertEquals(1f, f0.y1)
        assertEquals(0.5f, f1.x0); assertEquals(1f, f1.x1)
        // 순서를 바꾸면 자리도 바뀐다.
        assertEquals(listOf(2, 0), pickedLayout(eight, listOf(2, 0)).map { it.index })
    }

    @Test fun pickedLayoutUsesGridForFourAndIgnoresUnknown() {
        val four = pickedLayout(eight, listOf(7, 1, 3, 5, 6, 99))
        assertEquals(listOf(7, 1, 3, 5), four.map { it.index })
        val last = paneFraction(four[3], PickedGrid, PickedGrid)
        assertEquals(0.5f, last.x0); assertEquals(0.5f, last.y0); assertEquals(1f, last.x1); assertEquals(1f, last.y1)
        assertEquals(eight, pickedLayout(eight, emptyList()))
        assertEquals(listOf(4), pickedLayout(eight, listOf(4, 99)).map { it.index })
    }

    @Test fun pickedElementBecomesOneLinePrompt() {
        val el = SiteElement("button", "hero-cta", "상담 신청", "pages/index.vue:18")
        assertEquals("button.hero-cta", el.selector)
        assertEquals("<button class=\"hero-cta\"> \"상담 신청\" (pages/index.vue:18)", el.toPrompt())
    }
}
