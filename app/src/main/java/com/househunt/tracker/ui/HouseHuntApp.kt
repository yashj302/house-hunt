package com.househunt.tracker.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.househunt.tracker.data.ListingLogic
import com.househunt.tracker.data.SortOrder

@Composable
fun HouseHuntApp(viewModel: HouseHuntViewModel) {
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbars.showSnackbar(it) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.pendingImport = uri
    }

    val pendingImport = viewModel.pendingImport
    if (pendingImport != null) {
        AlertDialog(
            onDismissRequest = { viewModel.pendingImport = null },
            title = { Text("Import backup") },
            text = {
                Text("Add these listings to the ones already on this phone, or replace everything stored here?")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.pendingImport = null
                    viewModel.importBackup(pendingImport, replace = false)
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.pendingImport = null
                    viewModel.importBackup(pendingImport, replace = true)
                }) { Text("Replace") }
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (!viewModel.loaded) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else {
            val screen = viewModel.stack.last()
            if (screen !is Screen.Edit && viewModel.stack.size > 1) {
                BackHandler { viewModel.pop() }
            }
            when (screen) {
                Screen.List -> ListScreen(
                    listings = viewModel.listings,
                    photoFor = viewModel::photoFile,
                    query = viewModel.query,
                    statusFilter = viewModel.statusFilter,
                    sortOrder = viewModel.sortOrder,
                    onQuery = { viewModel.query = it },
                    onStatus = { viewModel.statusFilter = it },
                    onSort = { viewModel.sortOrder = it },
                    onOpen = { viewModel.open(Screen.Detail(it.id)) },
                    onAdd = { viewModel.open(Screen.Edit(null)) },
                    onCompare = { viewModel.open(Screen.Compare) },
                    onExport = { exportLauncher.launch("house-hunt-backup.zip") },
                    onImport = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                )
                is Screen.Detail -> {
                    val listing = viewModel.listings.find { it.id == screen.id }
                    if (listing == null) {
                        LaunchedEffect(screen.id) { viewModel.pop() }
                    } else {
                        DetailScreen(
                            listing = listing,
                            photoFor = viewModel::photoFile,
                            onBack = { viewModel.pop() },
                            onEdit = { viewModel.open(Screen.Edit(listing.id)) },
                            onDelete = { viewModel.delete(listing.id) },
                            onToggle = { transform ->
                                viewModel.update(listing.id, transform)
                            },
                            onNotes = { notes ->
                                viewModel.update(listing.id) { it.copy(notes = notes) }
                            },
                            onMessage = viewModel::report,
                        )
                    }
                }
                is Screen.Edit -> {
                    val existing = screen.id?.let { id -> viewModel.listings.find { it.id == id } }
                    if (screen.id != null && existing == null) {
                        LaunchedEffect(screen.id) { viewModel.pop() }
                    } else {
                        key(screen.id ?: "new") {
                            EditorScreen(
                                initial = existing,
                                viewModel = viewModel,
                                onMessage = viewModel::report,
                            )
                        }
                    }
                }
                Screen.Compare -> {
                    val filtered = ListingLogic.sort(
                        ListingLogic.filter(viewModel.listings, viewModel.query, viewModel.statusFilter),
                        SortOrder.RENT_ASC,
                    )
                    CompareScreen(
                        listings = filtered,
                        onBack = { viewModel.pop() },
                        onOpen = { viewModel.open(Screen.Detail(it.id)) },
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbars,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }
}
