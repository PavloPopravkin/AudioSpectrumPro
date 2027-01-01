package com.croscor.audiospectrumpro.room

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.croscor.audiospectrumpro.ui.AppDialog
import com.croscor.audiospectrumpro.ui.AppIcon
import com.croscor.audiospectrumpro.ui.AppText
import com.croscor.audiospectrumpro.ui.LocalFmt
import com.croscor.audiospectrumpro.ui.LocalPalette
import com.croscor.audiospectrumpro.ui.R
import com.croscor.audiospectrumpro.ui.Readout
import com.croscor.audiospectrumpro.ui.Space
import com.croscor.audiospectrumpro.ui.Type
import com.croscor.audiospectrumpro.ui.medium
import com.croscor.audiospectrumpro.ui.textOf
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * All saved rooms: a tap opens one, a swipe towards the start or a long press deletes it after a question.
 * [edge] is the space beside the texts.
 */
@Composable
internal fun SavedRooms(model: RoomModel, edge: Dp, isEnabled: Boolean = true, onOpen: (SavedRoom) -> Unit) {
    val rooms = model.store.rooms
    var leaving by remember { mutableStateOf<SavedRoom?>(null) }
    if (rooms.isEmpty()) AppText(textOf(R.string.room_saved_empty), Modifier.padding(horizontal = edge), color = LocalPalette.current.secondary)
    Column(Modifier.fillMaxWidth()) {
        for (room in rooms) key(room.id) { SavedRoomRow(room, room.id == model.opened?.id, edge, isEnabled, { onOpen(room) }) { leaving = room } }
    }
    leaving?.let { room ->
        AppDialog(room.name, textOf(R.string.app_delete), { model.delete(room); leaving = null }, { leaving = null }, LocalFmt.current.date(room.measurement.date), isHarmful = true)
    }
    if (model.isDeleteFailed) {
        val close = { model.isDeleteFailed = false }
        AppDialog(textOf(R.string.room_delete_failed), textOf(R.string.app_done), close, close, hasChoice = false)
    }
}

@Composable
private fun SavedRoomRow(room: SavedRoom, isOpened: Boolean, edge: Dp, isEnabled: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val palette = LocalPalette.current
    val fmt = LocalFmt.current
    val scope = rememberCoroutineScope()
    /** How far the finger has pulled the row towards the start. */
    val pulled = remember { Animatable(0f) }
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
    val enough = with(LocalDensity.current) { 96.dp.toPx() }
    val drag = rememberDraggableState { delta -> scope.launch { pulled.snapTo((pulled.value + delta * towardsStart).coerceIn(0f, 1.5f * enough)) } }

    Box(Modifier.fillMaxWidth().clip(Space.block)) {
        if (pulled.value > 0) {
            Box(Modifier.matchParentSize().background(palette.bad).padding(horizontal = Space.l), Alignment.CenterEnd) {
                AppIcon(R.drawable.ic_trash, null, tint = palette.background)
            }
        }
        Row(
            Modifier.fillMaxWidth().absoluteOffset { IntOffset((pulled.value * towardsStart).roundToInt(), 0) }
                .background(if (isOpened) palette.raised else palette.background)
                .draggable(drag, Orientation.Horizontal, isEnabled, onDragStopped = {
                    if (pulled.value >= enough) onDelete()
                    pulled.animateTo(0f)
                })
                .combinedClickable(isEnabled, role = Role.Button, onLongClickLabel = textOf(R.string.app_delete), onLongClick = onDelete, onClick = onOpen)
                .semantics { selected = isOpened }
                .defaultMinSize(minHeight = 64.dp).padding(horizontal = edge, vertical = Space.s),
            Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                AppText(room.name, style = Type.body.medium(), maxLines = 2)
                AppText(fmt.date(room.measurement.date), style = Type.footnote, color = palette.secondary)
            }
            Readout(fmt.number(room.measurement.seconds ?: Double.NaN, 2), unit = textOf(R.string.app_unit_seconds), size = 28.dp)
        }
    }
}
