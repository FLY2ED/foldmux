package io.github.fly2ed.foldmux.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalShared = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalAnim = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 홈 카드의 터미널 미리보기와 터미널 화면의 pane 영역을 같은 것으로 묶는다.
 * 카드를 누르면 미리보기가 그 자리에서 커지며 터미널이 된다.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedSession(name: String): Modifier {
    val shared = LocalShared.current ?: return this
    val anim = LocalAnim.current ?: return this
    return with(shared) {
        this@sharedSession.sharedBounds(
            rememberSharedContentState("session-$name"),
            anim,
            // 크기가 바뀌는 동안 안쪽을 다시 배치하지 않고 그림만 늘린다. 매 프레임 터미널 전체를 다시 재지 않아 부드럽다.
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop, Alignment.TopStart),
        )
    }
}

/** 화면 전환이 끝났는지. 전환 중에는 유리 알약 같은 무거운 것을 늦게 그린다. */
@Composable
fun rememberRouteSettled(): Boolean {
    val anim = LocalAnim.current ?: return true
    val t = anim.transition
    return t.currentState == t.targetState
}
