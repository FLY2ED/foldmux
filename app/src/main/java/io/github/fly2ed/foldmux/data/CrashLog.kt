package io.github.fly2ed.foldmux.data

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 개발용 빌드에서 앱이 갑자기 꺼진 이유를 남긴다. 다음에 서버에 붙으면 서버의
 * `~/.cache/foldmux/crash.log` 뒤에 덧붙이고 폰에 남은 기록은 지운다(폰을 adb로 잇지 않아도 원인을 볼 수 있게).
 */
object CrashLog {
    private var file: File? = null

    fun install(context: Context) {
        val f = File(context.filesDir, "crash.txt").also { file = it }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                f.appendText("=== $time ${Build.MODEL} thread=${t.name}\n${e.stackTraceToString().take(12_000)}\n")
            }
            previous?.uncaughtException(t, e)
        }
    }

    /** 남은 기록(있으면). 보낸 뒤에는 [clear]. */
    fun pending(): String? = file?.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }?.takeLast(24_000)

    fun clear() { file?.delete() }
}
