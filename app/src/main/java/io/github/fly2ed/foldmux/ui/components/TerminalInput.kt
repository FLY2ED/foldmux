package io.github.fly2ed.foldmux.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * 키보드(IME)에서 오는 글자를 그대로 터미널로 보내는 보이지 않는 칸.
 * 한글처럼 조합하는 글자는 조합이 끝났을 때(commit) 보낸다. 조합 중인 글자는 [onComposing]으로 알린다.
 * 지울 글자가 칸에 없으면 지우기는 DEL(0x7f)로 보낸다.
 */
@SuppressLint("ViewConstructor")
class TerminalInputView(context: Context) : View(context) {
    var onText: (String) -> Unit = {}
    var onComposing: (String) -> Unit = {}

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun showKeyboard() {
        if (!hasFocus()) requestFocus()
        removeCallbacks(retry)
        tries = 0
        // 막 포커스를 받은 직후에는 IME가 이 칸을 아직 모를 수 있어 한 번 미뤄서 연다.
        post(retry)
    }

    private var tries = 0

    /**
     * 세션에 막 들어온 직후에는 화면 전환이 끝나지 않아 자판 요청이 무시될 때가 있다.
     * 받아들여질 때까지 잠깐씩 기다리며 몇 번 더 요청하고, 끝까지 안 되면 창 단위로 자판을 연다.
     * SHOW_IMPLICIT는 시스템이 "사용자가 직접 연 게 아니다"로 보고 무시할 때가 있어 0으로 연다.
     */
    private val retry = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (!hasFocus()) requestFocus()
            val imm = context.getSystemService(InputMethodManager::class.java)
            val ok = hasWindowFocus() && imm.showSoftInput(this@TerminalInputView, 0)
            when {
                ok -> {}
                tries++ < 6 -> postDelayed(this, 120)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> windowInsetsController?.show(WindowInsets.Type.ime())
                else -> imm.showSoftInput(this@TerminalInputView, 0)
            }
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(retry)
        super.onDetachedFromWindow()
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        // 추천 단어·자동 고침은 끈다. 비밀번호 칸으로 두면 한글 자판이 막혀서 일반 글자 칸으로 둔다.
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        out.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
        return Connection().also { connection = it }
    }

    private inner class Connection : BaseInputConnection(this, true) {
        fun flushNow() = flush()

        private fun flush() {
            val e = editable ?: return
            val s = e.toString()
            e.clear()
            onComposing("")
            if (s.isNotEmpty()) onText(s.replace("\r\n", "\r").replace('\n', '\r'))
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            super.commitText(text, newCursorPosition)
            flush()
            return true
        }

        override fun finishComposingText(): Boolean {
            super.finishComposingText()
            flush()
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            super.setComposingText(text, newCursorPosition)
            onComposing(text?.toString().orEmpty())
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val e = editable
            if (e != null && e.isNotEmpty()) return super.deleteSurroundingText(beforeLength, afterLength)
            repeat(beforeLength.coerceIn(0, 64)) { onText("\u007f") }
            return true
        }

        // 한 줄 칸이라 자판의 엔터는 "완료" 동작으로 올 때가 있다.
        override fun performEditorAction(editorAction: Int): Boolean {
            flush()
            onText("\r")
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) keySequence(event)?.let { flush(); onText(it); return true }
            return super.sendKeyEvent(event)
        }
    }

    private var connection: Connection? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val seq = keySequence(event) ?: return super.onKeyDown(keyCode, event)
        // 조합 중이던 글자가 있으면 먼저 보내야 순서가 섞이지 않는다.
        connection?.flushNow()
        onText(seq)
        return true
    }

    companion object {
        /**
         * 키 하나를 터미널이 알아듣는 바이트로. 모르는 키(뒤로 가기 등)는 null.
         * Shift·Alt·Ctrl은 xterm처럼 얹는다(Alt+화살표는 `ESC[1;3A`, Ctrl+글자는 제어 문자).
         */
        fun keySequence(e: KeyEvent): String? {
            val mods = buildSet {
                if (e.isShiftPressed) add(ModKey.Shift)
                if (e.isAltPressed) add(ModKey.Alt)
                if (e.isCtrlPressed) add(ModKey.Ctrl)
            }
            val special = when (e.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "\r"
                KeyEvent.KEYCODE_DEL -> "\u007f"
                KeyEvent.KEYCODE_FORWARD_DEL -> "\u001b[3~"
                KeyEvent.KEYCODE_TAB -> "\t"
                KeyEvent.KEYCODE_ESCAPE -> "\u001b"
                KeyEvent.KEYCODE_DPAD_UP -> "\u001b[A"
                KeyEvent.KEYCODE_DPAD_DOWN -> "\u001b[B"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "\u001b[C"
                KeyEvent.KEYCODE_DPAD_LEFT -> "\u001b[D"
                KeyEvent.KEYCODE_MOVE_HOME -> "\u001b[H"
                KeyEvent.KEYCODE_MOVE_END -> "\u001b[F"
                KeyEvent.KEYCODE_PAGE_UP -> "\u001b[5~"
                KeyEvent.KEYCODE_PAGE_DOWN -> "\u001b[6~"
                KeyEvent.KEYCODE_INSERT -> "\u001b[2~"
                in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> fKey(e.keyCode - KeyEvent.KEYCODE_F1 + 1, mods)?.let { return it }
                else -> null
            }
            if (special != null) {
                // Enter·지우기·ESC에는 Alt만 앞 ESC로 얹는다(Ctrl·Shift는 그대로 둔다).
                if (special.length == 1 && special != "\t") return if (ModKey.Alt in mods) "\u001b$special" else special
                return io.github.fly2ed.foldmux.ui.screens.keySequence(special, mods)
            }
            val ch = e.getUnicodeChar(e.metaState and KeyEvent.META_CTRL_MASK.inv() and KeyEvent.META_ALT_MASK.inv())
            if (ch == 0 || (ch and KeyCharacterMapCombining) != 0) return null
            // Shift는 글자에 이미 들어갔다(1 → !).
            val text = String(Character.toChars(ch))
            if (ModKey.Ctrl in mods && text.length == 1 && controlOf(text[0]) == null) return null
            return io.github.fly2ed.foldmux.ui.screens.keySequence(text, mods - ModKey.Shift)
        }

        /** F1~F12. F1~F4는 `ESC O P`~`S`, 보조키가 있으면 `ESC[1;<수>P` 꼴. 나머지는 `ESC[<번호>~`. */
        private fun fKey(n: Int, mods: Set<ModKey>): String? {
            val m = 1 + (if (ModKey.Shift in mods) 1 else 0) + (if (ModKey.Alt in mods) 2 else 0) + (if (ModKey.Ctrl in mods) 4 else 0)
            if (n in 1..4) {
                val c = "PQRS"[n - 1]
                return if (m == 1) "\u001bO$c" else "\u001b[1;$m$c"
            }
            val code = intArrayOf(15, 17, 18, 19, 20, 21, 23, 24).getOrNull(n - 5) ?: return null
            return if (m == 1) "\u001b[$code~" else "\u001b[$code;$m~"
        }

        private fun controlOf(ch: Char): Char? = when (val c = ch.lowercaseChar()) {
            in 'a'..'z' -> (c.code - 'a'.code + 1).toChar()
            in '@'..'_' -> (c.code and 0x1f).toChar()
            ' ', '2' -> '\u0000'
            '?', '8' -> '\u007f'
            in '3'..'7' -> (c.code - '3'.code + 0x1b).toChar()
            else -> null
        }

        private const val KeyCharacterMapCombining = android.view.KeyCharacterMap.COMBINING_ACCENT
    }
}
