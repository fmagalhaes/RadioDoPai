package pt.radiodopai

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal class FavoriteDragState(private val list: LazyListState) {
    var activeIndex by mutableStateOf<Int?>(null)
        private set
    private var center by mutableFloatStateOf(0f)
    private var itemHeight = 0

    val top get() = center - itemHeight / 2f

    fun start(index: Int) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == index } ?: return
        itemHeight = item.size
        center = item.offset + item.size / 2f
        activeIndex = index
    }

    fun dragBy(delta: Float) {
        center += delta
    }

    fun target(indices: List<Int>): Int? {
        if (activeIndex == null) return null
        return list.layoutInfo.visibleItemsInfo
            .filter { (it.key as? Int) in indices }
            .minByOrNull { abs(it.offset + it.size / 2f - center) }
            ?.key as? Int
    }

    fun scrollAmount(edge: Float, maxStep: Float): Float {
        val top = list.layoutInfo.viewportStartOffset + edge
        val bottom = list.layoutInfo.viewportEndOffset - edge
        return when {
            center < top -> ((center - top) / edge).coerceIn(-1f, 0f) * maxStep
            center > bottom -> ((center - bottom) / edge).coerceIn(0f, 1f) * maxStep
            else -> 0f
        }
    }

    fun cancel(index: Int) {
        if (activeIndex == index) activeIndex = null
    }
}

@Composable
internal fun FavoriteDragHandle(index: Int, indices: List<Int>, drag: FavoriteDragState, onMove: (Int, Int) -> Unit) {
    val currentIndices by rememberUpdatedState(indices)
    val currentOnMove by rememberUpdatedState(onMove)
    val position = indices.indexOf(index)
    val container = LocalPinnableContainer.current
    Box(
        modifier = Modifier.size(48.dp)
            .semantics {
                contentDescription = "Reordenar ${stations[index].name}"
                customActions = listOfNotNull(
                    indices.getOrNull(position - 1)?.let { previous ->
                        CustomAccessibilityAction("Mover para cima") {
                            onMove(index, previous)
                            true
                        }
                    },
                    indices.getOrNull(position + 1)?.let { next ->
                        CustomAccessibilityAction("Mover para baixo") {
                            onMove(index, next)
                            true
                        }
                    }
                )
            }
            .pointerInput(index, drag, container) {
                var pinned: PinnableContainer.PinnedHandle? = null
                fun finish() {
                    drag.cancel(index)
                    pinned?.release()
                    pinned = null
                }
                try {
                    detectDragGestures(
                        onDragStart = {
                            drag.start(index)
                            if (drag.activeIndex == index) pinned = container?.pin()
                        },
                        onDragEnd = {
                            val target = drag.target(currentIndices)
                            finish()
                            if (target != null && target != index) currentOnMove(index, target)
                        },
                        onDragCancel = { finish() }
                    ) { change, amount ->
                        change.consume()
                        drag.dragBy(amount.y)
                    }
                } finally {
                    finish()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null)
    }
}
