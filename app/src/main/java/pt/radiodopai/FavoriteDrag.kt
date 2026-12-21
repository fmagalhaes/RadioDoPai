package pt.radiodopai

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal class FavoriteDragState(private val scroll: ScrollState) {
    var activeIndex by mutableStateOf<Int?>(null)
        private set
    private var distance by mutableFloatStateOf(0f)
    private var initialScroll = 0
    private var initialCenter = 0f
    private val centers = mutableMapOf<Int, Float>()

    fun place(index: Int, center: Float) {
        centers[index] = center
    }

    fun start(index: Int) {
        initialCenter = centers[index] ?: return
        initialScroll = scroll.value
        distance = 0f
        activeIndex = index
    }

    fun dragBy(delta: Float) {
        distance += delta
    }

    fun translation(index: Int): Float = if (index == activeIndex) distance + scroll.value - initialScroll else 0f

    fun target(indices: List<Int>): Int? {
        val index = activeIndex ?: return null
        val center = initialCenter + translation(index)
        return indices.filter { it in centers }.minByOrNull { abs(centers.getValue(it) - center) }
    }

    fun scrollAmount(edge: Float, maxStep: Float): Float {
        val center = initialCenter + distance - initialScroll
        val bottom = scroll.viewportSize - edge
        return when {
            center < edge -> ((center - edge) / edge).coerceIn(-1f, 0f) * maxStep
            center > bottom -> ((center - bottom) / edge).coerceIn(0f, 1f) * maxStep
            else -> 0f
        }
    }

    fun cancel() {
        activeIndex = null
        distance = 0f
    }
}

@Composable
internal fun FavoriteDragHandle(index: Int, indices: List<Int>, drag: FavoriteDragState, onMove: (Int, Int) -> Unit) {
    val currentIndices by rememberUpdatedState(indices)
    val currentOnMove by rememberUpdatedState(onMove)
    val position = indices.indexOf(index)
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
            .pointerInput(index, drag) {
                detectDragGestures(
                    onDragStart = { drag.start(index) },
                    onDragEnd = {
                        val target = drag.target(currentIndices)
                        drag.cancel()
                        if (target != null && target != index) currentOnMove(index, target)
                    },
                    onDragCancel = drag::cancel
                ) { change, amount ->
                    change.consume()
                    drag.dragBy(amount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null)
    }
}
