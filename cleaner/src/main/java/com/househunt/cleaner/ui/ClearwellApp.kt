package com.househunt.cleaner.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.househunt.cleaner.data.PermissionCenter
import com.househunt.cleaner.model.Dest
import com.househunt.cleaner.ui.theme.Ink
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Panel
import com.househunt.cleaner.ui.theme.Paper

@Composable
fun ClearwellApp(vm: CleanerViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { vm.refreshPermissions() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refreshPermissions()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    BackHandler(enabled = state.confirm != null || state.selectedPackage != null || state.dest != Dest.Home) {
        when {
            state.confirm != null -> vm.dismissConfirm()
            state.selectedPackage != null -> vm.selectPackage(null)
            else -> vm.open(Dest.Home)
        }
    }
    Scaffold(
        containerColor = Ink,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                Dest.entries.forEach { dest ->
                    val item = navItem(dest)
                    NavigationBarItem(
                        selected = state.dest == dest,
                        onClick = { vm.open(dest) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ink,
                            selectedTextColor = Mint,
                            indicatorColor = Mint,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
            when (state.dest) {
                Dest.Home -> HomeScreen(state, vm) {
                    permissionLauncher.launch(PermissionCenter.runtimePermissions())
                }
                Dest.Memory -> MemoryScreen(state, vm)
                Dest.Apps -> AppsScreen(state, vm)
                Dest.Clean -> CleanScreen(state, vm)
                Dest.Library -> LibraryScreen(state, vm)
            }
        }
    }
    val confirm = state.confirm
    if (confirm != null) {
        AlertDialog(
            onDismissRequest = vm::dismissConfirm,
            containerColor = Panel,
            titleContentColor = Paper,
            textContentColor = Paper,
            title = { Text(confirm.title) },
            text = { Text(confirm.body) },
            confirmButton = {
                TextButton(onClick = vm::confirm) { Text(confirm.confirmLabel, color = Mint) }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissConfirm) { Text("Cancel", color = Muted) }
            },
        )
    }
}

private data class NavItem(val label: String, val icon: ImageVector)

private fun navItem(dest: Dest): NavItem = when (dest) {
    Dest.Home -> NavItem("Home", Icons.Filled.Home)
    Dest.Memory -> NavItem("RAM", Icons.Filled.Memory)
    Dest.Apps -> NavItem("Apps", Icons.Filled.Apps)
    Dest.Clean -> NavItem("Clean", Icons.Filled.CleaningServices)
    Dest.Library -> NavItem("Files", Icons.Filled.PhotoLibrary)
}
