package com.househunt.tracker.ui

import android.app.Application
import android.net.Uri
import com.househunt.tracker.data.BackupPayload
import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object List : Screen
    data class Detail(val id: String) : Screen
    data class Edit(val id: String?) : Screen
    data object Compare : Screen
}

class HouseHuntViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ListingStore(app)
    private val gate = Mutex()

    var listings by mutableStateOf<List<Listing>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set
    var stack by mutableStateOf<List<Screen>>(listOf(Screen.List))
        private set
    var query by mutableStateOf("")
    var statusFilter by mutableStateOf(com.househunt.tracker.data.StatusFilter.ALL)
    var sortOrder by mutableStateOf(com.househunt.tracker.data.SortOrder.RENT_ASC)
    var pendingImport by mutableStateOf<Uri?>(null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val loadedList = withContext(Dispatchers.IO) {
                gate.withLock {
                    val all = store.load()
                    store.deleteUnreferenced(all)
                    all
                }
            }
            listings = loadedList
            loaded = true
        }
    }

    fun open(screen: Screen) {
        stack = stack + screen
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    fun report(message: String) {
        _messages.tryEmit(message)
    }

    fun photoFile(name: String?): File? = store.photoFile(name)?.takeIf { it.exists() }

    fun save(listing: Listing) {
        viewModelScope.launch {
            listings = mutate { all ->
                val index = all.indexOfFirst { it.id == listing.id }
                if (index >= 0) all[index] = listing else all.add(listing)
            }
            pop()
        }
    }

    fun update(id: String, transform: (Listing) -> Listing) {
        viewModelScope.launch {
            listings = mutate { all ->
                val index = all.indexOfFirst { it.id == id }
                if (index >= 0) {
                    all[index] = transform(all[index]).copy(updatedAt = System.currentTimeMillis())
                }
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            listings = mutate { all -> all.removeAll { it.id == id } }
            stack = listOf(Screen.List)
            report("Listing deleted")
        }
    }

    fun importPhoto(uri: Uri, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { gate.withLock { store.importPhoto(uri) } }
            }
            onResult(result)
        }
    }

    fun importPhoto(
        file: File,
        latitude: Double? = null,
        longitude: Double? = null,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    gate.withLock { store.importPhoto(file, latitude, longitude) }
                }
            }
            onResult(result)
        }
    }

    fun discardPhoto(name: String?) {
        if (name.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            gate.withLock {
                val used = store.load().flatMap { listOfNotNull(it.photo1, it.photo2) }.toSet()
                if (name !in used) store.deletePhoto(name)
            }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    gate.withLock {
                        val all = store.load()
                        getApplication<Application>().contentResolver.openOutputStream(uri).use { output ->
                            requireNotNull(output) { "Could not save the backup." }
                            store.writeBackup(all, output)
                        }
                        all.size
                    }
                }
            }
            result.fold(
                onSuccess = { count -> report("Exported $count listings") },
                onFailure = { report(it.message ?: "Could not export the backup") },
            )
        }
    }

    fun importBackup(uri: Uri, replace: Boolean) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    gate.withLock {
                        val payload = store.readBackup(uri)
                        try {
                            applyImport(payload, replace)
                        } finally {
                            payload.cleanup()
                        }
                    }
                }
            }
            result.fold(
                onSuccess = { outcome ->
                    listings = outcome.listings
                    val skipped = if (outcome.skipped > 0) " ${outcome.skipped} were already saved." else ""
                    report(
                        if (replace) "Replaced the list with ${outcome.added} listings."
                        else "Added ${outcome.added} listings.$skipped",
                    )
                },
                onFailure = { report(it.message ?: "Could not import that backup") },
            )
        }
    }

    private fun applyImport(payload: BackupPayload, replace: Boolean): ImportOutcome {
        val current = if (replace) mutableListOf() else store.load().toMutableList()
        val existing = current.map { it.id }.toSet()
        var added = 0
        var skipped = 0
        payload.listings.forEach { listing ->
            if (listing.id in existing) {
                skipped += 1
                return@forEach
            }
            val photo1 = payload.photoFile(listing.photo1)?.let { store.adoptPhoto(it) }
            val photo2 = payload.photoFile(listing.photo2)?.let { store.adoptPhoto(it) }
            current.add(listing.copy(photo1 = photo1, photo2 = photo2))
            added += 1
        }
        store.save(current)
        store.deleteUnreferenced(current)
        return ImportOutcome(added, skipped, current.toList())
    }

    private suspend fun mutate(block: (MutableList<Listing>) -> Unit): List<Listing> =
        withContext(Dispatchers.IO) {
            gate.withLock {
                val all = store.load().toMutableList()
                block(all)
                store.save(all)
                store.deleteUnreferenced(all)
                all.toList()
            }
        }
}

private data class ImportOutcome(
    val added: Int,
    val skipped: Int,
    val listings: List<Listing>,
)
