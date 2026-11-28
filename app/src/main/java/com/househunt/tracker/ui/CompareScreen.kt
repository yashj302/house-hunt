package com.househunt.tracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingLogic

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(
    listings: List<Listing>,
    onBack: () -> Unit,
    onOpen: (Listing) -> Unit,
) {
    val stats = ListingLogic.stats(listings)
    val ordered = ListingLogic.sort(listings, com.househunt.tracker.data.SortOrder.RENT_ASC)
    val maxRent = stats.max ?: 0.0

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compare rent") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (ordered.isEmpty()) {
            Text(
                "Nothing to compare yet. Add a listing, or clear the search filter.",
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp),
            )
        } else LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("${stats.count} places", style = MaterialTheme.typography.titleMedium)
                        Text("Lowest ${ListingLogic.formatRent(stats.min ?: 0.0, ordered.first().currency)}")
                        Text("Average ${ListingLogic.formatRent(stats.average ?: 0.0, ordered.first().currency)}")
                        Text("Highest ${ListingLogic.formatRent(stats.max ?: 0.0, ordered.last().currency)}")
                        if (stats.currencies.size > 1) {
                            Text(
                                "These listings use more than one currency (${stats.currencies.joinToString(", ")}). The bars compare the numbers as entered.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            items(ordered, key = { it.id }) { listing ->
                val fraction = if (maxRent <= 0.0) 0f else (listing.monthlyRent / maxRent).toFloat()
                Card(onClick = { onOpen(listing) }, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                listing.buildingName,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(ListingLogic.formatRent(listing.monthlyRent, listing.currency))
                        }
                        LinearProgressIndicator(
                            progress = { fraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(MaterialTheme.shapes.small),
                        )
                        Text(
                            if (listing.id == stats.cheapestId) {
                                "Lowest rent"
                            } else {
                                "${ListingLogic.formatRent(listing.monthlyRent - (stats.min ?: 0.0), listing.currency)} above the lowest"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (listing.badges().isNotEmpty()) {
                            Text(
                                listing.badges().joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
