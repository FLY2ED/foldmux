package io.github.fly2ed.foldmux.ui.components

enum class ModKey { Shift, Ctrl, Alt }
enum class ModState { Off, Armed, Locked }

/**
 * 키 바의 보조키.
 * 한 번 누르면 다음 키 하나에만 걸리고(Armed), 두 번 누르면 고정(Locked), 세 번째에 풀린다.
 */
data class ModifierKeys(val states: Map<ModKey, ModState> = emptyMap()) {
    fun stateOf(key: ModKey): ModState = states[key] ?: ModState.Off

    fun tap(key: ModKey): ModifierKeys {
        val next = when (stateOf(key)) {
            ModState.Off -> ModState.Armed
            ModState.Armed -> ModState.Locked
            ModState.Locked -> ModState.Off
        }
        return copy(states = states + (key to next))
    }

    val active: Set<ModKey> get() = states.filterValues { it != ModState.Off }.keys

    /** 일반 키를 보낸 뒤 Armed는 풀리고 Locked는 남는다. */
    fun afterKeySent(): ModifierKeys = copy(states = states.mapValues { (_, s) -> if (s == ModState.Armed) ModState.Off else s })
}
