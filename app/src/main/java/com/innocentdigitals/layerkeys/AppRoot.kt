package com.innocentdigitals.layerkeys

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

fun fmtTime(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun AppRoot(vm: MainViewModel) {
    val view = LocalView.current
    val keepAwake = vm.settings.keepAwake
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = vm.screen == Screen.PERFORM,
                    onClick = { vm.navigate(Screen.PERFORM) },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("Perform") }
                )
                NavigationBarItem(
                    selected = vm.screen == Screen.PATCHES,
                    onClick = { vm.navigate(Screen.PATCHES) },
                    icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    label = { Text("Patches") }
                )
                NavigationBarItem(
                    selected = vm.screen == Screen.PLAYER,
                    onClick = { vm.navigate(Screen.PLAYER) },
                    icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    label = { Text("Player") }
                )
                NavigationBarItem(
                    selected = vm.screen == Screen.SETTINGS,
                    onClick = { vm.navigate(Screen.SETTINGS) },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (vm.screen) {
                Screen.PERFORM -> PerformScreen(vm)
                Screen.PATCHES -> PatchesScreen(vm)
                Screen.PLAYER -> PlayerScreen(vm)
                Screen.SETTINGS -> SettingsScreen(vm)
            }
        }
    }

    val msg = vm.message
    if (msg != null) {
        AlertDialog(
            onDismissRequest = { vm.message = null },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("OK") } },
            text = { Text(msg) }
        )
    }
}

/** Read-only performance page: big tap targets, no edit controls. */
@Composable
fun PerformScreen(vm: MainViewModel) {
    val hasTracks = PlayerSession.tracks.isNotEmpty()
    LaunchedEffect(hasTracks) {
        while (hasTracks) {
            vm.pollPlayer()
            delay(250)
        }
    }
    val sl = vm.activeSetList()

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (vm.midiConnected != null) Color(0xFF2ECC71) else Color(0xFFE74C3C))
            )
            Text(
                "  " + (vm.midiConnected ?: "No MIDI keyboard"),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp
            )
            TextButton(onClick = { vm.panic() }) { Text("Panic") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Keys", fontSize = 12.sp)
            Slider(
                value = vm.settings.masterGain,
                onValueChange = { vm.updateSettings(vm.settings.copy(masterGain = it)) },
                valueRange = 0f..1.5f,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
        }

        if (hasTracks) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { vm.playerToggle() }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Text(if (PlayerSession.playing) "Pause" else "Play stems")
                }
                OutlinedButton(onClick = { vm.playerStopAll() }, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.padding(start = 6.dp)) {
                    Text("Stop")
                }
                Text(
                    "  ${fmtTime(PlayerSession.position)} / ${fmtTime(PlayerSession.duration)}",
                    fontSize = 13.sp, modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Stems", fontSize = 12.sp)
                Slider(
                    value = PlayerSession.master,
                    onValueChange = { vm.setPlayerMaster(it) },
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
            }
        }

        // setlist switcher
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (s in vm.setLists) {
                if (s.id == vm.activeSetListId) {
                    Button(onClick = { vm.selectSetList(s.id) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(s.name, maxLines = 1) }
                } else {
                    OutlinedButton(onClick = { vm.selectSetList(s.id) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(s.name, maxLines = 1) }
                }
            }
        }
        if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))

        if (sl == null || sl.tiles.isEmpty()) {
            Text("This setlist is empty. Open the Patches tab, then Edit layout to add patches.")
        } else {
            val cols = sl.columns.coerceIn(1, 6)
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sl.tiles, key = { it.patchId }, span = { t -> GridItemSpan(if (t.wide) minOf(2, cols) else 1) }) { t ->
                    val p = vm.patches.firstOrNull { it.id == t.patchId }
                    if (p != null) {
                        val active = p.id == vm.activePatchId
                        val custom = t.color in TILE_COLORS.indices
                        val base = if (custom) Color(TILE_COLORS[t.color]) else MaterialTheme.colorScheme.surfaceVariant
                        val bg = if (active || !custom) base else base.copy(alpha = 0.65f)
                        val fg = if (custom) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(shape)
                                .background(bg)
                                .then(if (active) Modifier.border(4.dp, Color.White, shape) else Modifier)
                                .clickable { vm.selectPatch(p.id) }
                                .padding(12.dp)
                        ) {
                            Column(Modifier.align(Alignment.CenterStart)) {
                                Text(p.name, color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${p.layers.size} layer" + if (p.layers.size == 1) "" else "s", color = fg, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
