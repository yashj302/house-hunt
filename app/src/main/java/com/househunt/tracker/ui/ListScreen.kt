package com.househunt.tracker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingLogic
import com.househunt.tracker.data.SortOrder
import com.househunt.tracker.data.StatusFilter
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    listings: List<Listing>,
    photoFor: (String?) -> File?,
    query: String,
    statusFilter: StatusFilter,
    sortOrder: SortOrder,
    onQuery: (String) -> Unit,
    onStatus: (StatusFilter) -> Unit,
    onSort: (SortOrder) -> Unit,
    onOpen: (Listing) -> Unit,
    onAdd: () -> Unit,
    onCompare: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    var sortMenu by rememberSaveable { mutableStateOf(false) }
    var moreMenu by rememberSaveable { mutableStateOf(false) }
    val searched = listings.filter { ListingLogic.matchesQuery(it, query) }
    val visible = ListingLogic.sort(
        searched.filter { ListingLogic.matchesStatus(it, statusFilter) },
        sortOrder,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("House hunt") },
                actions = {
                    IconButton(onClick = onCompare) {
                        Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = "Compare rents")
                    }
                    IconButton(onClick = { sortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(order.label()) },
                                onClick = {
                                    sortMenu = false
                                    onSort(order)
                                },
                            )
                        }
                    }
                    IconButton(onClick = { moreMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Backup")
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Compare rents") },
                            onClick = {
                                moreMenu = false
                                onCompare()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Export backup") },
                            onClick = {
                                moreMenu = false
                                onExport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Import backup") },
                            onClick = {
                                moreMenu = false
                                onImport()
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add listing")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search name, notes, contact, rent") },
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusFilter.entries.forEach { filter ->
                    val count = searched.count { ListingLogic.matchesStatus(it, filter) }
                    FilterChip(
                        selected = statusFilter == filter,
                        onClick = { onStatus(filter) },
                        label = { Text("${filter.label()} $count") },
                    )
                }
            }
            Text(
                text = if (query.isBlank() && statusFilter == StatusFilter.ALL) {
                    "${listings.size} places"
                } else {
                    "${visible.size} of ${listings.size} places"
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                listings.isEmpty() -> EmptyList(onAdd)
                visible.isEmpty() -> Text(
                    "Nothing matches this search.",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(visible, key = { it.id }) { listing ->
                        ListingCard(
                            listing = listing,
                            photo = photoFor(listing.photo1) ?: photoFor(listing.photo2),
                            onClick = { onOpen(listing) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyList(onAdd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("No listings yet", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Add a building with rent, photos, a contact, and a map pin. Everything stays on this phone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onAdd) { Text("Add the first place") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListingCard(listing: Listing, photo: File?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.height(112.dp)) {
            PhotoImage(
                file = photo,
                contentDescription = listing.buildingName,
                modifier = Modifier
                    .width(104.dp)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)),
                maxPx = 400,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    listing.buildingName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${ListingLogic.formatRent(listing.monthlyRent, listing.currency)} / month",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    listing.badges().joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (listing.hasLocation()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Place,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            " Pin saved",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun StatusFilter.label(): String = when (this) {
    StatusFilter.ALL -> "All"
    StatusFilter.NEW -> "New"
    StatusFilter.SHORTLISTED -> "Shortlisted"
    StatusFilter.CONTACTED -> "Contacted"
    StatusFilter.VISITED -> "Visited"
}

private fun SortOrder.label(): String = when (this) {
    SortOrder.RENT_ASC -> "Rent: low to high"
    SortOrder.RENT_DESC -> "Rent: high to low"
    SortOrder.NAME -> "Name"
    SortOrder.UPDATED -> "Recently updated"
}
