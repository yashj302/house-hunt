package com.househunt.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.househunt.tracker.data.ContactAction
import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingLogic
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    listing: Listing,
    photoFor: (String?) -> File?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggle: ((Listing) -> Listing) -> Unit,
    onNotes: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var notes by rememberSaveable(listing.id) { mutableStateOf(listing.notes) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val contact = ListingLogic.contactAction(listing.contact)

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this listing?") },
            text = { Text("“${listing.buildingName}” and its photos will be removed from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(listing.buildingName, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoImage(
                    file = photoFor(listing.photo1),
                    contentDescription = "First photo",
                    modifier = Modifier
                        .weight(1f)
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    maxPx = 1200,
                )
                PhotoImage(
                    file = photoFor(listing.photo2),
                    contentDescription = "Second photo",
                    modifier = Modifier
                        .weight(1f)
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    maxPx = 1200,
                )
            }
            Text(
                "${ListingLogic.formatRent(listing.monthlyRent, listing.currency)} / month",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = listing.shortlisted,
                    onClick = { onToggle { it.copy(shortlisted = !it.shortlisted) } },
                    label = { Text("Shortlisted") },
                )
                FilterChip(
                    selected = listing.contacted,
                    onClick = { onToggle { it.copy(contacted = !it.contacted) } },
                    label = { Text("Contacted") },
                )
                FilterChip(
                    selected = listing.visited,
                    onClick = { onToggle { it.copy(visited = !it.visited) } },
                    label = { Text("Visited") },
                )
            }
            if (listing.description.isNotBlank()) {
                Text(listing.description, style = MaterialTheme.typography.bodyLarge)
            }
            if (listing.contact.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.padding(vertical = 12.dp)) {
                            Text("Contact", style = MaterialTheme.typography.labelLarge)
                            Text(listing.contact)
                        }
                        if (contact != null) {
                            IconButton(onClick = {
                                if (!openContact(context, listing.contact)) {
                                    onMessage("No phone or email app is available.")
                                }
                            }) {
                                Icon(
                                    if (contact is ContactAction.Email) Icons.Filled.Email else Icons.Filled.Phone,
                                    contentDescription = "Open contact",
                                )
                            }
                        }
                    }
                }
            }
            LocationBlock(listing, onMessage)
            Text("Notes", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                placeholder = { Text("What stood out, what’s wrong, follow-ups") },
            )
            TextButton(
                onClick = { onNotes(notes.trim()) },
                enabled = notes.trim() != listing.notes,
            ) { Text("Save notes") }
            Text(
                "Added ${DateFormat.getDateInstance().format(Date(listing.createdAt))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LocationBlock(listing: Listing, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val latitude = listing.latitude
    val longitude = listing.longitude
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Location", style = MaterialTheme.typography.titleMedium)
            if (latitude == null || longitude == null) {
                Text(
                    "No pin yet. Edit this place to use GPS, or type the latitude and longitude.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val link = ListingLogic.mapLink(latitude, longitude)
                Text("${ListingLogic.formatCoordinate(latitude)}, ${ListingLogic.formatCoordinate(longitude)}")
                SelectionContainer {
                    Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row {
                    TextButton(onClick = {
                        if (!openMap(context, latitude, longitude, listing.buildingName)) {
                            onMessage("No maps app found. Copy the map link instead.")
                        }
                    }) {
                        Icon(Icons.Filled.Map, contentDescription = null)
                        Text(" Open map")
                    }
                    TextButton(onClick = { copyMapLink(context, latitude, longitude) }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Text(" Copy link")
                    }
                }
            }
        }
    }
}
