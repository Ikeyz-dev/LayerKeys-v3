package com.innocentdigitals.layerkeys

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun moveTile(list: List<Tile>, from: Int, to: Int): List<Tile> {
    val m = list.toMutableList()
    val t = m.removeAt(from)
    m.add(to, t)
    return m
}

/** Setlist layout editor: tap a tile to pick it up, tap another tile to move it there. */
@Composable
fun LayoutEditorScreen(vm: MainViewModel) {
    val sl = vm.setLists.firstOrNull { it.id == vm.layoutEditId }
    if (sl == null) {
        LaunchedEffect(Unit) { vm.closeLayout() }
        return
    }
    var picked by remember { mutableIntStateOf(-1) }
    if (picked >= sl.tiles.size) picked = -1
    val cols = sl.columns

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = sl.name,
                onValueChange = { vm.updateSetList(sl.copy(name = it)) },
                label = { Text("Setlist name") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { vm.closeLayout() }, modifier = Modifier.padding(start = 8.dp)) { Text("Done") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text("Columns: $cols", modifier = Modifier.weight(1f), fontSize = 14.sp)
            OutlinedButton(onClick = { vm.updateSetList(sl.copy(columns = (cols - 1).coerceAtLeast(1))) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("-") }
            OutlinedButton(onClick = { vm.updateSetList(sl.copy(columns = (cols + 1).coerceAtMost(5))) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.padding(start = 6.dp)) { Text("+") }
        }
        Text(
            if (picked < 0) "Tap a tile to pick it up, then tap another tile to move it to that spot."
            else "Picked up. Tap another tile to move it there, or tap it again to drop.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(
                sl.tiles,
                key = { _, t -> t.patchId },
                span = { _, t -> GridItemSpan(if (t.wide) minOf(2, cols) else 1) }
            ) { i, t ->
                val name = vm.patches.firstOrNull { it.id == t.patchId }?.name ?: "(missing)"
                val base = if (t.color in TILE_COLORS.indices) Color(TILE_COLORS[t.color]) else MaterialTheme.colorScheme.surfaceVariant
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(shape)
                        .background(base)
                        .then(if (i == picked) Modifier.border(4.dp, Color(0xFFFFD54F), shape) else Modifier)
                        .clickable {
                            if (picked < 0) {
                                picked = i
                            } else if (picked == i) {
                                picked = -1
                            } else {
                                vm.updateSetList(sl.copy(tiles = moveTile(sl.tiles, picked, i)))
                                picked = i
                            }
                        }
                        .padding(10.dp)
                ) {
                    Text(
                        name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (t.color >= 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                }
            }
        }

        if (picked in sl.tiles.indices) {
            val t = sl.tiles[picked]
            fun setTile(nt: Tile) = vm.updateSetList(sl.copy(tiles = sl.tiles.toMutableList().also { it[picked] = nt }))
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Colour", fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in -1 until TILE_COLORS.size) {
                        val col = if (c < 0) Color(0xFF555555) else Color(TILE_COLORS[c])
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(col)
                                .then(if (t.color == c) Modifier.border(3.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier)
                                .clickable { setTile(t.copy(color = c)) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text("Wide tile", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = t.wide, onCheckedChange = { setTile(t.copy(wide = it)) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (picked > 0) { vm.updateSetList(sl.copy(tiles = moveTile(sl.tiles, picked, picked - 1))); picked -= 1 }
                        },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)
                    ) { Text("Earlier", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = {
                            if (picked < sl.tiles.size - 1) { vm.updateSetList(sl.copy(tiles = moveTile(sl.tiles, picked, picked + 1))); picked += 1 }
                        },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)
                    ) { Text("Later", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = { vm.updateSetList(sl.copy(tiles = sl.tiles.filterIndexed { idx, _ -> idx != picked })); picked = -1 },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)
                    ) { Text("Remove", fontSize = 13.sp) }
                }
            }
        } else {
            val missing = vm.patches.filter { p -> sl.tiles.none { it.patchId == p.id } }
            if (missing.isNotEmpty()) {
                Text("Add patches to this setlist", fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(missing, key = { it.id }) { p ->
                        OutlinedButton(onClick = { vm.updateSetList(sl.copy(tiles = sl.tiles + Tile(p.id))) }) { Text("+ " + p.name, maxLines = 1) }
                    }
                }
            }
        }
    }
}
