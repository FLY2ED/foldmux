package io.github.fly2ed.foldmux

import android.app.Application
import io.github.fly2ed.foldmux.data.CrashLog
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.ui.components.TermFont
import io.github.fly2ed.foldmux.ui.components.TerminalFont
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

class FoldmuxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEV_TOOLS) { CrashLog.install(this); io.github.fly2ed.foldmux.tmux.LiveSession.traceOn = true }
        // 안드로이드에 들어 있는 BC는 기능이 빠진 판이라 ed25519·curve25519가 없다. 전체 판으로 바꿔 끼운다.
        Security.removeProvider("BC")
        Security.insertProviderAt(BouncyCastleProvider(), 1)
        TerminalFont.load(assets, TermFont.of(getSharedPreferences("prefs", MODE_PRIVATE).getString("term.font", null)))
        Hub.init(this)
    }
}
