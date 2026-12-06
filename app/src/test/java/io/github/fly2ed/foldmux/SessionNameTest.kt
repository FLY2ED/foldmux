package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.ui.components.sessionNameError
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SessionNameTest {
    @Test fun rejectsNamesTmuxWouldChange() {
        assertNotNull(sessionNameError("", emptyList()))
        assertNotNull(sessionNameError("a:b", emptyList()))
        assertNotNull(sessionNameError("a.b", emptyList()))
        assertNotNull(sessionNameError("ai", listOf("ai")))
        assertNull(sessionNameError("새 작업", listOf("ai")))
    }
}
